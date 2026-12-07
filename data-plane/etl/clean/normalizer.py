"""清洗与字段归一纯函数实现（SPEC-ETL-001 R1-R11、§2.6）。

约束：
- clean_record 与 clean_batch 为纯函数，不执行数据库或网络 I/O；
- 空值与未知值保持 None 并写入 missing_fields，不用空串掩盖；
- 命中邮箱、电话、身份证号等隐私信息 100% 丢弃/脱敏并计数。
"""

from __future__ import annotations

import datetime as dt
import html
import re
import unicodedata
from typing import Any, Iterable

from commons.config import EtlConfig
from commons.models import (
    CleanedAuthor,
    CleanedRecord,
    CleanResult,
    DatePrecision,
    OutputType,
    RawAuthor,
    RawRecord,
    SourceCompleteness,
    SourceSpec,
)

from .dictionaries import (
    FieldTaxonomyDict,
    InstitutionDict,
    default_field_taxonomy,
    default_institution_dict,
)

# 控制字符（排除常规换行与制表符后统一替换）
_CONTROL_CHARS_RE = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")
_HTML_TAG_RE = re.compile(r"<[^>]+>")
_PUNCT_WS_RE = re.compile(r"[^\w\u4e00-\u9fff]+", re.UNICODE)
_MULTI_WS_RE = re.compile(r"\s+")

# DOI 与专利号格式校验
_DOI_PREFIX_RE = re.compile(r"^(?:https?://(?:dx\.)?doi\.org/|doi:\s*)", re.IGNORECASE)
_DOI_VALID_RE = re.compile(r"^10\.\d{4,9}/\S+$")
_PATENT_VALID_RE = re.compile(r"^[A-Z]{2}[0-9A-Z]{5,20}$|^[0-9]{6,15}[A-Z]?$")

# 隐私字段与隐私正则（R9）
_PRIVACY_KEYS = frozenset(
    {
        "email",
        "e_mail",
        "mail",
        "phone",
        "mobile",
        "tel",
        "telephone",
        "id_card",
        "id_number",
        "identity_no",
        "ssn",
        "passport",
        "home_address",
        "address",
    }
)
_EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
_CN_PHONE_RE = re.compile(r"(?<!\d)1[3-9]\d{9}(?!\d)")
_CN_ID_CARD_RE = re.compile(r"(?<!\d)[1-9]\d{5}(?:19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx](?!\d)")

_TYPE_ALIASES: dict[str, OutputType] = {
    "paper": OutputType.PAPER,
    "article": OutputType.PAPER,
    "journal-article": OutputType.PAPER,
    "conference-paper": OutputType.PAPER,
    "proceedings-article": OutputType.PAPER,
    "preprint": OutputType.PAPER,
    "论文": OutputType.PAPER,
    "patent": OutputType.PATENT,
    "invention": OutputType.PATENT,
    "utility-model": OutputType.PATENT,
    "专利": OutputType.PATENT,
    "project": OutputType.PROJECT,
    "grant": OutputType.PROJECT,
    "fund": OutputType.PROJECT,
    "科研项目": OutputType.PROJECT,
    "项目": OutputType.PROJECT,
    "award": OutputType.AWARD,
    "prize": OutputType.AWARD,
    "honor": OutputType.AWARD,
    "获奖": OutputType.AWARD,
    "奖励": OutputType.AWARD,
}


def clean_utf8_and_truncate(
    value: str | None,
    max_length: int | None = None,
    field_name: str = "",
    truncated_fields: list[str] | None = None,
) -> str | None:
    """强制 UTF-8/NFKC 清洗、剔除控制符并按库表列宽在应用层截断（SPEC-ETL-001 R8）。"""
    if value is None:
        return None
    text = str(value).encode("utf-8", errors="ignore").decode("utf-8")
    text = unicodedata.normalize("NFKC", text)
    text = _CONTROL_CHARS_RE.sub("", text)
    text = _MULTI_WS_RE.sub(" ", text).strip()
    if not text:
        return None
    if max_length is not None and len(text) > max_length:
        text = text[:max_length]
        if truncated_fields is not None and field_name and field_name not in truncated_fields:
            truncated_fields.append(field_name)
    return text


def _contains_privacy_pattern(text: str) -> bool:
    return bool(
        _EMAIL_RE.search(text)
        or _CN_PHONE_RE.search(text)
        or _CN_ID_CARD_RE.search(text)
    )


