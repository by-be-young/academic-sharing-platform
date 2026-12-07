"""数据面核心强类型模型，对齐 schema.sql 与 contracts/events/scholaris.asyncapi.yaml。"""

from __future__ import annotations

import re
from enum import Enum
from typing import Any

from pydantic import BaseModel, ConfigDict, Field, model_validator

_ID_PATTERN = re.compile(r"^[A-Za-z0-9_-]{1,64}$")


def validate_contract_id(value: str, field_name: str = "id") -> str:
    """校验契约 D-01 不透明 ASCII 标识（^[A-Za-z0-9_-]+$，长度 1..64）。"""
    if not isinstance(value, str) or not _ID_PATTERN.match(value):
        raise ValueError(f"{field_name} 不符合契约 Id 格式: {value!r}")
    return value


class OutputType(str, Enum):
    """成果类型判别列，对齐 out_output.output_type 与 UNKNOWN 兜底。"""

    PAPER = "paper"
    PATENT = "patent"
    PROJECT = "project"
    AWARD = "award"
    UNKNOWN = "UNKNOWN"


class DatePrecision(str, Enum):
    """日期精度枚举，对齐 out_output.date_precision。"""

    DAY = "day"
    MONTH = "month"
    YEAR = "year"
    UNKNOWN = "unknown"


class ChangeKind(str, Enum):
    """增量变更分类（SPEC-ETL-003 R3）。"""

    NEW = "NEW"
    UNCHANGED = "UNCHANGED"
    UPDATED = "UPDATED"
    REMOVED = "REMOVED"


class SourceCompleteness(str, Enum):
    """来源完整度口径（SPEC-ETL-002 §2.2 G）。"""

    SINGLE = "single"
    MULTI = "multi"


class SourceSpec(BaseModel):
    """数据源准入声明（SPEC-COLL-001 / SPEC-ETL-001 §2.4）。"""

    model_config = ConfigDict(frozen=True)

    source_id: int
    source_code: str
    source_name: str
    robots_allowed: bool | None
    license: str | None
    rate_limit: float | None
    supports_diff: bool = False
    is_mock: bool = False

    def validate_compliance(self) -> None:
        if self.robots_allowed is not True:
            raise ValueError(f"数据源 {self.source_code} 未允许 robots 采集")
        if not self.license or not self.license.strip():
            raise ValueError(f"数据源 {self.source_code} 缺少 license 登记")
        if self.rate_limit is None or not (0 < self.rate_limit <= 1.0):
            raise ValueError(f"数据源 {self.source_code} rate_limit 非法: {self.rate_limit}")


class RawAuthor(BaseModel):
    """原始采集作者/发明人/负责人/获奖人结构。"""

    name: str
    orcid: str | None = None
    author_order: int | None = None
    author_role: str | None = None
    raw_affiliation: str | None = None
    institutions: list[str] = Field(default_factory=list)


class RawRecord(BaseModel):
    """采集落地 OBS 快照的原始记录输入。"""

    external_id: str
    output_type: str | None
    title: str | None
    source_url: str | None
    fetched_at: str | None
    snapshot_key: str | None = None
    publish_date: str | None = None
    year: int | str | None = None
    doi: str | None = None
    patent_no: str | None = None
    project_no: str | None = None
    venue: str | None = None
    volume: str | None = None
    issue: str | None = None
    pages: str | None = None
    patent_type: str | None = None
    legal_status: str | None = None
    applicants: list[str] = Field(default_factory=list)
    application_date: str | None = None
    grant_date: str | None = None
    category: str | None = None
    output_status: str | None = None
    starts_on: str | None = None
    ends_on: str | None = None
    award_name: str | None = None
    award_level: str | None = None
    awarding_body: str | None = None
    abstract: str | None = None
    keywords: list[str] = Field(default_factory=list)
    fields: list[str] = Field(default_factory=list)
    citation_count: int | str | None = None
    authors: list[RawAuthor] = Field(default_factory=list)
    is_simulated: bool = False
    source_record_version: int = 1
    extra: dict[str, Any] = Field(default_factory=dict)


class CleanedAuthor(BaseModel):
    """清洗后的作者结构（SPEC-ETL-001 R2/R3/R11）。"""

    original_name: str
    name_norm: str
    orcid: str | None
    author_order: int | None
    author_role: str | None
    raw_affiliation: str | None
    institution_names: list[str] = Field(default_factory=list)
    institution_ids: list[int] = Field(default_factory=list)
    missing_fields: list[str] = Field(default_factory=list)


