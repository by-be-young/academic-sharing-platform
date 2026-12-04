"""ETL 配置与定值参数管理（SPEC-ETL-001/002/003）。

所有去重阈值、消歧权重、分歧告警阈值、指纹字段清单与列宽上限均集中在此处管理，
禁止在业务算法中硬编码魔法数值；非法配置采用 fail-fast 拒绝启动。
"""

from __future__ import annotations

import json
import os
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Mapping


class ConfigError(ValueError):
    """配置缺失或取值非法，按 SPEC 要求 fail-fast 失败。"""


# 依据 docs/05-构件设计/database/schema.sql 的 36 表基线列宽定值（SPEC-ETL-001 §2.5）
DEFAULT_COLUMN_LIMITS: dict[str, int] = {
    "title": 512,
    "title_norm": 512,
    "doi": 255,
    "patent_no": 128,
    "project_no": 128,
    "venue": 255,
    "legal_status": 64,
    "category": 128,
    "award_name": 255,
    "award_level": 128,
    "author_name": 255,
    "author_role": 64,
    "institution_name": 255,
    "raw_affiliation": 255,
    "source_url": 2048,
    "external_id": 255,
    "snapshot_key": 512,
    "attribution": 255,
    "volume": 32,
    "issue": 32,
    "pages": 64,
}

# 依据 SPEC-ETL-003 §2.2 R2 / §2.5 P5 固定有序指纹字段（v1）
DEFAULT_FINGERPRINT_FIELDS: tuple[str, ...] = (
    "output_type",
    "title_norm",
    "doi",
    "patent_no",
    "related_year",
    "related_month",
    "related_date",
    "date_precision",
    "venue",
    "authors",
    "field_codes",
    "citation_count",
    "legal_status",
    "source_code",
)

# 依据 SPEC-ETL-003 §2.5 P2 命中检索/统计字段集合
DEFAULT_SEARCH_STATS_IMPACT_FIELDS: frozenset[str] = frozenset(
    {
        "title",
        "title_norm",
        "output_type",
        "related_year",
        "related_month",
        "related_date",
        "date_precision",
        "authors",
        "institution_ids",
        "field_codes",
        "source_codes",
        "citation_count",
        "legal_status",
    }
)


@dataclass(frozen=True)
class DisambigWeights:
    """学者消歧特征权重（SPEC-ETL-002 §2.2 C）。"""

    name: float = 0.35
    institution: float = 0.25
    coauthor: float = 0.25
    field: float = 0.15

    def __post_init__(self) -> None:
        values = (self.name, self.institution, self.coauthor, self.field)
        if any(v <= 0 for v in values):
            raise ConfigError("消歧特征权重必须全部大于 0")
        total = sum(values)
        if abs(total - 1.0) > 1e-6:
            raise ConfigError(f"消歧特征权重之和必须为 1.0，当前为 {total:.6f}")


@dataclass(frozen=True)
class EtlConfig:
    """ETL 集中配置对象，带版本号与合法性校验。"""

    version: str = "1.0.0"
    # 模糊去重参数（SPEC-ETL-002 §2.2 B）
    fuzzy_dedup_threshold: float = 0.92
    fuzzy_review_threshold: float = 0.88
    fuzzy_max_year_diff: int = 1
    # 学者消歧参数（SPEC-ETL-002 §2.2 C / E）
    disambig_auto_merge_threshold: float = 0.85
    disambig_review_threshold: float = 0.60
    disambig_weights: DisambigWeights = field(default_factory=DisambigWeights)
    diverge_alert_threshold: float = 0.20
    # 增量与指纹参数（SPEC-ETL-003 §2.5 P1-P7）
    fingerprint_version: str = "v1"
    fingerprint_fields: tuple[str, ...] = DEFAULT_FINGERPRINT_FIELDS
    search_stats_impact_fields: frozenset[str] = DEFAULT_SEARCH_STATS_IMPACT_FIELDS
    removed_missing_cycles: int = 3
    retry_max: int = 3
    retry_intervals_sec: tuple[int, ...] = (60, 300, 900)
    batch_size: int = 1000
    taxonomy_version: str = "v1"
    # 合规边界：默认禁止模拟数据进入正式写入（SPEC-COLL-001 §2.2 R7）
    allow_simulated: bool = False
    column_limits: dict[str, int] = field(default_factory=lambda: dict(DEFAULT_COLUMN_LIMITS))

    def __post_init__(self) -> None:
        if not self.version.strip():
            raise ConfigError("配置版本号 version 不能为空")
        if not (0.0 < self.fuzzy_review_threshold < self.fuzzy_dedup_threshold <= 1.0):
            raise ConfigError("模糊去重阈值需满足 0 < fuzzy_review_threshold < fuzzy_dedup_threshold <= 1")
        if self.fuzzy_max_year_diff < 0:
            raise ConfigError("fuzzy_max_year_diff 不能为负数")
        if not (0.0 < self.disambig_review_threshold < self.disambig_auto_merge_threshold <= 1.0):
            raise ConfigError("消歧阈值需满足 0 < disambig_review_threshold < disambig_auto_merge_threshold <= 1")
        if not (0.0 < self.diverge_alert_threshold <= 1.0):
            raise ConfigError("分歧告警阈值 diverge_alert_threshold 需在 (0, 1] 内")
        if not self.fingerprint_fields:
            raise ConfigError("fingerprint_fields 不能为空")
        if self.removed_missing_cycles < 1:
            raise ConfigError("removed_missing_cycles 至少为 1")
        if self.batch_size < 1:
            raise ConfigError("batch_size 至少为 1")


