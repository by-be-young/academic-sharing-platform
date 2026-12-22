"""固定合成输入和故障序列；唯一输入为已登记的本地 JSON。"""
import json
from pathlib import Path
from typing import Any, Literal

from pydantic import Field, ValidationError

from collector.models import Model


class SyntheticFailure(RuntimeError):
    """只传递固定原因码，避免把错误页或校验原文写入回执。"""
    def __init__(self, retryable: bool, reason: str | None = None):
        super().__init__(reason or ("SYNTHETIC_TEMPORARY" if retryable else "SYNTHETIC_PERMANENT"))
        self.retryable = retryable


class Record(Model):
    synthetic: Literal[True]
    source_code: str
    source_url: str = Field(pattern=r"^https://[a-z0-9.-]+\.invalid/")
    title: str = Field(pattern="^SYNTHETIC ")
    fetched_at: str
    external_id: str | None = None
    source_version: int = Field(default=1, ge=1)
    type: Literal["paper", "patent", "project", "award"] | None = None
    date: str | None = None
    authors: list[dict[str, Any]] = Field(default_factory=list)
    attribution: str | None = None
    fields: list[str] = Field(default_factory=list)
    abstract: str | None = None
    venue: str | None = None
    keywords: list[str] | None = None
    citationCount: int | None = None
    outputStatus: str | None = None
    patentNo: str | None = None
    details: dict[str, Any] = Field(default_factory=dict)


class Page(Model):
    records: list[Record]
    failed: int = Field(default=0, ge=0)
    checkpoint: str | None
    failures: list[Literal["retryable", "permanent"]] = Field(default_factory=list)


class SyntheticSource:
    """保留异常页的分片标识，让执行器能为对应任务生成失败事件。"""
    def __init__(self, path: Path):
        raw = json.loads(path.read_text(encoding="utf-8"))
        self.pages: dict[str, Page | None] = {}
        for key, page in raw.items():
            try:
                self.pages[key] = Page.model_validate(page)
            except ValidationError:
                self.pages[key] = None

    def fetch(self, shard_id: str, failures: int) -> Page:
        page = self.pages.get(shard_id)
        if page is None:
            raise SyntheticFailure(False, "SYNTHETIC_INVALID_PAGE")
        if failures < len(page.failures):
            raise SyntheticFailure(page.failures[failures] == "retryable")
        return page
