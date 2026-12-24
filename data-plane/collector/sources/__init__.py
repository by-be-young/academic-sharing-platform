"""版本化来源注册及准入校验，不执行网络探测。

既有合成来源保持 ``synthetic=true`` + ``.invalid`` 域名的强隔离；真实公开来源
显式声明 ``synthetic=false`` 与 ``access_method=http_json``，仍需通过同一套
robots/许可/速率/红线与人工准入校验。
"""
import json
import re
from pathlib import Path
from typing import Literal

from pydantic import Field, model_validator

from collector.models import Id, Model

SYNTHETIC_DOMAIN = re.compile(r"^[a-z0-9.-]+\.invalid$")
PUBLIC_DOMAIN = re.compile(r"^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$")
RELATIVE_MOCK_REF = re.compile(r"^(?!/)(?!.*://)(?!.*(?:^|/)\.\.(?:/|$)).+$")


class RateLimit(Model):
    request_interval_seconds: float | None = Field(default=None, ge=0, allow_inf_nan=False)
    concurrency: int = Field(default=2, ge=1, le=2)


class Source(Model):
    source_id: Id
    source_name: str = Field(min_length=1)
    attribution: str | None = Field(default=None, max_length=255)
    source_type: Literal["paper", "patent", "project", "award"]
    access_method: Literal["synthetic", "http_json"]
    domain: str = Field(min_length=1, max_length=253)
    config_version: str = Field(min_length=1)
    permission_status: Literal["approved", "pending", "rejected"]
    mock_data_ref: str = Field(min_length=1, max_length=255)
    status: Literal["active", "inactive", "degraded"]
    robots_allowed: bool | None = None
    license: str | None = None
    attribution: str | None = Field(default=None, min_length=1)
    rate_limit: RateLimit | None = None
    crawl_delay: float | None = Field(default=None, ge=0, allow_inf_nan=False)
    paid: bool = False
    requires_login: bool = False
    requires_captcha: bool = False
    synthetic: bool = True

    @model_validator(mode="after")
    def validate_source_binding(self) -> "Source":
        """按来源性质校验访问方式、域名与离线替身引用，防止合成与真实混淆。"""
        if self.synthetic:
            if self.access_method != "synthetic":
                raise ValueError("合成来源 access_method 必须为 synthetic")
            if not SYNTHETIC_DOMAIN.fullmatch(self.domain):
                raise ValueError("合成来源域名必须为 .invalid")
            if "synthetic" not in self.mock_data_ref.lower():
                raise ValueError("合成来源 mock_data_ref 必须明确标识 synthetic")
        else:
            if self.access_method != "http_json":
                raise ValueError("真实来源 access_method 必须为 http_json")
            if self.domain.endswith(".invalid") or not PUBLIC_DOMAIN.fullmatch(self.domain):
                raise ValueError("真实来源域名必须为合法公网域名")
            if not RELATIVE_MOCK_REF.fullmatch(self.mock_data_ref):
                raise ValueError("真实来源 mock_data_ref 必须为仓库相对路径")
        return self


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
    if formal and source.synthetic:
        reasons.append("合成来源禁止进入正式链路")
    interval = source.rate_limit.request_interval_seconds if source.rate_limit else None
    return ValidationResult(
        eligible=not reasons, code=40001 if reasons else 0, reasons=reasons,
        interval=max(2, 10 if interval is None else interval, source.crawl_delay or 0),
        interval_source="来源：默认值" if interval is None else "来源：注册配置",
        concurrency=source.rate_limit.concurrency if source.rate_limit else 2,
    )
