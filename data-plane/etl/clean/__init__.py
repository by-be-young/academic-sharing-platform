"""ETL-001 R1–R12：无 I/O 的字段归一；词典由调用者显式提供。"""
import html
import re
import unicodedata
from datetime import date, datetime, timezone
from typing import Any, Iterable

from pydantic import ValidationError

from etl.clean.names import normalize_author_display
from etl.models import Author, CleanedRecord, Model, SourceSpec

PRIVACY = re.compile(r"[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}|(?<!\d)(?:\+?86[- ]?)?1[3-9]\d{9}(?!\d)|(?<!\d)\d{17}[\dXx](?!\d)")
PRIVATE_KEYS = re.compile(r"email|phone|mobile|identity|id_card|邮箱|电话|身份证", re.I)
DETAILS = {
    "paper": {"volume": 32, "issue": 32, "pages": 64, "citationSource": 32},
    "patent": {"patentType": 64, "applicant": 255, "filingDate": 10, "grantDate": 10},
    "project": {"projectNo": 64, "leaderName": 128, "category": 64, "startDate": 10, "endDate": 10},
    "award": {"awardName": 255, "awardLevel": 64, "awardingBody": 255},
}


def text(value: Any) -> str:
    """UTF-8/控制符/HTML 清理；展示大小写保留。"""
    if value is None:
        return ""
    if isinstance(value, bytes):
        value = value.decode("utf-8")
    value = html.unescape(re.sub(r"<[^>]*>", "", str(value)))
    return " ".join("".join(" " if c.isspace() else c for c in value if not unicodedata.category(c).startswith("C") or c.isspace()).split())


def title_normalize(value: str) -> str:
    value = unicodedata.normalize("NFKC", text(value)).lower()
    while value and (value[0].isspace() or unicodedata.category(value[0]).startswith("P")):
        value = value[1:]
    while value and (value[-1].isspace() or unicodedata.category(value[-1]).startswith("P")):
        value = value[:-1]
    return value


