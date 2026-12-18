"""冻结 OutputIngested 契约；事件版本与对象版本分开校验。"""
from datetime import datetime, timezone
from typing import Annotated, Literal

from pydantic import Field, field_validator

from etl.models import Model

Id = Annotated[str, Field(pattern=r"^[A-Za-z0-9_-]{1,64}$")]


class OutputPayload(Model):
    outputId: Id
    outputVersion: int = Field(ge=1)
    scholarIds: list[Id]
    type: Literal["paper", "patent", "project", "award"]
    sourceIds: list[Id]
    change: Literal["created", "updated", "removed"]


class OutputEvent(Model):
    eventId: Id
    eventType: Literal["output.ingested"]
    occurredAt: datetime
    producer: Literal["etl-merge"]
    traceId: Id
    version: Literal[1]
    payload: OutputPayload

    @field_validator("occurredAt")
    @classmethod
    def utc(cls, value: datetime) -> datetime:
        if value.tzinfo is None:
            raise ValueError("事件时间必须带时区")
        return value.astimezone(timezone.utc)


class GovernancePayload(Model):
    governanceId: Id
    governanceVersion: int = Field(ge=1)
    auditId: Id
    affectedOutputIds: list[Id]
    affectedScholarIds: list[Id]


class GovernanceEvent(Model):
    """治理执行确认，消费方据 ID 重读最新投影。"""
    eventId: Id
    eventType: Literal["governance.applied"]
    occurredAt: datetime
    producer: Literal["admin"]
    traceId: Id
    version: Literal[1]
    payload: GovernancePayload
