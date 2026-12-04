"""生产适配器调用语义验证，真实 MySQL/MQ 连通性单列验收。"""
import sys
from types import SimpleNamespace

import pytest

from etl.merge.database import Database, Session
from etl.merge.outbox import RabbitTransport


class Connection:
    def __init__(self,lock=1):
        self.commands=[]
        self.row={"acquired":lock}
        self.committed=self.rolled_back=self.closed=False

    def cursor(self):
        return self

    def execute(self,sql,params=()):
        self.commands.append((sql,params))

    def fetchone(self):
        return self.row

    def begin(self):
        self.commands.append(("BEGIN",()))

    def commit(self):
        self.committed=True

    def rollback(self):
        self.rolled_back=True

    def close(self):
        self.closed=True


def test_mysql_connection_and_utc(monkeypatch):
    captured={}
    connection=Connection()
    def connect(**kwargs):
        captured.update(kwargs)
        return connection
    monkeypatch.setitem(sys.modules,"pymysql",SimpleNamespace(connect=connect,cursors=SimpleNamespace(DictCursor=object)))
    for key,value in {"HOST":"synthetic.invalid","PORT":"3307","USER":"synthetic","PASSWORD":"synthetic-test-only","DATABASE":"synthetic"}.items():
        monkeypatch.setenv("ASP_ETL_MYSQL_"+key,value)
    database=Database.from_env()
    with database.transaction() as db:
        db.execute("SELECT ?",(1,))
    assert captured["autocommit"] is False and captured["init_command"]=="SET time_zone = '+00:00'"
    assert ("SELECT %s",(1,)) in connection.commands and connection.committed and connection.closed
    assert any("RELEASE_LOCK" in sql for sql,_ in connection.commands)
    with pytest.raises(ValueError,match="MySQL"):
        database.initialize_fixture()


def test_mysql_lock_timeout_rolls_back(monkeypatch):
    connection=Connection(lock=0)
    database=Database.from_env()
    monkeypatch.setattr(database,"connect",lambda:connection)
    with pytest.raises(TimeoutError):
        with database.transaction():
            pytest.fail("锁失败不得进入事务体")
    assert connection.rolled_back and connection.closed and not connection.committed
    with pytest.raises(ValueError,match="路径"):
        Database()


def test_rabbit_publish_confirm_semantics(monkeypatch,etl_database,etl_records):
    import json
    from etl.events import OutputEvent
    from etl.merge import Merger
    from etl.models import Receipt
    captured={}
    class Channel:
        def confirm_delivery(self):
            captured["confirmed"]=True
        def basic_publish(self,**kwargs):
            assert captured["confirmed"]
            captured.update(kwargs)
    class RabbitConnection:
        def __init__(self,params):
            self.params=params
        def channel(self):
            return Channel()
        def close(self):
            captured["closed"]=True
    monkeypatch.setitem(sys.modules,"pika",SimpleNamespace(BlockingConnection=RabbitConnection,ConnectionParameters=lambda **k:k,
                                                         PlainCredentials=lambda *a:a,BasicProperties=lambda **k:k))
    for key,value in {"HOST":"synthetic.invalid","PORT":"5672","USER":"synthetic","PASSWORD":"synthetic-test-only","VHOST":"/","EXCHANGE":"synthetic"}.items():
        monkeypatch.setenv("ASP_ETL_MQ_"+key,value)
    Merger(etl_database,formal=False).apply(etl_records[:1],Receipt(event_id="in",task_id="t",shard_id="s",trace_id="trace"))
    with etl_database.transaction() as db:
        event=OutputEvent.model_validate_json(db.one("SELECT payload FROM evt_outbox")["payload"])
    transport=RabbitTransport()
    assert transport.publish(event) is True
    assert captured["mandatory"] and captured["properties"]["delivery_mode"]==2
    assert captured["properties"]["message_id"]==event.eventId
    assert json.loads(captured["body"])["eventId"]==event.eventId
    transport.close()
    assert captured["closed"]
