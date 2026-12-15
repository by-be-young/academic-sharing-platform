"""集中加载已批准参数；缺文件/参数错误直接失败。"""
from pathlib import Path

from pydantic import Field, model_validator

from etl.models import Model


class Policy(Model):
    version: str
    fingerprint_version: str
    fingerprint_fields: list[str]
    fuzzy_review: float = Field(ge=0, le=1)
    fuzzy_match: float = Field(ge=0, le=1)
    year_gap: int = Field(ge=0)
    scholar_review: float = Field(ge=0, le=1)
    scholar_match: float = Field(ge=0, le=1)
    weights: dict[str, float]

    @model_validator(mode="after")
    def validate_policy(self) -> "Policy":
        if not (self.fuzzy_review < self.fuzzy_match and self.scholar_review < self.scholar_match):
            raise ValueError("人工区间必须低于自动匹配区间")
        if set(self.weights) != {"name", "institution", "collaborator", "field"} or any(v <= 0 for v in self.weights.values()):
            raise ValueError("消歧四项正权重必须完整")
        if abs(sum(self.weights.values()) - 1) > 1e-9:
            raise ValueError("权重和必须为 1")
        if self.fingerprint_version != "v1" or not self.fingerprint_fields:
            raise ValueError("指纹基线变化须登记并全量重算，本入口支持 v1")
        return self


def load_policy(path: Path | None = None) -> Policy:
    return Policy.model_validate_json((path or Path(__file__).with_name("policy.json")).read_text(encoding="utf-8"))