def name_normalize(value: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFKC", text(value)).lower() if not c.isspace() and not unicodedata.category(c).startswith("P"))


def parse_date(*values: Any) -> tuple[int | None, int | None, str | None, str]:
    """只接受来源实际提供的年/月/日，非法值尝试来源回退字段。"""
    for value in values:
        v = text(value)
        try:
            if re.fullmatch(r"\d{4}", v) and 1 <= int(v) <= 9999:
                return int(v), None, None, "year"
            if re.fullmatch(r"\d{4}[-/]\d{2}", v):
                year, month = map(int, re.split(r"[-/]", v))
                date(year, month, 1)
                return year, month, None, "month"
            if re.fullmatch(r"\d{4}[-/]\d{2}[-/]\d{2}", v):
                d = date.fromisoformat(v.replace("/", "-"))
                return d.year, d.month, d.isoformat(), "day"
        except ValueError:
            continue
    return None, None, None, "unknown"


# 来源年份最多允许领先处理时刻 1 年（在线优先、预排次年卷期的论文），更远的年份属于元数据录入错误。
MAX_FUTURE_YEARS = 1


def max_plausible_year(today: date | None = None) -> int:
    """年份可信上限：处理时刻 UTC 年份 + 1；跨年重放时上限随处理时刻变化。"""
    return (today or datetime.now(timezone.utc).date()).year + MAX_FUTURE_YEARS


def year_plausible(year: int | None, *, today: date | None = None) -> bool:
    """超过可信上限的年份（如 Crossref 登记成 2081/2100 的论文）判为元数据异常。"""
    return year is None or year <= max_plausible_year(today)


def _clean_record(raw: dict[str, Any] | None, source: SourceSpec, *, formal: bool = True,
                  today: date | None = None) -> CleanedRecord | None:
    """过滤隐私并保留空值/能力标记；缺词典或未准入直接失败。"""
    if not source.approved or not source.robots_allowed or not source.license.strip():
        raise ValueError("数据源未准入")
    if formal and (source.synthetic or (raw and raw.get("synthetic"))):
        raise ValueError("合成来源禁止进入正式链路")
    if not raw:
        return None
    warnings: list[str] = []

    def scrub(value: Any, key: str = "") -> Any:
        if PRIVATE_KEYS.search(key) or (isinstance(value, str) and PRIVACY.search(value)):
            warnings.append("privacy_filtered")
            return None
        if isinstance(value, dict):
            result = {}
            for k, v in value.items():
                if PRIVATE_KEYS.search(k):
                    warnings.append("privacy_filtered")
                else:
                    result[k] = scrub(v, k)
            return result
        if isinstance(value, list):
            return [scrub(v) for v in value]
        return value

    data = scrub(raw)

    def field(value: Any, key: str, limit: int) -> str | None:
        v = text(value)
        if not v:
            warnings.append("missing:" + key)
            return None
        if len(v) > limit:
            warnings.append("truncated:" + key)
        return v[:limit]

    title = field(data.get("title"), "title", 512)
    if title is None:
        return None
    kind = {"论文": "paper", "专利": "patent", "项目": "project", "获奖": "award"}.get(data.get("type"), data.get("type"))
    if kind not in DETAILS:
        kind = "UNKNOWN"
        warnings.append("UNKNOWN:type")
    year, month, day, precision = parse_date(data.get("date"), data.get("publishDate"), data.get("year"))
    if not year_plausible(year, today=today):
        return None
    if precision == "unknown":
        warnings.append("UNKNOWN:date")
    authors = []
    for item in data.get("authors") or []:
        item = {"name": item} if isinstance(item, str) else item
        original = field(item.get("name"), "author.name", 255)
        if not original:
            continue
        display = text(original)
        # 中文姓名统一为“姓 名”并去掉倒序；西文姓名按 Last, First，已带逗号者不重排。
        if re.search(r"[\u3400-\u4dbf\u4e00-\u9fff]", display):
            display = normalize_author_display(display)
        elif re.fullmatch(r"[A-Za-z]+(?: [A-Za-z]+)+", display):
            first, last = display.rsplit(" ", 1)
            display = f"{last}, {first}"
        raw_affiliation = field(item.get("affiliation"), "raw_affiliation", 255)
        alias = name_normalize(raw_affiliation or "")
        ids = source.institution_aliases.get(alias)
        if ids is None:
            trimmed = re.sub(r"(university|univ|研究所)$", "", alias)
            ids = source.institution_aliases.get(trimmed, [])
        if len(ids) > 1:
            warnings.append("ambiguous:institution")
            ids = []
        authors.append(Author(original_name=original, display_name=display, name_norm=name_normalize(display),
                              author_order=item.get("order"), author_role=field(item.get("role"), "author_role", 64),
                              raw_affiliation=raw_affiliation, institution_ids=ids, orcid=item.get("orcid")))
    doi = text(data.get("doi")).lower()
    doi = re.sub(r"^(?:https?://(?:dx\.)?doi\.org/|doi:\s*)", "", doi)
    # 个别公开源 DOI 混入 Unicode 连字符/减号；归一为 ASCII 后仍非法或非 ASCII 的按无效 DOI 丢弃。
    doi = doi.translate(str.maketrans({
        "\u2010": "-", "\u2011": "-", "\u2012": "-", "\u2013": "-", "\u2014": "-",
        "\u2015": "-", "\u2043": "-", "\u2212": "-", "\u00ad": "",
    }))
    if doi and (not doi.isascii() or not re.fullmatch(r"10\.\d{4,9}/\S+", doi, re.ASCII)):
        warnings.append("invalid:doi")
        doi = ""
    patent = re.sub(r"[\s./-]", "", text(data.get("patentNo"))).upper()
    if patent and not re.fullmatch(r"[A-Z]{2}\d{5,}[A-Z]\d?", patent):
        warnings.append("invalid:patentNo")
        patent = ""
    fields: list[str] = []
    for label in data.get("fields") or []:
        mapped = source.field_mapping.get(text(label))
        if not mapped:
            mapped = next((v for k, v in source.field_keywords.items() if k in text(label)), None)
        if mapped:
            fields.append(mapped)
    fields = sorted(set(fields)) or ["UNCLASSIFIED"]
    if fields == ["UNCLASSIFIED"]:
        warnings.append("UNCLASSIFIED")
    details = {key: field(data.get("details", {}).get(key), key, limit) for key, limit in DETAILS.get(kind, {}).items()}
    for key in ("filingDate", "grantDate", "startDate", "endDate"):
        if key in details:
            details[key] = parse_date(details[key])[2]
    for key in ("outputStatus",):
        details[key] = field(data.get(key), key, 64)
    keywords = None if data.get("keywords") is None else list(dict.fromkeys(text(k) for k in data["keywords"] if text(k)))
    try:
        fetched = data.get("fetched_at")
        return CleanedRecord(
            external_id=field(data.get("external_id"), "external_id", 255), source_id=source.source_id,
            source_code=source.source_code,
            source_url=field(data.get("source_url"), "source_url", 1024),
            fetched_at=datetime.fromisoformat(fetched.replace("Z", "+00:00")) if fetched else None,
            source_version=data.get("source_version", 1), snapshot_key=field(data.get("snapshot_key"), "snapshot_key", 512),
            attribution=field(data.get("attribution") or source.attribution, "attribution", 255),
            synthetic=source.synthetic or bool(data.get("synthetic")), output_type=kind, title=title,
            title_norm=title_normalize(title), related_year=year, related_month=month, related_date=day,
            date_precision=precision, authors=authors, doi_norm=field(doi, "doi", 128),
            patent_no=field(patent, "patentNo", 64), venue=field(data.get("venue"), "venue", 255),
            abstract=field(data.get("abstract"), "abstract", 16383), keywords=keywords,
            citation_count=data.get("citationCount"), legal_status=field(data.get("legalStatus"), "legalStatus", 32),
            fields=fields, primary_field=fields[0] if len(fields) == 1 and fields[0] != "UNCLASSIFIED" else None,
            taxonomy_version=source.taxonomy_version, institution_ids=list(dict.fromkeys(i for a in authors for i in a.institution_ids)),
            details=details, warnings=warnings + ([] if fetched else ["missing:fetched_at"]))
    except (ValueError, TypeError, ValidationError):
        return None


class Rejection(Model):
    """按原批次的行号定位拒绝记录，不复制可能含个人信息的原文。"""
    row: int
    reason: str


class CleanResult(Model):
    """成功记录、拒绝明细及告警数量分列，告警不重复计为拒绝。"""
    records: list[CleanedRecord]
    skipped: int
    rejections: list[Rejection]
    warning_count: int


def clean_batch(records: Iterable[dict[str, Any] | None], source: SourceSpec, *, formal: bool = True,
                today: date | None = None) -> CleanResult:
    cleaned, rejected = [], []
    for row, raw in enumerate(records, 1):
        result = clean_record(raw, source, formal=formal, today=today)
        if result is None:
            if not isinstance(raw, dict):
                reason = "invalid_record"
            elif raw.get("title") is None or (isinstance(raw["title"], str) and not raw["title"].strip()):
                reason = "missing_title"
            elif isinstance(raw["title"], bytes):
                reason = "invalid_binary_field"
            elif not year_plausible(parse_date(raw.get("date"), raw.get("publishDate"), raw.get("year"))[0], today=today):
                reason = "implausible_date"
            else:
                reason = "invalid_fields"
            rejected.append(Rejection(row=row, reason=reason))
        else:
            cleaned.append(result)
    return CleanResult(records=cleaned, skipped=len(rejected), rejections=rejected,
                       warning_count=sum(len(r.warnings) for r in cleaned))


def clean_record(raw: dict[str, Any] | None, source: SourceSpec, *, formal: bool = True,
                 today: date | None = None) -> CleanedRecord | None:
    """非法单条结构计入丢弃；来源准入错误继续 fail-fast。"""
    if raw is not None and not isinstance(raw, dict):
        return None
    try:
        return _clean_record(raw, source, formal=formal, today=today)
    except (TypeError, AttributeError, UnicodeError, ValidationError):
        return None
