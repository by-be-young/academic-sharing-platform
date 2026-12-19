"""真实公开来源配置与记录模型：与合成来源强隔离，仍需通过统一准入门禁。"""
import json
import re
from datetime import date
from pathlib import Path
from typing import Any, Literal
from urllib.parse import urlsplit

from pydantic import Field, field_validator, model_validator

from collector.models import Id, Model
from collector.sources import RateLimit, Source


class RealRecord(Model):
    """真实来源公开元数据记录；synthetic 固定为 False，禁止 .invalid 来源地址。"""

    synthetic: Literal[False] = False
    source_code: str = Field(min_length=1, max_length=64)
    source_url: str = Field(min_length=1, max_length=1024)
    title: str = Field(min_length=1)
    fetched_at: str = Field(min_length=1)
    external_id: str = Field(min_length=1, max_length=255)
    source_version: int = Field(ge=1)
    type: Literal["paper", "patent", "project", "award"] = "paper"
    date: str | None = None
    authors: list[dict[str, Any]] | None = None
    doi: str | None = None
    patentNo: str | None = None
    venue: str | None = None
    abstract: str | None = None
    keywords: list[str] | None = None
    citationCount: int | None = Field(default=None, ge=0)
    legalStatus: str | None = None
    fields: list[str] | None = None
    details: dict[str, Any] | None = None

    @field_validator("source_url")
    @classmethod
    def public_url(cls, value: str) -> str:
        parsed = urlsplit(value)
        host = (parsed.hostname or "").lower()
        if parsed.scheme != "https" or not host or host.endswith(".invalid") or host == "localhost":
            raise ValueError("真实记录 source_url 必须为 https 公网地址且不得为 .invalid")
        return value


class RealPage(Model):
    """真实抓取分页结果；synthetic 固定为 False，快照据此与合成数据隔离。"""

    synthetic: Literal[False] = False
    records: list[RealRecord] = Field(default_factory=list)
    failed: int = Field(default=0, ge=0)
    checkpoint: str | None = None


class RealSourceDef(Model):
    """真实公开源定义；to_source 强制绑定 synthetic=false 与 http_json 访问方式。"""

    etl_source_id: int = Field(gt=0)
    source_id: Id
    source_code: str = Field(min_length=1, max_length=64)
    source_name: str = Field(min_length=1)
    source_type: Literal["paper", "patent", "project", "award"]
    access_method: Literal["http_json"] = "http_json"
    domain: str = Field(min_length=1, max_length=253)
    config_version: str = Field(min_length=1)
    mock_data_ref: str = Field(min_length=1, max_length=255)
    status: Literal["active", "inactive", "degraded"] = "active"
    permission_status: Literal["approved", "pending", "rejected"] = "pending"
    robots_allowed: bool | None = None
    license: str | None = None
    attribution: str | None = Field(default=None, max_length=255)
    rate_limit: RateLimit | None = None
    crawl_delay: float | None = Field(default=None, ge=0, allow_inf_nan=False)
    paid: bool = False
    requires_login: bool = False
    requires_captcha: bool = False
    synthetic: Literal[False] = False

    def effective_interval(self) -> float:
        """与 COLL-001 一致的最严请求间隔：配置、默认 10 秒与硬下限 2 秒取最大。"""
        configured = self.rate_limit.request_interval_seconds if self.rate_limit else None
        return max(2.0, 10.0 if configured is None else configured, self.crawl_delay or 0.0)

    def to_source(self) -> Source:
        """转换为 collector 统一准入模型并触发合成/真实一致性校验。"""
        return Source.model_validate(self.model_dump(exclude={"etl_source_id", "source_code"}))

    def to_registration(self) -> dict[str, Any]:
        """转换为来源登记字典，保留真实源地址与离线替身边界。"""
        payload = self.to_source().model_dump()
        payload.update(etl_source_id=self.etl_source_id, source_code=self.source_code)
        return payload

    def to_etl_source(self, taxonomy_version: str, field_mapping: dict[str, str],
                      field_keywords: dict[str, str]) -> dict[str, Any]:
        """转换为 ETL SourceSpec，显式标记 synthetic=false 与真实领域映射。"""
        effective_interval = self.effective_interval()
        return {
            "source_id": self.etl_source_id,
            "source_code": self.source_code,
            "attribution": self.attribution,
            "robots_allowed": self.robots_allowed is True,
            "license": self.license or "",
            "rate_limit": min(1.0, 1.0 / effective_interval),
            "approved": self.permission_status == "approved" and self.status == "active",
            "synthetic": False,
            "taxonomy_version": taxonomy_version,
            "institution_aliases": {},
            "field_mapping": dict(field_mapping),
            "field_keywords": dict(field_keywords),
        }