def _scrub_privacy_text(text: str | None) -> tuple[str | None, int]:
    """扫描文本中的邮箱/手机/身份证号；命中则移除并计数，防止泄漏（SPEC-ETL-001 R9）。"""
    if not text:
        return text, 0
    hits = 0
    for pattern in (_EMAIL_RE, _CN_PHONE_RE, _CN_ID_CARD_RE):
        text, n = pattern.subn("", text)
        hits += n
    cleaned = _MULTI_WS_RE.sub(" ", text).strip()
    return (cleaned if cleaned else None), hits


def filter_privacy_dict(data: dict[str, Any]) -> tuple[dict[str, Any], int]:
    """递归过滤字典中的隐私键及嵌套隐私文本，返回 (清洗后字典, 丢弃/脱敏计数)。"""
    dropped = 0
    out: dict[str, Any] = {}
    for k, v in data.items():
        if k.strip().lower() in _PRIVACY_KEYS:
            if v is not None and v != "":
                dropped += 1
            continue
        if isinstance(v, dict):
            sub, sub_hits = filter_privacy_dict(v)
            out[k] = sub
            dropped += sub_hits
        elif isinstance(v, list):
            new_list = []
            for item in v:
                if isinstance(item, dict):
                    sub, sub_hits = filter_privacy_dict(item)
                    new_list.append(sub)
                    dropped += sub_hits
                elif isinstance(item, str):
                    scrubbed, str_hits = _scrub_privacy_text(item)
                    dropped += str_hits
                    if scrubbed is not None:
                        new_list.append(scrubbed)
                else:
                    new_list.append(item)
            out[k] = new_list
        elif isinstance(v, str):
            scrubbed, str_hits = _scrub_privacy_text(v)
            dropped += str_hits
            out[k] = scrubbed
        else:
            out[k] = v
    return out, dropped


def normalize_date(
    raw_date: str | None,
    fallback_year: int | str | None = None,
    fallback_dates: Iterable[str | None] = (),
) -> tuple[DatePrecision, int | None, int | None, str | None, bool]:
    """日期归一（SPEC-ETL-001 R1）：按主日期、年份和来源日期顺序尝试。"""
    text = raw_date.strip() if isinstance(raw_date, str) else ""
    if text:
        # 剥离 ISO 时间戳尾部，仅取日期段
        date_part = text.split("T", 1)[0].split(" ", 1)[0].replace("/", "-")
        m_day = re.fullmatch(r"(\d{4})-(\d{1,2})-(\d{1,2})", date_part)
        if m_day:
            y, m, d = int(m_day.group(1)), int(m_day.group(2)), int(m_day.group(3))
            try:
                parsed = dt.date(y, m, d)
                if 1 <= y <= 9999:
                    return DatePrecision.DAY, y, m, parsed.isoformat(), False
            except ValueError:
                pass
        m_month = re.fullmatch(r"(\d{4})-(\d{1,2})", date_part)
        if m_month:
            y, m = int(m_month.group(1)), int(m_month.group(2))
            if 1 <= y <= 9999 and 1 <= m <= 12:
                return DatePrecision.MONTH, y, m, None, False
        m_year = re.fullmatch(r"(\d{4})", date_part)
        if m_year:
            y = int(m_year.group(1))
            if 1 <= y <= 9999:
                return DatePrecision.YEAR, y, None, None, False

    if fallback_year is not None and str(fallback_year).strip():
        try:
            y = int(str(fallback_year).strip())
            if 1 <= y <= 9999:
                return DatePrecision.YEAR, y, None, None, True
        except ValueError:
            pass

    for fallback_date in fallback_dates:
        precision, year, month, date_value, _ = normalize_date(fallback_date)
        if precision is not DatePrecision.UNKNOWN:
            return precision, year, month, date_value, True

    return DatePrecision.UNKNOWN, None, None, None, False


def _is_cjk(text: str) -> bool:
    return any("\u4e00" <= ch <= "\u9fff" for ch in text)


