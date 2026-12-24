"""内部 ETL 值模型；公开事件严格使用冻结契约字段。"""
from datetime import datetime, timezone
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator


class Model(BaseModel):
    model_config = ConfigDict(extra="forbid", validate_assignment=True)


class Author(Model):
    original_name: str
    display_name: str
    name_norm: str
    author_order: int | None = Field(default=None, gt=0)
    author_role: str | None = None
    raw_affiliation: str | None = None
    institution_ids: list[int] = Field(default_factory=list)
    orcid: str | None = None
    scholar_id: int | None = None


class SourceSpec(Model):
    source_id: int = Field(gt=0)
    source_code: str = Field(min_length=1, max_length=64)
    attribution: str | None = Field(default=None, max_length=255)
    robots_allowed: bool
    license: str = Field(min_length=1)
    rate_limit: float = Field(gt=0, le=1)
    approved: bool
    synthetic: bool
    taxonomy_version: str
    institution_aliases: dict[str, list[int]]
    field_mapping: dict[str, str]
    field_keywords: dict[str, str]


class CleanedRecord(Model):
    external_id: str | None
    source_id: int
    source_code: str
    attribution: str | None = None
    source_url: str | None
    fetched_at: datetime | None
    source_version: int = Field(ge=1)
    snapshot_key: str | None = None
    attribution: str | None = None
    synthetic: bool
    output_type: Literal["paper", "patent", "project", "award", "UNKNOWN"]
    title: str
    title_norm: str
    related_year: int | None
    related_month: int | None
    related_date: str | None
    date_precision: Literal["day", "month", "year", "unknown"]
    authors: list[Author]
    doi_norm: str | None
    patent_no: str | None
    venue: str | None
    abstract: str | None
    keywords: list[str] | None
    citation_count: int | None = Field(ge=0)
    legal_status: str | None
    fields: list[str]
    primary_field: str | None
    taxonomy_version: str
    institution_ids: list[int]
    # 四类详情字段及缺失标记保留在归并审计快照，避免丢失基线无列字段。
    details: dict[str, str | int | list[str] | None]
    warnings: list[str] = Field(default_factory=list)

    @field_validator("fetched_at")
    @classmethod
    def utc(cls, value: datetime | None) -> datetime | None:
        if value is not None:
            if value.tzinfo is None:
                raise ValueError("fetched_at 必须带时区")
            return value.astimezone(timezone.utc)
        return None


class Receipt(Model):
    event_id: str = Field(pattern=r"^[A-Za-z0-9_-]{1,64}$")
    task_id: str = Field(pattern=r"^[A-Za-z0-9_-]{1,64}$")
    shard_id: str = Field(pattern=r"^[A-Za-z0-9_-]{1,64}$")
    trace_id: str = Field(pattern=r"^[A-Za-z0-9_-]{1,64}$")


class Decision(Model):
    action: Literal["match", "review", "new"]
    score: float | None = None
    reason: str


class Scholar(Model):
    id: int | None = None
    name_norm: str
    orcid: str | None = None
    institutions: set[int] | None = None
    collaborators: set[int] | None = None
    fields: set[str] | None = None


class MergeResult(Model):
    input: int
    created: int = 0
    updated: int = 0
    unchanged: int = 0
    governance: int = 0
    notices: int = 0  # 已写事实同时登记的分类治理项，不与主处理计数重复。
    replayed: bool = False
    output_ids: list[int] = Field(default_factory=list)
