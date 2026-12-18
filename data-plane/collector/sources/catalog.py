"""确定性合成目录来源：分页、游标、增量版本、故障注入与全字段合成记录。

所有记录都带 ``SYNTHETIC `` 标题前缀、``synthetic=true`` 与 ``.invalid`` 域名，
只用于 C2-03 合成链路验收；生成逻辑由清单 seed 完全决定，不访问网络。
"""
import hashlib
import json
from pathlib import Path
from typing import Any, Literal

from pydantic import Field

from collector.models import Id, Model
from collector.sources import RateLimit, Source
from collector.sources.synthetic import Page, Record, SyntheticFailure

FailureKind = Literal["retryable", "permanent"]
OutputType = Literal["paper", "patent", "project", "award"]

DEFAULT_MISSING_PERCENT = {
    "date": 1,
    "paper_doi": 1,
    "paper_venue": 2,
    "paper_abstract": 2,
    "paper_keywords": 2,
    "paper_citation": 2,
    "patent_no": 1,
    "patent_applicant": 1,
    "patent_filing": 1,
    "patent_grant": 2,
    "patent_legal": 1,
    "project_no": 1,
    "project_category": 1,
    "project_start": 1,
    "project_end": 2,
    "award_level": 1,
    "award_body": 2,
}


class Slot(Model):
    start: int = Field(ge=0)
    own: int = Field(ge=1)
    duplicates: int = Field(default=0, ge=0)
    duplicate_start: int = Field(default=0, ge=0)


class IncrementalSpec(Model):
    updates_per_source: int = Field(ge=0)
    new_per_source: int = Field(ge=0)
    page_size: int = Field(ge=1)


class SourceDef(Model):
    """清单内来源定义；收集器字段严格映射到 Source，附加字段供 ETL 与登记使用。"""

    etl_source_id: int = Field(gt=0)
    source_id: Id
    source_code: str = Field(min_length=1, max_length=64)
    source_name: str = Field(min_length=1)
    source_type: OutputType
    slot: str = Field(min_length=1)
    domain: str = Field(pattern=r"^[a-z0-9.-]+\.invalid$")
    config_version: str = Field(min_length=1)
    mock_data_ref: str = Field(pattern=r"synthetic")
    status: Literal["active", "inactive", "degraded"] = "active"
    permission_status: Literal["approved", "pending", "rejected"] = "approved"
    robots_allowed: bool | None = True
    license: str | None = None
    attribution: str | None = None
    rate_limit: RateLimit | None = None
    crawl_delay: float | None = Field(default=None, ge=0)
    paid: bool = False
    requires_login: bool = False
    requires_captcha: bool = False
    access_method: Literal["synthetic"] = "synthetic"
    synthetic: Literal[True] = True

    def to_source(self) -> Source:
        """转换为 collector 注册模型，排除仅用于登记/归集的附加字段。"""
        return Source.model_validate(self.model_dump(exclude={"etl_source_id", "source_code", "slot"}))

    def to_registration(self) -> dict[str, Any]:
        """转换为来源登记字典。"""
        payload = self.to_source().model_dump()
        payload.update(etl_source_id=self.etl_source_id, source_code=self.source_code, slot=self.slot)
        return payload

    def to_etl_source(self, taxonomy_version: str, field_codes: list[str]) -> dict[str, Any]:
        """转换为 ETL SourceSpec 字段，许可/归属/速率口径与注册表一致。"""
        effective_interval = max(2.0, 10.0 if (self.rate_limit is None or self.rate_limit.request_interval_seconds is None)
                                 else self.rate_limit.request_interval_seconds, self.crawl_delay or 0.0)
        return {
            "source_id": self.etl_source_id,
            "source_code": self.source_code,
            "attribution": self.attribution,
            "robots_allowed": self.robots_allowed is True,
            "license": self.license or "",
            "rate_limit": min(1.0, 1.0 / effective_interval),
            "approved": self.permission_status == "approved" and self.status == "active",
            "synthetic": True,
            "taxonomy_version": taxonomy_version,
            "institution_aliases": {},
            "field_mapping": {code: code for code in field_codes},
            "field_keywords": {},
        }