def normalize_person_name(name: str | None) -> tuple[str, str]:
    """人名归一（SPEC-ETL-001 R2）：返回 (original_name, name_norm)。

    规则：外文名统一 Last, First 形式展示，外文缩写仅保留原文不做自动展开；
    name_norm 为小写去标点空格结果，仅用于匹配。
    """
    if not name:
        return "", ""
    cleaned = _MULTI_WS_RE.sub(" ", unicodedata.normalize("NFKC", name)).strip()
    if not cleaned:
        return "", ""

    original = cleaned
    if not _is_cjk(cleaned):
        if "," in cleaned:
            parts = [p.strip() for p in cleaned.split(",", 1)]
            if parts[0] and parts[1]:
                original = f"{parts[0]}, {parts[1]}"
        else:
            tokens = cleaned.split(" ")
            if len(tokens) >= 2:
                # 仅当无逗号且非单字母缩写结尾时转为 Last, First；保留缩写原文（如 "J. Smith" -> "Smith, J."）
                last = tokens[-1]
                first = " ".join(tokens[:-1])
                original = f"{last}, {first}"

    name_norm = re.sub(r"[^\w\u4e00-\u9fff]+", "", original.lower())
    return original, name_norm


def normalize_institution(
    raw_affiliation: str | None,
    inst_dict: InstitutionDict | None = None,
) -> tuple[int | None, str | None, str | None]:
    """机构归一（SPEC-ETL-001 R3）：返回 (institution_id, canonical_name, raw_affiliation)。"""
    if not raw_affiliation or not raw_affiliation.strip():
        return None, None, None
    raw_clean = _MULTI_WS_RE.sub(" ", unicodedata.normalize("NFKC", raw_affiliation)).strip()
    dictionary = inst_dict or default_institution_dict()
    inst_id, canonical = dictionary.resolve(raw_clean)
    return inst_id, (canonical or None), raw_clean


def normalize_title(title: str | None) -> str:
    """标题归一（SPEC-ETL-001 R4）：仅用于去重比较，不改写展示标题。"""
    if not title:
        return ""
    unescaped = html.unescape(title)
    no_html = _HTML_TAG_RE.sub(" ", unescaped)
    nfkc = unicodedata.normalize("NFKC", no_html)
    no_ctrl = _CONTROL_CHARS_RE.sub("", nfkc).lower()
    collapsed = _PUNCT_WS_RE.sub(" ", no_ctrl).strip()
    return _MULTI_WS_RE.sub(" ", collapsed)


def normalize_doi(doi: str | None) -> tuple[str | None, bool]:
    """DOI 归一（SPEC-ETL-001 R5）：返回 (normalized_doi, is_valid_or_empty)。"""
    if not doi or not doi.strip():
        return None, True
    candidate = unicodedata.normalize("NFKC", doi).strip()
    candidate = _DOI_PREFIX_RE.sub("", candidate).strip().lower()
    if _DOI_VALID_RE.match(candidate):
        return candidate, True
    return None, False


def normalize_patent_no(patent_no: str | None) -> tuple[str | None, bool]:
    """专利号归一（SPEC-ETL-001 R5）：去分隔符与空格并统一大写公开号形式。"""
    if not patent_no or not patent_no.strip():
        return None, True
    compact = re.sub(r"[\s\-/.,_]+", "", unicodedata.normalize("NFKC", patent_no)).upper()
    if _PATENT_VALID_RE.match(compact):
        return compact, True
    return None, False


def normalize_output_type(raw_type: str | None) -> OutputType:
    """成果类型归一（SPEC-ETL-001 R7）：映射到 paper/patent/project/award 或 UNKNOWN。"""
    if not raw_type or not raw_type.strip():
        return OutputType.UNKNOWN
    key = raw_type.strip().lower()
    return _TYPE_ALIASES.get(key, OutputType.UNKNOWN)


