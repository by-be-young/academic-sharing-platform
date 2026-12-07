"""格物志数据面公共模块：配置加载、强类型数据契约与事件信封模型。"""

from .config import (
    DEFAULT_COLUMN_LIMITS,
    DEFAULT_FINGERPRINT_FIELDS,
    DEFAULT_SEARCH_STATS_IMPACT_FIELDS,
    ConfigError,
    DisambigWeights,
    EtlConfig,
    load_etl_config,
)
from .models import (
    ChangeKind,
    CleanedAuthor,
    CleanedRecord,
    CleanResult,
    DatePrecision,
    EventEnvelope,
    OutputIngestedPayload,
    OutputType,
    RawAuthor,
    RawRecord,
    SourceCompleteness,
    SourceSpec,
    validate_contract_id,
)

__all__ = [
    "ChangeKind",
    "CleanResult",
    "CleanedAuthor",
    "CleanedRecord",
    "ConfigError",
    "DEFAULT_COLUMN_LIMITS",
    "DEFAULT_FINGERPRINT_FIELDS",
    "DEFAULT_SEARCH_STATS_IMPACT_FIELDS",
    "DatePrecision",
    "DisambigWeights",
    "EtlConfig",
    "EventEnvelope",
    "OutputIngestedPayload",
    "OutputType",
    "RawAuthor",
    "RawRecord",
    "SourceCompleteness",
    "SourceSpec",
    "load_etl_config",
    "validate_contract_id",
]
