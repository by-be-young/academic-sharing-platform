"""固定合成输入和故障序列；唯一输入为已登记的本地 JSON。"""
import json
from pathlib import Path
from typing import Any, Literal

from pydantic import Field

from collector.models import Model
from collector.sources.errors import FetchFailure


class SyntheticFailure(FetchFailure):
    """固定合成输入的故障注入异常，保留既有原因码。"""

    def __init__(self, retryable: bool):
        super().__init__("SYNTHETIC_TEMPORARY" if retryable else "SYNTHETIC_PERMANENT", retryable)


class Record(Model):
    """合成来源记录；ETL 扩展字段可选，旧固定样例保持兼容。"""

    synthetic: Literal[True] = True
    source_code: str
    source_url: str = Field(pattern=r"^https://[a-z0-9.-]+\.invalid/")
    title: str = Field(pattern="^SYNTHETIC ")
    fetched_at: str
    external_id: str | None = None
    source_version: int = Field(default=1, ge=1)
    type: Literal["paper", "patent", "project", "award"] | None = None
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


class Page(Model):
    records: list[Record]
    failed: int = Field(default=0, ge=0)
    checkpoint: str | None
    failures: list[Literal["retryable", "permanent"]] = Field(default_factory=list)


class SyntheticSource:
    def __init__(self, path: Path):
        raw = json.loads(path.read_text(encoding="utf-8"))
        self.pages = {key: Page.model_validate(page) for key, page in raw.items()}

    def fetch(self, shard_id: str, failures: int) -> Page:
        page = self.pages[shard_id]
        if failures < len(page.failures):
            raise SyntheticFailure(page.failures[failures] == "retryable")
        return page