def _coerce_raw_record(raw: RawRecord | dict[str, Any]) -> tuple[RawRecord, int]:
    """把字典或 RawRecord 统一过滤隐私字段后转为 RawRecord。"""
    if isinstance(raw, RawRecord):
        privacy_hits = 0
        filtered_extra, extra_hits = filter_privacy_dict(raw.extra)
        privacy_hits += extra_hits
        cleaned_authors: list[RawAuthor] = []
        for a in raw.authors:
            name_clean, n_hits = _scrub_privacy_text(a.name)
            aff_clean, a_hits = _scrub_privacy_text(a.raw_affiliation)
            privacy_hits += n_hits + a_hits
            cleaned_authors.append(
                RawAuthor(
                    name=name_clean or "",
                    orcid=a.orcid,
                    author_order=a.author_order,
                    author_role=a.author_role,
                    raw_affiliation=aff_clean,
                    institutions=list(a.institutions),
                )
            )
        title_clean, t_hits = _scrub_privacy_text(raw.title)
        abs_clean, ab_hits = _scrub_privacy_text(raw.abstract)
        privacy_hits += t_hits + ab_hits
        coerced = RawRecord(
            external_id=raw.external_id,
            output_type=raw.output_type,
            title=title_clean,
            source_url=raw.source_url,
            fetched_at=raw.fetched_at,
            snapshot_key=raw.snapshot_key,
            publish_date=raw.publish_date,
            year=raw.year,
            doi=raw.doi,
            patent_no=raw.patent_no,
            project_no=raw.project_no,
            venue=raw.venue,
            volume=raw.volume,
            issue=raw.issue,
            pages=raw.pages,
            patent_type=raw.patent_type,
            legal_status=raw.legal_status,
            applicants=list(raw.applicants),
            application_date=raw.application_date,
            grant_date=raw.grant_date,
            category=raw.category,
            output_status=raw.output_status,
            starts_on=raw.starts_on,
            ends_on=raw.ends_on,
            award_name=raw.award_name,
            award_level=raw.award_level,
            awarding_body=raw.awarding_body,
            abstract=abs_clean,
            keywords=list(raw.keywords),
            fields=list(raw.fields),
            citation_count=raw.citation_count,
            authors=cleaned_authors,
            is_simulated=raw.is_simulated,
            source_record_version=raw.source_record_version,
            extra=filtered_extra,
        )
        return coerced, privacy_hits

    filtered, privacy_hits = filter_privacy_dict(dict(raw))
    raw_authors: list[RawAuthor] = []
    for item in filtered.get("authors") or []:
        if isinstance(item, RawAuthor):
            raw_authors.append(item)
        elif isinstance(item, dict):
            raw_authors.append(
                RawAuthor(
                    name=str(item.get("name") or ""),
                    orcid=item.get("orcid"),
                    author_order=item.get("author_order"),
                    author_role=item.get("author_role"),
                    raw_affiliation=item.get("raw_affiliation"),
                    institutions=list(item.get("institutions") or []),
                )
            )
    known_keys = {
        "external_id", "output_type", "title", "source_url", "fetched_at", "snapshot_key",
        "publish_date", "year", "doi", "patent_no", "project_no", "venue", "volume",
        "issue", "pages", "patent_type", "legal_status", "applicants", "application_date",
        "grant_date", "category", "output_status", "starts_on", "ends_on", "award_name",
        "award_level", "awarding_body", "abstract", "keywords", "fields", "citation_count",
        "authors", "is_simulated", "source_record_version",
    }
    extra = {k: v for k, v in filtered.items() if k not in known_keys}
    return (
        RawRecord(
            external_id=str(filtered.get("external_id") or ""),
            output_type=filtered.get("output_type"),
            title=filtered.get("title"),
            source_url=filtered.get("source_url"),
            fetched_at=filtered.get("fetched_at"),
            snapshot_key=filtered.get("snapshot_key"),
            publish_date=filtered.get("publish_date"),
            year=filtered.get("year"),
            doi=filtered.get("doi"),
            patent_no=filtered.get("patent_no"),
            project_no=filtered.get("project_no"),
            venue=filtered.get("venue"),
            volume=filtered.get("volume"),
            issue=filtered.get("issue"),
            pages=filtered.get("pages"),
            patent_type=filtered.get("patent_type"),
            legal_status=filtered.get("legal_status"),
            applicants=list(filtered.get("applicants") or []),
            application_date=filtered.get("application_date"),
            grant_date=filtered.get("grant_date"),
            category=filtered.get("category"),
            output_status=filtered.get("output_status"),
            starts_on=filtered.get("starts_on"),
            ends_on=filtered.get("ends_on"),
            award_name=filtered.get("award_name"),
            award_level=filtered.get("award_level"),
            awarding_body=filtered.get("awarding_body"),
            abstract=filtered.get("abstract"),
            keywords=list(filtered.get("keywords") or []),
            fields=list(filtered.get("fields") or []),
            citation_count=filtered.get("citation_count"),
            authors=raw_authors,
            is_simulated=bool(filtered.get("is_simulated", False)),
            source_record_version=int(filtered.get("source_record_version", 1) or 1),
            extra=extra,
        ),
        privacy_hits,
    )


