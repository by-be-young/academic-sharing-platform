"""离线消费夹具：同一回执文件重复回放不重复计数，不写业务事实。"""
import json
from pathlib import Path

from collector.models import Event, ShardReceipt
from collector.scheduler.engine import Conflict
from commons.storage import Database


class Replay:
    def __init__(self, path: Path):
        self.database = Database(path)
        with self.database.transaction() as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS replay_seen (id TEXT PRIMARY KEY, body TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS replay_tasks (id TEXT PRIMARY KEY, body TEXT NOT NULL);
            """)

    def apply(self, event: Event) -> bool:
        """先校验 attempt，再依据任务版本拒绝旧消息；分片按业务键去重。"""
        payload = event.payload
        task_id, attempt = str(payload["taskId"]), int(payload["attempt"])
        with self.database.transaction() as db:
            seen = db.execute("SELECT body FROM replay_seen WHERE id=?", (event.eventId,)).fetchone()
            if seen:
                if Event.model_validate_json(seen[0]) != event:
                    raise Conflict("同 eventId 异内容")
                return False
            row = db.execute("SELECT body FROM replay_tasks WHERE id=?", (task_id,)).fetchone()
            state = json.loads(row[0]) if row else {"attempt": attempt, "version": 0, "status": "PENDING",
                     "fetched": 0, "failed": 0, "shards": {}, "downstreamAvailable": False}
            if attempt < state["attempt"]:
                return False
            if attempt > state["attempt"]:
                if (event.eventType != "collection.task.started" or state["status"] != "FAILED"
                        or attempt != state["attempt"] + 1):
                    raise Conflict("仅失败任务可按顺序开始新 attempt")
                state.update(attempt=attempt, version=0, status="PENDING")
                for field in ["reasonCode", "resultStatus", "snapshotPaths", "taskReceipt"]:
                    state.pop(field, None)
            version = int(payload.get("taskVersion", state["version"]))
            if version < state["version"]:
                return False
            if "taskVersion" in payload and version == state["version"]:
                if state.get("taskReceipt") != {"eventType": event.eventType, "payload": payload}:
                    raise Conflict("同任务版本异内容")
                return False
            if state["status"] in {"SUCCESS", "FAILED", "STOPPED"}:
                return False
            if event.eventType == "collection.shard.reported":
                receipt = ShardReceipt.model_validate(payload)
                previous = state["shards"].get(receipt.shardId)
                value = {"status": receipt.status, "fetched": receipt.fetched, "failed": receipt.failed,
                         "checkpoint": receipt.checkpoint}
                if previous and previous["status"] == "SUCCESS":
                    if previous != value:
                        raise Conflict("成功分片异内容")
                    return False
                state["shards"][receipt.shardId] = value
                state["fetched"] = sum(s["fetched"] for s in state["shards"].values())
                state["failed"] = sum(s["failed"] for s in state["shards"].values())
            elif event.eventType == "collection.task.started":
                state["status"] = "RUNNING"
            elif event.eventType == "collection.task.finished":
                state.update(status="SUCCESS", fetched=payload["fetched"], failed=payload["failed"],
                             resultStatus=payload["resultStatus"], snapshotPaths=payload["snapshotPaths"])
            elif event.eventType == "collection.task.failed":
                state.update(status="RETRYING" if payload["retryable"] else "FAILED", reasonCode=payload["reasonCode"])
            elif event.eventType == "collection.task.stop.ack":
                state.update(status="STOPPED", stoppedAt=payload["stoppedAt"])
            elif event.eventType == "collection.task.progress":
                state.update(fetched=payload["fetched"], failed=payload["failed"])
            else:
                raise ValueError("不支持的采集回执类型")
            state["version"] = version
            if "taskVersion" in payload:
                state["taskReceipt"] = {"eventType": event.eventType, "payload": payload}
            db.execute("INSERT INTO replay_seen VALUES (?, ?)", (event.eventId, event.model_dump_json()))
            db.execute("INSERT INTO replay_tasks VALUES (?, ?) ON CONFLICT(id) DO UPDATE SET body=excluded.body",
                       (task_id, json.dumps(state)))
            return True

    def run(self, path: Path) -> dict[str, object]:
        for line in path.read_text(encoding="utf-8").splitlines():
            if line.strip():
                self.apply(Event.model_validate_json(line))
        with self.database.transaction() as db:
            return {row[0]: json.loads(row[1]) for row in db.execute("SELECT id, body FROM replay_tasks ORDER BY id")}
