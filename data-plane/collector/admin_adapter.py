"""消费 admin 的冻结任务/停止命令，仅写 collector 私有日志，不访问 admin 私表。"""
from pathlib import Path
import argparse
import json

from collector.models import Execution, Shard, State
from collector.scheduler.engine import Conflict, Engine
from collector.sources import SourceRegistry, load_registry, validate_source
from commons.config import Settings


class AdminCommandAdapter:
    """把 admin 权威 attempt/version 与 collector 执行版本对齐，持久拒绝同键异内容。"""

    def __init__(self, engine: Engine, registry: SourceRegistry):
        self.engine, self.registry = engine, registry

    def accept(self, event: dict[str, object]) -> bool:
        if (event.get("producer") != "admin-service" or event.get("version") != 1
                or event.get("eventType") not in {"collection.task.requested", "collection.task.stop"}):
            raise ValueError("admin 命令信封无效")
        payload = event.get("payload")
        if not isinstance(payload, dict):
            raise ValueError("命令载荷无效")
        task_id, event_id = str(payload["taskId"]), str(event["eventId"])
        attempt, version = int(payload["attempt"]), int(payload["taskVersion"])
        if attempt < 1 or version < 1:
            raise ValueError("命令版本无效")
        requested = event["eventType"] == "collection.task.requested"
        # 单事务完成去重和执行投影；本地小样本复用私有日志，不增加生产 DDL。
        # eventId 按消费方全局去重，不能换 taskId 复用同一命令标识。
        with self.engine.database.transaction() as db:
            key = f"admin/{event_id}"
            for row in db.execute("SELECT body FROM executions"):
                existing = Execution.model_validate_json(row[0])
                if key in existing.actions:
                    if existing.actions[key] != event:
                        raise Conflict("同 admin eventId 异载荷")
                    return False
            row = db.execute("SELECT body FROM executions WHERE task_id=?", (task_id,)).fetchone()
            if row:
                task = Execution.model_validate_json(row[0])
            elif not requested or attempt != 1:
                raise Conflict("任务不存在或初始 attempt 无效")
            else:
                source = self.registry.get(str(payload["sourceId"]))
                if not validate_source(source).eligible:
                    raise ValueError("来源未准入")
                # 分片由当前合成来源决定，管理请求不能覆盖 URL 或分片配置。
                task = Execution(task_id=task_id, source_id=source.source_id, source_config_version=source.config_version,
                                 trace_id=str(event["traceId"]), shards=[Shard(shard_id=f"page-{i}", seq=i-1) for i in (1, 2)])
            if attempt < task.attempt:
                return False
            if requested:
                source = self.registry.get(str(payload["sourceId"]))
                if (payload["sourceConfigVersion"] != source.config_version
                        or (task.source_id, task.source_config_version) != (source.source_id, source.config_version)):
                    raise Conflict("来源配置版本不一致")
                if attempt > task.attempt:
                    if attempt != task.attempt + 1 or task.state != State.FAILED:
                        raise Conflict("只有 FAILED 可接收下一次 attempt")
                    if any(s.inflight for s in task.shards):
                        raise Conflict("重开前必须排空在途分片")
                    self.engine._move(task, State.PENDING)
                    task.attempt, task.retries, task.retry_at = attempt, 0, 0
                    task.started_at, task.stop_operation = None, None
                    task.trace_id = str(event["traceId"])
                    for shard in task.shards:
                        if shard.status != "SUCCESS":
                            shard.status = "PENDING"
                elif task.state != State.PENDING or any(k.startswith("admin/") for k in task.actions):
                    raise Conflict("任务已被受理，不能换事件重复创建")
            else:
                if attempt != task.attempt or task.state not in {State.PENDING, State.RUNNING, State.RETRYING}:
                    raise Conflict("非法停止命令")
                if task.stop_operation and task.stop_operation != payload["operationId"]:
                    raise Conflict("停止操作已存在")
                task.stop_operation = str(payload["operationId"])
            if version < task.version:
                raise Conflict("admin 命令版本落后")
            task.version = version
            task.actions[key] = event
            db.execute("INSERT INTO executions VALUES (?, ?) ON CONFLICT(task_id) DO UPDATE SET body=excluded.body",
                       (task_id, task.model_dump_json()))
            return True


def main() -> None:
    parser = argparse.ArgumentParser(description="离线合成 admin 命令适配，不连接生产来源")
    parser.add_argument("--commands", type=Path, required=True)
    parser.add_argument("--db", type=Path, required=True)
    parser.add_argument("--registry", type=Path, required=True)
    args = parser.parse_args()
    adapter = AdminCommandAdapter(Engine(Settings(db_path=args.db)), load_registry(args.registry))
    count = sum(adapter.accept(json.loads(line)) for line in args.commands.read_text(encoding="utf-8").splitlines() if line.strip())
    print(f"accepted={count}")


if __name__ == "__main__":
    main()