class CatalogConfig(Model):
    schema_version: int = Field(default=1, ge=1)
    synthetic: Literal[True] = True
    seed: str = Field(min_length=1)
    generated_label: Literal["SYNTHETIC"] = "SYNTHETIC"
    taxonomy_version: str = Field(min_length=1)
    field_codes: list[str] = Field(min_length=1)
    page_size: int = Field(ge=1)
    base_generation: int = Field(default=0, ge=0)
    incremental_generation: int = Field(default=1, ge=0)
    incremental: IncrementalSpec
    slots: dict[str, Slot]
    fuzzy_duplicate_keys: list[int] = Field(default_factory=list)
    author_pool_size: int = Field(default=240, ge=1)
    base_fetched_at: str
    incremental_fetched_at: str
    retry_injection: dict[str, dict[str, list[FailureKind]]] = Field(default_factory=dict)
    missing_percent: dict[str, int] = Field(default_factory=dict)
    sources: list[SourceDef] = Field(min_length=1)

    def source(self, source_code: str) -> SourceDef:
        return next(item for item in self.sources if item.source_code == source_code)

    def source_index(self, source_code: str) -> int:
        return next(index for index, item in enumerate(self.sources) if item.source_code == source_code)

    def canonical_per_type(self) -> int:
        return sum(slot.own for slot in self.slots.values())

    def missing(self, key: str) -> int:
        return int(self.missing_percent.get(key, DEFAULT_MISSING_PERCENT.get(key, 0)))


def load_catalog_config(path: Path) -> CatalogConfig:
    """读取清单并校验来源/槽位引用；缺字段或重复标识直接失败。"""
    config = CatalogConfig.model_validate_json(path.read_text(encoding="utf-8"))
    if len({source.source_id for source in config.sources}) != len(config.sources):
        raise ValueError("目录来源 source_id 重复")
    if len({source.etl_source_id for source in config.sources}) != len(config.sources):
        raise ValueError("目录来源 etl_source_id 重复")
    if len({source.source_code for source in config.sources}) != len(config.sources):
        raise ValueError("目录来源 source_code 重复")
    if len({source.domain for source in config.sources}) != len(config.sources):
        raise ValueError("目录来源 domain 重复")
    if len(set(config.field_codes)) != len(config.field_codes):
        raise ValueError("领域代码不得重复")
    for source in config.sources:
        if source.slot not in config.slots:
            raise ValueError(f"来源槽位未定义 {source.slot}")
    canonical_total = config.canonical_per_type()
    for slot in config.slots.values():
        if slot.duplicate_start + slot.duplicates > canonical_total:
            raise ValueError("重复记录目标键超出范围")
    return config


def _stable_int(seed: str, *parts: object, modulo: int) -> int:
    if modulo <= 1:
        return 0
    material = "|".join([seed, *(str(part) for part in parts)]).encode("utf-8")
    return int.from_bytes(hashlib.sha256(material).digest()[:8], "big") % modulo


def _author_name(index: int) -> str:
    """每组四个互不共享的 CJK 字符，避免不同合成作者产生姓名近似误判。"""
    base = 0x4E00 + index * 6
    return "".join(chr(base + offset) for offset in range(4))