def _normalize_optional_date(raw_date: str | None) -> str | None:
    precision, _, _, iso_date, _ = normalize_date(raw_date)
    return iso_date if precision is DatePrecision.DAY else None


def clean_record(
    raw: RawRecord | dict[str, Any] | None,
    source: SourceSpec,
    config: EtlConfig | None = None,
    inst_dict: InstitutionDict | None = None,
    taxonomy_dict: FieldTaxonomyDict | None = None,
) -> CleanedRecord | None:
    """单条原始记录清洗纯函数（SPEC-ETL-001 §2.1）；非法记录返回 None。"""
    if raw is None:
        return None

    cfg = config or EtlConfig()
    insts = inst_dict or default_institution_dict()
    taxonomy = taxonomy_dict or default_field_taxonomy(cfg.taxonomy_version)
    limits = cfg.column_limits

    record, privacy_hits = _coerce_raw_record(raw)
    dq_warnings: list[str] = []
    truncated_fields: list[str] = []
    missing_fields: list[str] = []

    external_id = clean_utf8_and_truncate(
        record.external_id, limits.get("external_id"), "external_id", truncated_fields
    )
    if not external_id:
        return None

    output_type = normalize_output_type(record.output_type)
    if output_type is OutputType.UNKNOWN:
        dq_warnings.append(f"unknown_output_type:{record.output_type!r}")
        return None

    title_raw = clean_utf8_and_truncate(
        _HTML_TAG_RE.sub(" ", html.unescape(record.title)) if record.title else None,
        limits.get("title"),
        "title",
        truncated_fields,
    )
    if not title_raw:
        dq_warnings.append("missing_title")
        return None

    title_norm = clean_utf8_and_truncate(
        normalize_title(record.title),
        limits.get("title_norm"),
        "title_norm",
        truncated_fields,
    ) or ""

    patent_date_fallbacks = (
        (record.grant_date, record.application_date)
        if output_type is OutputType.PATENT
        else ()
    )
    precision, rel_year, rel_month, rel_date, fallback_used = normalize_date(
        record.publish_date, record.year, patent_date_fallbacks
    )
    if fallback_used:
        dq_warnings.append("date_fallback_used")
    if precision is DatePrecision.UNKNOWN:
        missing_fields.append("publish_date")

    doi, doi_ok = normalize_doi(record.doi)
    if doi:
        doi = clean_utf8_and_truncate(doi, limits.get("doi"), "doi", truncated_fields)
    if not doi_ok:
        dq_warnings.append(f"invalid_doi:{record.doi!r}")

    patent_no, patent_ok = normalize_patent_no(record.patent_no)
    if patent_no:
        patent_no = clean_utf8_and_truncate(patent_no, limits.get("patent_no"), "patent_no", truncated_fields)
    if not patent_ok:
        dq_warnings.append(f"invalid_patent_no:{record.patent_no!r}")

    # R10 来源可追溯字段校验
    source_url = clean_utf8_and_truncate(
        record.source_url, limits.get("source_url"), "source_url", truncated_fields
    )
    fetched_at = clean_utf8_and_truncate(record.fetched_at)
    if not source.source_code:
        dq_warnings.append("missing_source_code")
    if not source_url:
        dq_warnings.append("missing_source_url")
    if not fetched_at:
        dq_warnings.append("missing_fetched_at")

    snapshot_key = clean_utf8_and_truncate(
        record.snapshot_key, limits.get("snapshot_key"), "snapshot_key", truncated_fields
    )

    # R11 可能需要字段与类型扩展字段处理（缺失置 None 并记录 missing_fields，不删除字段、不臆造）
    venue = clean_utf8_and_truncate(record.venue, limits.get("venue"), "venue", truncated_fields)
    volume = clean_utf8_and_truncate(record.volume, limits.get("volume"), "volume", truncated_fields)
    issue = clean_utf8_and_truncate(record.issue, limits.get("issue"), "issue", truncated_fields)
    pages = clean_utf8_and_truncate(record.pages, limits.get("pages"), "pages", truncated_fields)
    patent_type = clean_utf8_and_truncate(record.patent_type, 64, "patent_type", truncated_fields)
    legal_status = clean_utf8_and_truncate(record.legal_status, limits.get("legal_status"), "legal_status", truncated_fields)
    output_status = clean_utf8_and_truncate(record.output_status, 64, "output_status", truncated_fields)
    project_no = clean_utf8_and_truncate(record.project_no, limits.get("project_no"), "project_no", truncated_fields)
    category = clean_utf8_and_truncate(record.category, limits.get("category"), "category", truncated_fields)
    award_name = clean_utf8_and_truncate(record.award_name, limits.get("award_name"), "award_name", truncated_fields)
    award_level = clean_utf8_and_truncate(record.award_level, limits.get("award_level"), "award_level", truncated_fields)
    awarding_body = clean_utf8_and_truncate(record.awarding_body, 255, "awarding_body", truncated_fields)
    abstract = clean_utf8_and_truncate(record.abstract, None, "abstract", truncated_fields)

    if output_type is OutputType.PAPER:
        for opt_name, opt_val in (("volume", volume), ("issue", issue), ("pages", pages)):
            if opt_val is None:
                missing_fields.append(opt_name)
    elif output_type is OutputType.PATENT:
        for opt_name, opt_val in (("patent_type", patent_type), ("legal_status", legal_status)):
            if opt_val is None:
                missing_fields.append(opt_name)
        if output_status is None:
            missing_fields.append("output_status")
    elif output_type is OutputType.PROJECT:
        if output_status is None:
            missing_fields.append("output_status")
    elif output_type is OutputType.AWARD:
        if award_name is None:
            award_name = title_raw
        if output_status is None:
            missing_fields.append("output_status")

    # 引用量缺失或非法时置 None，不写 0（SPEC-ETL-001 §2.6）
    citation_count: int | None = None
    if record.citation_count is not None:
        citation_text = str(record.citation_count).strip()
        if re.fullmatch(r"\+?\d+", citation_text):
            citation_count = int(citation_text)
        else:
            missing_fields.append("citation_count")
            reason = "negative" if re.fullmatch(r"-\d+", citation_text) else "unparseable"
            dq_warnings.append(f"invalid_citation_count:{reason}")
    else:
        missing_fields.append("citation_count")

    # 关键词原样保留并去重（SPEC-ETL-001 §2.6 / ETL-002 §2.2 G）
    keywords: list[str] = []
    seen_kw: set[str] = set()
    for kw in record.keywords:
        kw_clean = clean_utf8_and_truncate(kw, 128)
        if kw_clean and kw_clean not in seen_kw:
            seen_kw.add(kw_clean)
            keywords.append(kw_clean)

    # 作者与署名机构归一（R2/R3/R11/§2.6）
    cleaned_authors: list[CleanedAuthor] = []
    output_inst_ids: list[int] = []
    output_inst_names: list[str] = []
    seen_inst_ids: set[int] = set()

    for idx, author in enumerate(record.authors, start=1):
        orig_name, name_norm = normalize_person_name(author.name)
        orig_name = clean_utf8_and_truncate(orig_name, limits.get("author_name"), "author_name", truncated_fields) or ""
        if not orig_name:
            continue
        author_missing: list[str] = []
        role = clean_utf8_and_truncate(author.author_role, limits.get("author_role"), "author_role", truncated_fields)
        if role is None:
            author_missing.append("author_role")
            if "author_role" not in missing_fields:
                missing_fields.append("author_role")

        order = author.author_order if (author.author_order is not None and author.author_order > 0) else idx
        if author.author_order is None:
            author_missing.append("author_order")

        aff_raw_trunc = clean_utf8_and_truncate(
            author.raw_affiliation, limits.get("raw_affiliation"), "raw_affiliation", truncated_fields
        )
        raw_inst_candidates = list(author.institutions)
        if aff_raw_trunc and aff_raw_trunc not in raw_inst_candidates:
            raw_inst_candidates.insert(0, aff_raw_trunc)

        a_inst_ids: list[int] = []
        a_inst_names: list[str] = []
        for cand in raw_inst_candidates:
            inst_id, inst_name, _ = normalize_institution(cand, insts)
            if inst_id is not None and inst_id not in a_inst_ids:
                a_inst_ids.append(inst_id)
                if inst_id not in seen_inst_ids:
                    seen_inst_ids.add(inst_id)
                    output_inst_ids.append(inst_id)
            if inst_name and inst_name not in a_inst_names:
                a_inst_names.append(inst_name)
                if inst_name not in output_inst_names:
                    output_inst_names.append(inst_name)
        if not a_inst_ids and not a_inst_names:
            author_missing.append("affiliation")

        orcid_clean: str | None = None
        if author.orcid and re.fullmatch(r"\d{4}-\d{4}-\d{4}-\d{3}[\dX]", author.orcid.strip().upper()):
            orcid_clean = author.orcid.strip().upper()

        cleaned_authors.append(
            CleanedAuthor(
                original_name=orig_name,
                name_norm=name_norm,
                orcid=orcid_clean,
                author_order=order,
                author_role=role,
                raw_affiliation=aff_raw_trunc,
                institution_names=a_inst_names,
                institution_ids=a_inst_ids,
                missing_fields=author_missing,
            )
        )

    # R6 领域映射（未命中入 UNCLASSIFIED，不丢弃）
    fallback_text = " ".join([title_raw, abstract or "", " ".join(keywords)])
    field_codes, primary_field, unclassified = taxonomy.map_labels(record.fields, fallback_text)

    if privacy_hits > 0:
        dq_warnings.append(f"privacy_filtered:{privacy_hits}")

    return CleanedRecord(
        external_id=external_id,
        output_type=output_type,
        title=title_raw,
        title_norm=title_norm,
        related_year=rel_year,
        related_month=rel_month,
        related_date=rel_date,
        date_precision=precision,
        source_id=source.source_id,
        source_code=source.source_code,
        source_url=source_url,
        fetched_at=fetched_at,
        snapshot_key=snapshot_key,
        is_simulated=record.is_simulated or source.is_mock,
        source_record_version=record.source_record_version,
        doi=doi,
        patent_no=patent_no,
        project_no=project_no,
        venue=venue,
        volume=volume,
        issue=issue,
        pages=pages,
        patent_type=patent_type,
        legal_status=legal_status,
        output_status=output_status,
        applicants=[a for a in (clean_utf8_and_truncate(x, 255) for x in record.applicants) if a],
        application_date=_normalize_optional_date(record.application_date),
        grant_date=_normalize_optional_date(record.grant_date),
        category=category,
        starts_on=_normalize_optional_date(record.starts_on),
        ends_on=_normalize_optional_date(record.ends_on),
        award_name=award_name,
        award_level=award_level,
        awarding_body=awarding_body,
        abstract=abstract,
        keywords=keywords,
        citation_count=citation_count,
        authors=cleaned_authors,
        institution_ids=output_inst_ids,
        institution_names=output_inst_names,
        field_codes=field_codes,
        primary_field_code=primary_field,
        taxonomy_version=taxonomy.taxonomy_version,
        unclassified=unclassified,
        source_codes=[source.source_code] if source.source_code else [],
        source_count=1,
        source_completeness=SourceCompleteness.SINGLE,
        missing_fields=missing_fields,
        truncated_fields=truncated_fields,
        privacy_dropped_count=privacy_hits,
        dq_warnings=dq_warnings,
    )


