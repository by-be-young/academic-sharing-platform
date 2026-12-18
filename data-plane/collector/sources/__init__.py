"""版本化合成来源注册及准入校验，不执行网络探测。"""
import json
from pathlib import Path
from typing import Literal

from pydantic import Field

from collector.models import Id, Model


class RateLimit(Model):
    request_interval_seconds: float | None = Field(default=None, ge=0, allow_inf_nan=False)
    concurrency: int = Field(default=2, ge=1, le=2)


class Source(Model):
    source_id: Id
    source_name: str = Field(min_length=1)
    source_type: Literal["paper", "patent", "project", "award"]
    access_method: Literal["synthetic"]
    domain: str = Field(pattern=r"^[a-z0-9.-]+\.invalid$")
    config_version: str = Field(min_length=1)
    permission_status: Literal["approved", "pending", "rejected"]
    mock_data_ref: str = Field(pattern=r"synthetic")
    status: Literal["active", "inactive", "degraded"]
    robots_allowed: bool | None = None
    license: str | None = None
    attribution: str | None = Field(default=None, min_length=1)
    rate_limit: RateLimit | None = None
    crawl_delay: float | None = Field(default=None, ge=0, allow_inf_nan=False)
    paid: bool = False
    requires_login: bool = False
    requires_captcha: bool = False
    synthetic: Literal[True] = True


class ValidationResult(Model):
    eligible: bool
    code: int
    reasons: list[str]
    interval: float = 10
    interval_source: str = "来源：默认值"
    concurrency: int = 2


class SourceRegistry(Model):
    sources: list[Source]

    def get(self, source_id: str) -> Source:
        return next(s for s in self.sources if s.source_id == source_id)


def load_registry(path: Path) -> SourceRegistry:
    """缺文件或非法注册表直接失败，不使用默认许可。"""
    registry = SourceRegistry.model_validate(json.loads(path.read_text(encoding="utf-8")))
    if len({s.source_id for s in registry.sources}) != len(registry.sources):
        raise ValueError("注册表 source_id 重复")
    return registry


def validate_source(source: Source, *, formal: bool = False) -> ValidationResult:
    """按 COLL-001 R2/R3/R4/R7 拒绝缺项及红线，计算最严间隔。"""
    reasons = []
    if source.robots_allowed is not True:
        reasons.append("robots_allowed 必须明确允许")
    if not source.license or not source.license.strip():
        reasons.append("缺少 license")
    if source.rate_limit is None:
        reasons.append("缺少 rate_limit")
    if source.paid or source.requires_login or source.requires_captcha:
        reasons.append("收费/登录/验证码红线")
    if source.permission_status != "approved" or source.status != "active":
        reasons.append("来源未准入或未启用")
    if formal:
        reasons.append("合成来源禁止进入正式链路")
    interval = source.rate_limit.request_interval_seconds if source.rate_limit else None
    return ValidationResult(
        eligible=not reasons, code=40001 if reasons else 0, reasons=reasons,
        interval=max(2, 10 if interval is None else interval, source.crawl_delay or 0),
        interval_source="来源：默认值" if interval is None else "来源：注册配置",
        concurrency=source.rate_limit.concurrency if source.rate_limit else 2,
    )
