"""格物志数据面采集包：状态机、限速与合成回放。"""

from .ratelimit import DomainRateLimiter, RateLimitError
from .replay import SyntheticShard, load_seed, replay
from .state_machine import (
    CollectionTask,
    Counters,
    ResultStatus,
    ShardReceipt,
    State,
    TransitionError,
)

__all__ = [
    "CollectionTask",
    "Counters",
    "DomainRateLimiter",
    "RateLimitError",
    "ResultStatus",
    "ShardReceipt",
    "State",
    "SyntheticShard",
    "TransitionError",
    "load_seed",
    "replay",
]
