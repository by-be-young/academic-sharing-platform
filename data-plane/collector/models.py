"""执行投影和回执模型；事件字段严格对应冻结 AsyncAPI。"""
from datetime import datetime, timezone
from enum import StrEnum
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, ValidationInfo, field_validator

Id = Annotated[str, Field(pattern=r"^[A-Za-z0-9_-]+$", min_length=1, max_length=64)]
Version = Annotated[int, Field(ge=1)]
Count = Annotated[int, Field(ge=0)]


class Model(BaseModel):
    model_config = ConfigDict(extra="forbid", validate_assignment=True)


class State(StrEnum):
    PENDING = "PENDING"
    RUNNING = "RUNNING"
    SUCCESS = "SUCCESS"
    FAILED = "FAILED"
    RETRYING = "RETRYING"
    STOPPED = "STOPPED"


class ShardReceipt(Model):
    taskId: Id
    attempt: Version
    shardId: Id
    reportedAt: datetime
    status: Literal["SUCCESS", "FAILED", "STOPPED"]
    fetched: Count
    failed: Count
    checkpoint: str | None

    @field_validator("reportedAt")
    @classmethod
    def utc_time(cls, value: datetime) -> datetime:
        if value.tzinfo is None:
            raise ValueError("时间必须带时区")
        return value.astimezone(timezone.utc)


class TaskPayload(Model):
    taskId: Id
    attempt: Version
    taskVersion: Version


class Started(TaskPayload):
    startedAt: datetime
    _utc_time = field_validator("startedAt")(ShardReceipt.utc_time.__func__)


class Progress(TaskPayload):
    fetched: Count
    failed: Count
    progressUpdatedAt: datetime
    _utc_time = field_validator("progressUpdatedAt")(ShardReceipt.utc_time.__func__)


class Finished(TaskPayload):
    resultStatus: Literal["complete", "partial_success"] | None
    fetched: Count
    failed: Count
    snapshotPaths: list[Annotated[str, Field(min_length=1)]]


class Failed(TaskPayload):
    reasonCode: str = Field(min_length=1)
    retryable: bool


class StopAck(TaskPayload):
    operationId: Id
    stoppedAt: datetime
    _utc_time = field_validator("stoppedAt")(ShardReceipt.utc_time.__func__)


PAYLOADS: dict[str, type[Model]] = {
    "collection.shard.reported": ShardReceipt,
    "collection.task.started": Started,
    "collection.task.progress": Progress,
    "collection.task.finished": Finished,
    "collection.task.failed": Failed,
    "collection.task.stop.ack": StopAck,
}


class Event(Model):
    eventId: Id
    eventType: str
    occurredAt: datetime
    producer: Literal["collector"] = "collector"
    traceId: Id
    version: Literal[1] = 1
    payload: dict[str, object]

    _utc_time = field_validator("occurredAt")(ShardReceipt.utc_time.__func__)

    @field_validator("payload")
    @classmethod
    def validate_payload(cls, value: dict[str, object], info: ValidationInfo) -> dict[str, object]:
        event_type = info.data.get("eventType")
        if event_type not in PAYLOADS:
            raise ValueError("不支持的采集回执事件")
        return PAYLOADS[event_type].model_validate(value).model_dump(mode="json")


class Shard(Model):
    shard_id: Id
    seq: Count  # 本地执行顺序，不添加到禁止额外字段的事件载荷。
    checkpoint: str | None = None
    status: Literal["PENDING", "SUCCESS", "FAILED", "STOPPED"] = "PENDING"
    fetched: Count = 0
    failed: Count = 0
    snapshot_path: str | None = None
    inflight: bool = False
    failures: Count = 0


class Execution(Model):
    task_id: Id
    source_id: Id
    source_config_version: str
    trace_id: Id
    shards: list[Shard]
    attempt: Version = 1
    version: Version = 1
    state: State = State.PENDING
    seq: Count = 0
    retries: Count = 0
    retry_at: float = 0
    started_at: datetime | None = None
    stop_operation: Id | None = None
    actions: dict[str, dict[str, object]] = Field(default_factory=dict)
    audit: list[dict[str, object]] = Field(default_factory=list)
    last_progress_at: float = 0
    last_progress: float = 0

    @property
    def fetched(self) -> int:
        return sum(s.fetched for s in self.shards)

    @property
    def failed(self) -> int:
        return sum(s.failed for s in self.shards)

    @property
    def result_status(self) -> str | None:
        if self.fetched and self.failed:
            return "partial_success"
        return "complete" if self.state == State.SUCCESS else None
