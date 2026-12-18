"""固定合成输入和故障序列；唯一输入为已登记的本地 JSON。"""
import json
from pathlib import Path
from typing import Any, Literal

from pydantic import Field

from collector.models import Model


class SyntheticFailure(RuntimeError):
    def __init__(self, retryable: bool):
        super().__init__("SYNTHETIC_TEMPORARY" if retryable else "SYNTHETIC_PERMANENT")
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
    def __init__(self, path: Path):
        raw = json.loads(path.read_text(encoding="utf-8"))
        self.pages = {key: Page.model_validate(page) for key, page in raw.items()}

    def fetch(self, shard_id: str, failures: int) -> Page:
        page = self.pages[shard_id]
        if failures < len(page.failures):
            raise SyntheticFailure(page.failures[failures] == "retryable")
        return page
