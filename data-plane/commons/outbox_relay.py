"""Outbox → RabbitMQ 中继（C1-10 最小闭环）：轮询 evt_outbox 未发布事件并按契约投递。

所有生产方（etl-merge / admin）只把事件信封写入 evt_outbox（与业务同事务），
本中继统一发布到 scholaris.events（routing key = eventType）并回写 published_at。
发布失败按 OutboxPublisher 的重试策略处理，耗尽记 dead_lettered 待人工排查。

运行：PYTHONPATH=data-plane python -m commons.outbox_relay
"""

from __future__ import annotations

import os
import time

from commons import mq
from commons.mysql_compat import connect_mysql
from etl.merge.outbox import OutboxPublisher


def main() -> None:
    interval = float(os.environ.get("ASP_OUTBOX_POLL_SECONDS", "1.0"))
    conn = connect_mysql()
    publisher = OutboxPublisher(conn)
    mq_conn = mq.connect()
    channel = mq_conn.channel()
    mq.declare_topology(channel)
    print("[outbox-relay] polling evt_outbox", flush=True)
    while True:
        try:
            # 维持心跳：阻塞连接必须周期性处理 IO，否则空闲超时被 broker 断开。
            mq_conn.process_data_events(time_limit=0)
            result = publisher.publish_pending(lambda envelope: mq.publish_envelope(channel, envelope))
            # 结束本轮读事务：REPEATABLE READ 下不提交会永远看不到新插入的 outbox 行。
            conn.commit()
            for envelope in result.published:
                print(f"[outbox-relay] published {envelope['eventType']} event={envelope['eventId']}", flush=True)
            if result.dead_lettered:
                for dead in result.dead_lettered:
                    print(f"[outbox-relay] DEAD {dead['eventId']}: {dead['error']}", flush=True)
                # 投递失败（如通道断开）→ 重建连接；事件仍在 outbox，下轮重投。
                raise RuntimeError("outbox publish failed, reconnecting")
        except Exception as exc:
            print(f"[outbox-relay] poll error: {exc}", flush=True)
            try:
                mq_conn = mq.connect()
                channel = mq_conn.channel()
                mq.declare_topology(channel)
            except Exception:
                pass
        time.sleep(interval)


if __name__ == "__main__":
    main()