class OpenAlexApiConfig(Model):
    """OpenAlex Works API 查询边界；只允许 HTTPS 与固定注册内域名。"""

    scheme: Literal["https"] = "https"
    base_url: str = Field(min_length=1)
    path: str = Field(default="/works", pattern=r"^/[A-Za-z0-9/_-]+$")
    user_agent: str = Field(min_length=1, max_length=255)
    select: list[str] = Field(min_length=1)
    per_page: int = Field(default=100, ge=1, le=200)
    max_pages: int = Field(default=1, ge=1, le=10000)
    base_filter: str | None = Field(default=None, max_length=512)
    incremental_filter: str = Field(default="from_publication_date", pattern=r"^[a-z_]+$")
    request_timeout_seconds: float = Field(default=30, gt=0, le=120, allow_inf_nan=False)
    max_response_bytes: int = Field(default=5_000_000, ge=1024, le=50_000_000)

    @field_validator("incremental_filter")
    @classmethod
    def incremental_filter_free_public(cls, value: str) -> str:
        """仅允许免费公开 API 可用的增量过滤，拒绝付费 daily sync 过滤以免越权抓取。"""
        if value != "from_publication_date":
            raise ValueError(
                "增量过滤仅允许免费公开 API 支持的 from_publication_date；"
                "from_updated_date/from_created_date 属于付费 daily sync 计划")
        return value

    @field_validator("select")
    @classmethod
    def select_fields(cls, values: list[str]) -> list[str]:
        if len(set(values)) != len(values):
            raise ValueError("select 字段不得重复")
        if any(not re.fullmatch(r"[a-z_]+", item) for item in values):
            raise ValueError("select 字段仅允许小写标识符")
        return values

    @field_validator("base_filter")
    @classmethod
    def filter_text(cls, value: str | None) -> str | None:
        if value is not None and re.search(r"[\s\x00-\x1f]", value):
            raise ValueError("base_filter 不得包含空白或控制字符")
        return value


class OpenAlexConfig(Model):
    """真实 OpenAlex 接入配置；缺少显式 synthetic=false 或人工批准时不启用。"""

    schema_version: int = Field(default=1, ge=1)
    synthetic: Literal[False] = False
    source: RealSourceDef
    api: OpenAlexApiConfig
    taxonomy_version: str = Field(min_length=1)
    field_codes: list[str] = Field(min_length=1)
    field_names: dict[str, str] = Field(default_factory=dict)
    field_mapping: dict[str, str] = Field(default_factory=dict)
    field_keywords: dict[str, str] = Field(default_factory=dict)
    incremental_since: str = Field(pattern=r"^\d{4}-\d{2}-\d{2}$")
    publish_real: bool = False

    @model_validator(mode="after")
    def validate_bindings(self) -> "OpenAlexConfig":
        parsed = urlsplit(self.api.base_url)
        if (parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password
                or parsed.query or parsed.fragment or parsed.path not in ("", "/")
                or parsed.port not in (None, 443)):
            raise ValueError("OpenAlex base_url 必须为不含路径/查询/凭据的 HTTPS 地址")
        if parsed.hostname.lower() != self.source.domain.lower():
            raise ValueError("OpenAlex API 域名必须与来源注册域名一致")
        self.source.to_source()
        if len(set(self.field_codes)) != len(self.field_codes):
            raise ValueError("domain field_codes 不得重复")
        if any(not re.fullmatch(r"[A-Za-z0-9_-]+", code) for code in self.field_codes):
            raise ValueError("domain field_codes 仅允许字母数字下划线连字符")
        if any(code not in self.field_codes for code in self.field_names):
            raise ValueError("field_names 键必须位于 field_codes 中")
        if any(not str(name).strip() or len(str(name)) > 128 for name in self.field_names.values()):
            raise ValueError("field_names 名称必须为非空且不超过 128 字符")
        if any(code not in self.field_codes for code in self.field_mapping.values()):
            raise ValueError("field_mapping 目标必须位于 field_codes 中")
        if any(code not in self.field_codes for code in self.field_keywords.values()):
            raise ValueError("field_keywords 目标必须位于 field_codes 中")
        try:
            date.fromisoformat(self.incremental_since)
        except ValueError as error:
            raise ValueError("incremental_since 必须为有效日期") from error
        return self


def load_openalex_config(path: Path) -> OpenAlexConfig:
    """读取真实源配置；要求顶层与 source 显式声明 synthetic=false 且通过一致性校验。"""
    raw = json.loads(Path(path).read_text(encoding="utf-8"))
    if not isinstance(raw, dict) or raw.get("synthetic") is not False:
        raise ValueError("真实源配置必须显式声明 synthetic=false")
    source = raw.get("source")
    if not isinstance(source, dict) or source.get("synthetic") is not False:
        raise ValueError("真实源配置 source 必须显式声明 synthetic=false")
    return OpenAlexConfig.model_validate(raw)