class CleanedRecord(BaseModel):
    """清洗归一后的标准化成果记录，直接衔接去重、消歧与 merge 写入。"""

    external_id: str
    output_type: OutputType
    title: str
    title_norm: str
    related_year: int | None
    related_month: int | None
    related_date: str | None
    date_precision: DatePrecision
    source_id: int
    source_code: str
    source_url: str | None
    fetched_at: str | None
    snapshot_key: str | None
    is_simulated: bool = False
    is_public: bool = True
    source_record_version: int = 1
    # 四类成果特有与公共字段
    doi: str | None = None
    patent_no: str | None = None
    project_no: str | None = None
    venue: str | None = None
    volume: str | None = None
    issue: str | None = None
    pages: str | None = None
    patent_type: str | None = None
    legal_status: str | None = None
    output_status: str | None = None
    applicants: list[str] = Field(default_factory=list)
    application_date: str | None = None
    grant_date: str | None = None
    category: str | None = None
    starts_on: str | None = None
    ends_on: str | None = None
    award_name: str | None = None
    award_level: str | None = None
    awarding_body: str | None = None
    abstract: str | None = None
    keywords: list[str] = Field(default_factory=list)
    citation_count: int | None = None
    # 下游检索与统计所需字段（SPEC-ETL-001 §2.6）
    authors: list[CleanedAuthor] = Field(default_factory=list)
    institution_ids: list[int] = Field(default_factory=list)
    institution_names: list[str] = Field(default_factory=list)
    field_codes: list[str] = Field(default_factory=list)
    primary_field_code: str | None = None
    taxonomy_version: str = "v1"
    unclassified: bool = False
    source_codes: list[str] = Field(default_factory=list)
    source_count: int = 1
    source_completeness: SourceCompleteness = SourceCompleteness.SINGLE
    # 质量与追溯标记（SPEC-ETL-001 R8/R9/R11）
    missing_fields: list[str] = Field(default_factory=list)
    truncated_fields: list[str] = Field(default_factory=list)
    privacy_dropped_count: int = 0
    dq_warnings: list[str] = Field(default_factory=list)
    content_hash: str | None = None
    fingerprint_version: str = "v1"

    @model_validator(mode="after")
    def validate_date_precision(self) -> CleanedRecord:
        # 强制校验日期精度四态一致性（对齐 schema.sql out_output CHECK 约束）
        p = self.date_precision
        if p is DatePrecision.UNKNOWN:
            if self.related_year is not None or self.related_month is not None or self.related_date is not None:
                raise ValueError("date_precision=unknown 时年月日必须全为空")
        elif p is DatePrecision.YEAR:
            if self.related_year is None or self.related_month is not None or self.related_date is not None:
                raise ValueError("date_precision=year 时仅 related_year 非空")
        elif p is DatePrecision.MONTH:
            if self.related_year is None or self.related_month is None or self.related_date is not None:
                raise ValueError("date_precision=month 时需 related_year 与 related_month 非空且 related_date 为空")
        elif p is DatePrecision.DAY:
            if self.related_year is None or self.related_month is None or self.related_date is None:
                raise ValueError("date_precision=day 时年月日均必须非空")
        return self


class CleanResult(BaseModel):
    """批量清洗输出及质量计数（SPEC-ETL-001 §2.1）。"""

    records: list[CleanedRecord] = Field(default_factory=list)
    total: int = 0
    succeeded: int = 0
    skipped: int = 0
    rejected: int = 0
    unclassified_count: int = 0
    privacy_dropped_count: int = 0
    truncated_count: int = 0
    warnings: list[str] = Field(default_factory=list)


class OutputIngestedPayload(BaseModel):
    """契约 OutputIngestedPayload（contracts/events/scholaris.asyncapi.yaml）。"""

    model_config = ConfigDict(frozen=True)

    outputId: str
    outputVersion: int
    scholarIds: list[str]
    type: str
    sourceIds: list[str]
    change: str

    @model_validator(mode="after")
    def validate_contract(self) -> OutputIngestedPayload:
        validate_contract_id(self.outputId, "outputId")
        if self.outputVersion < 1:
            raise ValueError(f"outputVersion 必须 >= 1，当前 {self.outputVersion}")
        if self.type not in {"paper", "patent", "project", "award"}:
            raise ValueError(f"非法成果类型: {self.type}")
        if self.change not in {"created", "updated", "removed"}:
            raise ValueError(f"非法变更类型: {self.change}")
        for sid in self.scholarIds:
            validate_contract_id(sid, "scholarId")
        for src_id in self.sourceIds:
            validate_contract_id(src_id, "sourceId")
        return self

    def to_dict(self) -> dict[str, Any]:
        return {
            "outputId": self.outputId,
            "outputVersion": self.outputVersion,
            "scholarIds": list(self.scholarIds),
            "type": self.type,
            "sourceIds": list(self.sourceIds),
            "change": self.change,
        }


class EventEnvelope(BaseModel):
    """统一领域事件信封（contracts/events/scholaris.asyncapi.yaml EventEnvelope）。"""

    model_config = ConfigDict(frozen=True)

    eventId: str
    eventType: str
    occurredAt: str
    producer: str
    traceId: str
    payload: dict[str, Any]
    version: int = 1

    @model_validator(mode="after")
    def validate_envelope(self) -> EventEnvelope:
        validate_contract_id(self.eventId, "eventId")
        validate_contract_id(self.traceId, "traceId")
        if not self.eventType.strip():
            raise ValueError("eventType 不能为空")
        if not self.producer.strip():
            raise ValueError("producer 不能为空")
        if self.version != 1:
            raise ValueError(f"事件信封 version 固定为 1，当前 {self.version}")
        if not self.occurredAt.endswith("Z") and "+00:00" not in self.occurredAt:
            raise ValueError(f"occurredAt 必须为 UTC ISO-8601 格式: {self.occurredAt}")
        return self

    def to_dict(self) -> dict[str, Any]:
        return {
            "eventId": self.eventId,
            "eventType": self.eventType,
            "occurredAt": self.occurredAt,
            "producer": self.producer,
            "traceId": self.traceId,
            "version": self.version,
            "payload": dict(self.payload),
        }
