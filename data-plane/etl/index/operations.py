"""消费与重建共用 ETL 事务锁，切换前核对同一版本的完整事实。"""
import logging
from pathlib import Path

from etl.events import GovernanceEvent, OutputEvent
from etl.index.elasticsearch import Elasticsearch, require_index
from etl.index.facts import batches, load, tombstone
from etl.index.references import publish_snapshot
from etl.merge.database import Database, Session

LOG = logging.getLogger(__name__)


class InvalidEvent(ValueError):
    pass


class FactUnavailable(RuntimeError):
    pass


class OutputIndex:
    def __init__(self, database: Database, es: Elasticsearch, references: Path | None = None):
        self.database, self.es = database, es
        self.references = references

    def consume(self, event: OutputEvent) -> None:
        payload = event.payload
        # 此域存储标识来自 MySQL BIGINT UNSIGNED，拒绝无法定位成果事实的 ID。
        if not payload.outputId.isascii() or not payload.outputId.isdecimal():
            raise InvalidEvent("ETL 成果标识不是十进制整数")
        output_id = int(payload.outputId)
        if str(output_id) != payload.outputId or not 0 < output_id < 2**64:
            raise InvalidEvent("ETL 成果标识超出事实键范围")
        with self.database.transaction() as db:
            index = self.es.active()
            if index is None:
                raise FactUnavailable("成果索引尚未发布")
            projection = load(db, output_id)
            if projection is None:
                if payload.change != "removed":
                    raise FactUnavailable("成果事实尚不可读")
                projection = tombstone(payload.outputId, payload.outputVersion, payload.type, event.occurredAt.isoformat())
            if projection.version > payload.outputVersion:
                return  # 较新事务的 Outbox 负责自己的版本。
            if projection.version < payload.outputVersion:
                raise FactUnavailable("成果事实尚未达到事件版本")
            if projection.document["output_type"] != payload.type:
                raise InvalidEvent("同版本成果的类型与事件不一致")
            if payload.change == "removed" and not (
                    projection.document.get("is_deleted") or projection.document.get("merged_into")):
                raise InvalidEvent("移除事件对应的同版本事实仍为公开")
            self._publish_references(db)
            self.es.write(index, projection)

    def consume_governance(self, event: GovernanceEvent) -> None:
        """治理生效后按受影响成果重读事实，重新投影并同步公开参考快照。"""
        with self.database.transaction() as db:
            index = self.es.active()
            if index is None:
                raise FactUnavailable("成果索引尚未发布")
            for raw_id in event.payload.affectedOutputIds:
                if not raw_id.isascii() or not raw_id.isdecimal():
                    raise InvalidEvent("治理事件成果标识不是十进制整数")
                output_id = int(raw_id)
                if str(output_id) != raw_id or not 0 < output_id < 2**64:
                    raise InvalidEvent("治理事件成果标识超出事实键范围")
                projection = load(db, output_id)
                if projection is None:
                    raise FactUnavailable("治理影响成果事实不可读")
                self.es.write(index, projection)
            self._publish_references(db)

    def rebuild(self, target: str, template: Path, batch_size: int) -> None:
        with self.database.transaction() as db:
            previous = self.es.active()
            self.es.create(target, template)
            self._fill(db, target, batch_size)
            self._publish_references(db)
            self._switch(previous, target)

    def rollback(self, previous: str, target: str, batch_size: int) -> None:
        """回填切换后的事实变更，再把已校验的旧版本恢复为活动索引。"""
        if require_index(previous) <= require_index(target):
            raise ValueError("回退目标必须是旧物理索引")
        with self.database.transaction() as db:
            if self.es.active() != previous:
                raise RuntimeError("活动索引已变化，拒绝回退")
            # 检查物理索引存在，避免 ES 自动建出同名索引作为回退目标。
            self.es.request("GET", f"/{target}/_mapping")
            self._fill(db, target, batch_size)
            self._publish_references(db)
            self._switch(previous, target)

    def _publish_references(self, db: Session) -> None:
        if self.references is None:
            return
        try:
            publish_snapshot(db, self.references)
        except OSError as failure:
            raise FactUnavailable("成果公开参考快照暂不可发布") from failure

    def _fill(self, db: Session, target: str, batch_size: int) -> None:
        count = 0
        for items in batches(db, batch_size):
            for item in items:
                self.es.write(target, item)
            self.es.verify(target, items)
            count += len(items)
        self.es.verify_count(target, count)

    def _switch(self, previous: str | None, target: str) -> None:
        try:
            self.es.route(previous, target)
            if self.es.active() != target:
                raise RuntimeError("别名切换后未指向目标")
        except (RuntimeError, OSError):
            LOG.exception("成果读别名切换失败 previous=%s target=%s", previous, target)
            # HTTP 超时可能发生在集群已提交别名操作之后。读取真实路由再决定是否恢复。
            active = self.es.active()
            if active == target:
                try:
                    self.es.route(target, previous)
                except RuntimeError:
                    LOG.exception("回退未获确认，重新检查读别名")
                active = self.es.active()
            if active != previous:
                raise RuntimeError("无法确认别名已恢复，保留物理索引以便核查")
            raise
        LOG.info("成果读别名切换成功 previous=%s target=%s", previous, target)