def load_etl_config(
    path: str | Path | None = None,
    overrides: Mapping[str, Any] | None = None,
    env: Mapping[str, str] | None = None,
) -> EtlConfig:
    """从 JSON 文件、字典覆盖与 ASP_* 环境变量加载 ETL 配置，失败即抛 ConfigError。"""
    data: dict[str, Any] = {}
    if path is not None:
        cfg_path = Path(path)
        if not cfg_path.exists():
            raise ConfigError(f"配置文件不存在: {cfg_path}")
        try:
            loaded = json.loads(cfg_path.read_text(encoding="utf-8"))
        except Exception as exc:
            raise ConfigError(f"配置文件解析失败: {cfg_path}") from exc
        if not isinstance(loaded, dict):
            raise ConfigError("配置文件根节点必须为 JSON 对象")
        data.update(loaded)

    env_map = env if env is not None else os.environ
    env_float_keys = {
        "ASP_ETL_FUZZY_DEDUP_THRESHOLD": "fuzzy_dedup_threshold",
        "ASP_ETL_FUZZY_REVIEW_THRESHOLD": "fuzzy_review_threshold",
        "ASP_ETL_DISAMBIG_AUTO_THRESHOLD": "disambig_auto_merge_threshold",
        "ASP_ETL_DISAMBIG_REVIEW_THRESHOLD": "disambig_review_threshold",
        "ASP_ETL_DIVERGE_ALERT_THRESHOLD": "diverge_alert_threshold",
    }
    for env_key, attr in env_float_keys.items():
        if env_key in env_map and env_map[env_key] != "":
            try:
                data[attr] = float(env_map[env_key])
            except ValueError as exc:
                raise ConfigError(f"环境变量 {env_key} 不是有效浮点数") from exc

    if "ASP_ETL_ALLOW_SIMULATED" in env_map:
        data["allow_simulated"] = env_map["ASP_ETL_ALLOW_SIMULATED"].strip().lower() in {"1", "true", "yes"}
    if "ASP_ETL_FINGERPRINT_VERSION" in env_map and env_map["ASP_ETL_FINGERPRINT_VERSION"].strip():
        data["fingerprint_version"] = env_map["ASP_ETL_FINGERPRINT_VERSION"].strip()

    if overrides:
        data.update(overrides)

    if "disambig_weights" in data and isinstance(data["disambig_weights"], dict):
        data["disambig_weights"] = DisambigWeights(**data["disambig_weights"])
    if "fingerprint_fields" in data and isinstance(data["fingerprint_fields"], list):
        data["fingerprint_fields"] = tuple(data["fingerprint_fields"])
    if "search_stats_impact_fields" in data and isinstance(data["search_stats_impact_fields"], list):
        data["search_stats_impact_fields"] = frozenset(data["search_stats_impact_fields"])
    if "retry_intervals_sec" in data and isinstance(data["retry_intervals_sec"], list):
        data["retry_intervals_sec"] = tuple(data["retry_intervals_sec"])

    try:
        return EtlConfig(**data)
    except TypeError as exc:
        raise ConfigError(f"存在未知或格式错误的配置字段: {exc}") from exc