class CatalogSource:
    """兼容 Worker.fetch 与分页/游标编排的确定性合成来源。"""

    def __init__(self, config: CatalogConfig, source: SourceDef):
        self.config = config
        self.source = source
        self.slot = config.slots[source.slot]
        self._cache: dict[str, Page] = {}
        self.refetch_latest = False

    def prepare_refetch(self) -> None:
        """重复抓取验证阶段模拟来源返回“当前最新版本”页面，避免旧版本覆盖新版本。"""
        self.refetch_latest = True
        self._cache.clear()

    def _title(self, output_type: str, key: int, fuzzy: bool = False) -> str:
        """生成仅共享强制 SYNTHETIC 前缀的低相似度标题，避免随机 hex 触发误判近似。"""
        digest = hashlib.sha256(
            f"{self.config.seed}|title2|{output_type}|{key}".encode("utf-8")).digest()
        token = "".join(
            chr(0x4E00 + int.from_bytes(digest[index * 2:index * 2 + 2], "big") % (0x9FA5 - 0x4E00 + 1))
            for index in range(16))
        title = f"{self.config.generated_label} {token}"
        if fuzzy:
            replacement = "f" if title[-1] != "f" else "e"
            title = title[:-1] + replacement
        return title

    def _date(self, output_type: str, key: int) -> str | None:
        if _stable_int(self.config.seed, output_type, key, "date_absent", modulo=100) < self.config.missing("date"):
            return None
        precision = ("day", "month", "year")[
            _stable_int(self.config.seed, output_type, key, "date_precision", modulo=3)]
        year = 2018 + _stable_int(self.config.seed, output_type, key, "year", modulo=8)
        month = 1 + _stable_int(self.config.seed, output_type, key, "month", modulo=12)
        day = 1 + _stable_int(self.config.seed, output_type, key, "day", modulo=28)
        if precision == "year":
            return f"{year:04d}"
        if precision == "month":
            return f"{year:04d}-{month:02d}"
        return f"{year:04d}-{month:02d}-{day:02d}"

    def _authors(self, output_type: str, key: int) -> list[str]:
        count = 1 + _stable_int(self.config.seed, output_type, key, "author_count", modulo=3)
        pool = self.config.author_pool_size
        names: list[str] = []
        for position in range(count):
            candidate = _stable_int(self.config.seed, output_type, key, "author", position, modulo=pool)
            while _author_name(candidate) in names:
                candidate = (candidate + 1) % pool
            names.append(_author_name(candidate))
        return names

    def _keywords(self, output_type: str, key: int) -> list[str]:
        count = 2 + _stable_int(self.config.seed, output_type, key, "keyword_count", modulo=3)
        return [f"SYNTHETIC关键词{_stable_int(self.config.seed, output_type, key, 'kw', index, modulo=1000):03d}"
                for index in range(count)]

    def _base_content(self, output_type: OutputType, key: int) -> dict[str, Any]:
        """仅由类型和规范键决定的内容，保证跨来源重复记录除来源元数据外完全一致。"""
        seed = self.config.seed
        missing = self.config.missing
        date = self._date(output_type, key)
        authors = self._authors(output_type, key)
        field_code = self.config.field_codes[
            _stable_int(seed, output_type, key, "field", modulo=len(self.config.field_codes))]
        common: dict[str, Any] = {
            "title": self._title(output_type, key),
            "type": output_type,
            "date": date,
            "authors": [{"name": name, "order": index + 1, "role": "author",
                         "affiliation": "SYNTHETIC 合成机构"}
                        for index, name in enumerate(authors)],
            "fields": [field_code],
        }
        if output_type == "paper":
            has_doi = _stable_int(seed, output_type, key, "paper_doi", modulo=100) >= missing("paper_doi")
            has_venue = _stable_int(seed, output_type, key, "paper_venue", modulo=100) >= missing("paper_venue")
            has_abstract = _stable_int(seed, output_type, key, "paper_abstract", modulo=100) >= missing("paper_abstract")
            has_keywords = _stable_int(seed, output_type, key, "paper_keywords", modulo=100) >= missing("paper_keywords")
            has_citation = _stable_int(seed, output_type, key, "paper_citation", modulo=100) >= missing("paper_citation")
            common.update({
                "doi": f"10.9999/syn.paper.{key:06d}" if has_doi else None,
                "venue": f"SYNTHETIC 期刊 {key % 17 + 1:02d}" if has_venue else None,
                "abstract": f"SYNTHETIC 合成摘要论文-{key:06d}，仅用于数据链路验收。" if has_abstract else None,
                "keywords": self._keywords(output_type, key) if has_keywords else None,
                "citationCount": _stable_int(seed, output_type, key, "citation", modulo=500) if has_citation else None,
                "details": {
                    "volume": str(key % 40 + 1),
                    "issue": str(key % 12 + 1),
                    "pages": f"{key % 200 + 1}-{key % 200 + 12}",
                    "citationSource": "SYNTHETIC",
                },
            })
        elif output_type == "patent":
            has_no = _stable_int(seed, output_type, key, "patent_no", modulo=100) >= missing("patent_no")
            has_applicant = _stable_int(seed, output_type, key, "patent_applicant", modulo=100) >= missing("patent_applicant")
            has_filing = _stable_int(seed, output_type, key, "patent_filing", modulo=100) >= missing("patent_filing")
            has_grant = _stable_int(seed, output_type, key, "patent_grant", modulo=100) >= missing("patent_grant")
            has_legal = _stable_int(seed, output_type, key, "patent_legal", modulo=100) >= missing("patent_legal")
            year = 2018 + _stable_int(seed, output_type, key, "patent_year", modulo=8)
            common.update({
                "patentNo": f"CN{(key + 1) % 1_000_000_000:09d}A" if has_no else None,
                "legalStatus": ("实质审查", "已授权", "已失效")[
                    _stable_int(seed, output_type, key, "legal", modulo=3)] if has_legal else None,
                "details": {
                    "patentType": "发明",
                    "applicant": f"SYNTHETIC 申请人 {key % 23 + 1:02d}" if has_applicant else None,
                    "filingDate": f"{year:04d}-{key % 12 + 1:02d}-{key % 28 + 1:02d}" if has_filing else None,
                    "grantDate": f"{year + 1:04d}-{key % 12 + 1:02d}-{key % 28 + 1:02d}" if has_grant else None,
                },
            })
        elif output_type == "project":
            has_no = _stable_int(seed, output_type, key, "project_no", modulo=100) >= missing("project_no")
            has_category = _stable_int(seed, output_type, key, "project_category", modulo=100) >= missing("project_category")
            has_start = _stable_int(seed, output_type, key, "project_start", modulo=100) >= missing("project_start")
            has_end = _stable_int(seed, output_type, key, "project_end", modulo=100) >= missing("project_end")
            year = 2018 + _stable_int(seed, output_type, key, "project_year", modulo=7)
            common["details"] = {
                "projectNo": f"SYN-{year}-{key:06d}" if has_no else None,
                "leaderName": authors[0],
                "category": ("基础研究", "应用研究", "技术开发")[
                    _stable_int(seed, output_type, key, "category", modulo=3)] if has_category else None,
                "startDate": f"{year:04d}-01-01" if has_start else None,
                "endDate": f"{year + 2:04d}-12-31" if has_end else None,
            }
        else:
            has_level = _stable_int(seed, output_type, key, "award_level", modulo=100) >= missing("award_level")
            has_body = _stable_int(seed, output_type, key, "award_body", modulo=100) >= missing("award_body")
            common["details"] = {
                "awardName": f"SYNTHETIC 合成科技奖-{key:06d}",
                "awardLevel": ("一等奖", "二等奖", "三等奖")[
                    _stable_int(seed, output_type, key, "level", modulo=3)] if has_level else None,
                "awardingBody": f"SYNTHETIC 评定机构 {key % 11 + 1:02d}" if has_body else None,
            }
        return common

    def _apply_update(self, content: dict[str, Any], output_type: OutputType, key: int) -> None:
        """增量更新只改类型可见字段，确保 content_fingerprint 与版本递增。"""
        if output_type == "paper":
            base = content.get("citationCount")
            content["citationCount"] = (base or 0) + 5 + _stable_int(
                self.config.seed, output_type, key, "update", modulo=3)
        elif output_type == "patent":
            content["legalStatus"] = "已授权（更新）"
        elif output_type == "project":
            content["details"]["category"] = "SYNTHETIC 更新类别"
        else:
            content["details"]["awardLevel"] = "SYNTHETIC 更新等级"

    def _raw_record(self, output_type: OutputType, key: int, external_id: str, *,
                    version: int, fetched_at: str, fuzzy: bool = False, updated: bool = False,
                    duplicate: bool = False) -> dict[str, Any]:
        content = self._base_content(output_type, key)
        if updated:
            self._apply_update(content, output_type, key)
        if fuzzy:
            content["title"] = self._title(output_type, key, fuzzy=True)
            if output_type == "paper":
                content["doi"] = None
            elif output_type == "patent":
                content["patentNo"] = None
        payload = dict(content)
        payload.update({
            "synthetic": True,
            "source_code": self.source.source_code,
            "source_url": f"https://{self.source.domain}/records/{external_id}",
            "fetched_at": fetched_at,
            "external_id": external_id,
            "source_version": version,
        })
        return payload

    def _duplicate_target_keys(self) -> list[int]:
        """重复记录只指向带年份的规范键，避免同年份缺失策略把合法重复判为待审。"""
        canonical_total = self.config.canonical_per_type()
        chosen: list[int] = []
        for key in range(self.slot.duplicate_start, canonical_total):
            if len(chosen) >= self.slot.duplicates:
                break
            if self._date(self.source.source_type, key) is not None:
                chosen.append(key)
        if len(chosen) < self.slot.duplicates:
            raise ValueError("重复记录目标键可用数量不足")
        return chosen

    def _base_keys(self) -> list[tuple[int, str, bool, bool]]:
        keys: list[tuple[int, str, bool, bool]] = []
        for key in range(self.slot.start, self.slot.start + self.slot.own):
            external_id = f"syn-{self.source.source_type}-{self.source.slot}-{key:06d}"
            keys.append((key, external_id, False, False))
        for key in self._duplicate_target_keys():
            external_id = f"syn-{self.source.source_type}-{self.source.slot}-dup-{key:06d}"
            fuzzy = key in self.config.fuzzy_duplicate_keys
            keys.append((key, external_id, fuzzy, True))
        return keys

    def _incremental_specs(self) -> list[tuple[int, str, bool, bool, bool]]:
        """返回 (规范键, external_id, fuzzy, duplicate, updated) 序列。"""
        owned = list(range(self.slot.start, self.slot.start + self.slot.own))
        records: list[tuple[int, str, bool, bool, bool]] = []
        for key in owned[:self.config.incremental.updates_per_source]:
            external_id = f"syn-{self.source.source_type}-{self.source.slot}-{key:06d}"
            records.append((key, external_id, False, False, True))
        canonical_total = sum(item.own for item in self.config.slots.values())
        source_index = self.config.source_index(self.source.source_code)
        new_start = canonical_total + source_index * self.config.incremental.new_per_source
        for offset in range(self.config.incremental.new_per_source):
            key = new_start + offset
            external_id = f"syn-{self.source.source_type}-{self.source.slot}-new-{key:06d}"
            records.append((key, external_id, False, False, False))
        return records

    def page_ids(self, generation: int) -> list[str]:
        if generation == self.config.base_generation:
            total = self.slot.own + self.slot.duplicates
            return [f"page-{index:04d}" for index in range(1, (total + self.config.page_size - 1) // self.config.page_size + 1)]
        if generation == self.config.incremental_generation:
            total = self.config.incremental.updates_per_source + self.config.incremental.new_per_source
            page_size = self.config.incremental.page_size
            return [f"chg-{index:04d}" for index in range(1, (total + page_size - 1) // page_size + 1)] if total else []
        raise ValueError(f"未知采集代际 {generation}")

    def _build_page(self, page_id: str) -> Page:
        failures = self.config.retry_injection.get(str(self.config.base_generation), {}).get(page_id, [])
        if page_id.startswith("page-"):
            generation = self.config.base_generation
            number = int(page_id.split("-", 1)[1])
            all_items = self._base_keys()
            page_size = self.config.page_size
            chunk = all_items[(number - 1) * page_size:number * page_size]
            timestamp = self.config.base_fetched_at
            updated_keys = set(range(
                self.slot.start,
                self.slot.start + min(self.config.incremental.updates_per_source, self.slot.own)))
            records = []
            for key, external_id, fuzzy, duplicate in chunk:
                latest = self.refetch_latest and not duplicate and not fuzzy and key in updated_keys
                records.append(Record.model_validate(self._raw_record(
                    self.source.source_type, key, external_id,
                    version=2 if latest else 1,
                    fetched_at=self.config.incremental_fetched_at if latest else timestamp,
                    fuzzy=fuzzy, duplicate=duplicate, updated=latest)))
        elif page_id.startswith("chg-"):
            generation = self.config.incremental_generation
            failures = self.config.retry_injection.get(str(generation), {}).get(page_id, [])
            number = int(page_id.split("-", 1)[1])
            all_items = self._incremental_specs()
            page_size = self.config.incremental.page_size
            chunk = all_items[(number - 1) * page_size:number * page_size]
            timestamp = self.config.incremental_fetched_at
            records = [
                Record.model_validate(self._raw_record(
                    self.source.source_type, key, external_id,
                    version=2 if updated else 1, fetched_at=timestamp, fuzzy=fuzzy, updated=updated))
                for key, external_id, fuzzy, duplicate, updated in chunk
            ]
        else:
            raise KeyError(page_id)
        checkpoint = f"cursor:{self.source.source_code}:g{generation}:{page_id}:{records[-1].external_id if records else '-'}"
        return Page(records=records, failed=0, checkpoint=checkpoint, failures=failures)

    def page(self, page_id: str) -> Page:
        if page_id not in self._cache:
            self._cache[page_id] = self._build_page(page_id)
        return self._cache[page_id]

    def fetch(self, shard_id: str, failures: int) -> Page:
        """按 engine 记录的本分片失败次数注入可重试故障，随后返回确定性页面。"""
        page = self.page(shard_id)
        if failures < len(page.failures):
            raise SyntheticFailure(page.failures[failures] == "retryable")
        return page

    def total_records(self, generation: int) -> int:
        return sum(len(self.page(page_id).records) for page_id in self.page_ids(generation))


def tiny_config() -> CatalogConfig:
    """测试用最小四类目录；仍保留合成标记、重复和增量语义。"""
    sources: list[SourceDef] = []
    slots = {"a": Slot(start=0, own=8, duplicates=0), "b": Slot(start=8, own=4, duplicates=2, duplicate_start=0)}
    licenses = {"a": "CC0-1.0（合成数据声明）", "b": "CC-BY-4.0（合成数据声明）"}
    index = 0
    for kind in ("paper", "patent", "project", "award"):
        for slot in ("a", "b"):
            index += 1
            sources.append(SourceDef(
                etl_source_id=9300 + index, source_id=str(9300 + index),
                source_code=f"syn-{kind}-{slot}", source_name=f"SYNTHETIC {kind} 来源 {slot.upper()}",
                source_type=kind, slot=slot, domain=f"{kind}-{slot}.scholaris.invalid",
                config_version="c2-03-test-v1",
                mock_data_ref="data-plane/config/c2-03-synthetic-catalog.json",
                license=licenses[slot], attribution=f"SCHOLARIS 合成数据（{kind}/{slot}）",
                rate_limit=RateLimit(request_interval_seconds=10 if slot == "a" else 12,
                                     concurrency=2 if slot == "a" else 1),
                crawl_delay=10 if slot == "a" else 12,
            ))
    return CatalogConfig(
        seed="scholaris-c2-03-test-seed", taxonomy_version="synthetic-test-v1",
        field_codes=["SYN-F01", "SYN-F02"], page_size=4,
        incremental=IncrementalSpec(updates_per_source=2, new_per_source=1, page_size=2),
        slots=slots, fuzzy_duplicate_keys=[1], author_pool_size=40,
        base_fetched_at="2026-12-17T00:00:00Z", incremental_fetched_at="2026-12-17T01:00:00Z",
        retry_injection={"0": {"page-0001": ["retryable"]}, "1": {}},
        missing_percent={key: 0 for key in DEFAULT_MISSING_PERCENT},
        sources=sources,
    )