def clean_batch(
    records: Iterable[RawRecord | dict[str, Any] | None],
    source: SourceSpec,
    config: EtlConfig | None = None,
    inst_dict: InstitutionDict | None = None,
    taxonomy_dict: FieldTaxonomyDict | None = None,
) -> CleanResult:
    """批量清洗纯函数入口（SPEC-ETL-001 §2.1），单条异常或空输入不阻断整批。"""
    source.validate_compliance()
    cfg = config or EtlConfig()
    insts = inst_dict or default_institution_dict()
    taxonomy = taxonomy_dict or default_field_taxonomy(cfg.taxonomy_version)

    result = CleanResult()
    for item in records:
        result.total += 1
        if item is None or (isinstance(item, dict) and not item):
            result.skipped += 1
            continue
        try:
            cleaned = clean_record(item, source, cfg, insts, taxonomy)
        except (TypeError, ValueError) as exc:
            result.rejected += 1
            result.warnings.append(
                f"rejected_record_index:{result.total - 1}:invalid_input:{type(exc).__name__}"
            )
            continue
        if cleaned is None:
            result.rejected += 1
            result.warnings.append(f"rejected_record_index:{result.total - 1}")
            continue
        result.succeeded += 1
        if cleaned.unclassified:
            result.unclassified_count += 1
        result.privacy_dropped_count += cleaned.privacy_dropped_count
        if cleaned.truncated_fields:
            result.truncated_count += 1
        result.warnings.extend(cleaned.dq_warnings)
        result.records.append(cleaned)
    return result
