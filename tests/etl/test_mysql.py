"""显式开启的原生 MySQL 隔离验收；仅加载仓库已有 36 表基线。"""
import json
import os
import shutil
import socket
import subprocess
import time
from pathlib import Path

import pytest

from etl.merge import Conflict, Merger
from etl.merge.database import Database
from etl.merge.outbox import Publisher
from etl.models import Receipt


@pytest.fixture(scope="module")
def mysql_server(tmp_path_factory):
    if os.environ.get("ASP_ETL_NATIVE_MYSQL") != "1":
        pytest.skip("真实 MySQL 隔离验收需 ASP_ETL_NATIVE_MYSQL=1 及本机 mysqld")
    executable=shutil.which("mysqld")
    if not executable:
        pytest.fail("已要求真实 MySQL 验证，但未找到 mysqld")
    import pymysql
    root=tmp_path_factory.mktemp("etl-native-mysql")
    data=root/"data"
    data.mkdir()
    flags=subprocess.CREATE_NO_WINDOW if os.name=="nt" else 0
    initialized=subprocess.run([executable,"--no-defaults","--initialize-insecure",f"--datadir={data}","--console"],
                               capture_output=True,text=True,timeout=60,creationflags=flags)
    assert initialized.returncode==0, initialized.stderr
    with socket.socket() as sock:
        sock.bind(("127.0.0.1",0))
        port=sock.getsockname()[1]
    with (root/"server.log").open("w",encoding="utf-8") as log:
        server=subprocess.Popen([executable,"--no-defaults",f"--datadir={data}",f"--port={port}","--bind-address=127.0.0.1",
                                 "--mysqlx=OFF","--skip-log-bin","--innodb-buffer-pool-size=32M","--console"],
                                stdout=log,stderr=subprocess.STDOUT,creationflags=flags)
        try:
            ready=False
            for _ in range(150):
                if server.poll() is not None:
                    pytest.fail((root/"server.log").read_text(encoding="utf-8"))
                try:
                    db=pymysql.connect(host="127.0.0.1",port=port,user="root",password="",charset="utf8mb4",autocommit=True)
                    db.close()
                    ready=True
                    break
                except pymysql.Error:
                    time.sleep(0.2)
            assert ready,"临时 MySQL 未就绪"
            yield port
        finally:
            # Windows mysqld 可派生服务子进程，优先发送数据库 SHUTDOWN，
            # 不能只 terminate 启动器后就宣称实例已退出。
            try:
                shutdown=pymysql.connect(host="127.0.0.1",port=port,user="root",password="",connect_timeout=2)
                try:
                    with shutdown.cursor() as cursor:
                        cursor.execute("SHUTDOWN")
                finally:
                    shutdown.close()
            except pymysql.Error:
                if ready:
                    raise
            try:
                server.wait(timeout=15)
            except subprocess.TimeoutExpired:
                server.kill()
                server.wait(timeout=5)
            for _ in range(100):
                with socket.socket() as probe:
                    probe.settimeout(0.1)
                    if probe.connect_ex(("127.0.0.1",port)) != 0:
                        break
                time.sleep(0.1)
            else:
                pytest.fail("临时 MySQL 仍监听，清理未完成")


@pytest.fixture
def native_database(mysql_server,monkeypatch):
    import pymysql
    database_name="synthetic_etl_"+os.urandom(4).hex()
    connection=pymysql.connect(host="127.0.0.1",port=mysql_server,user="root",password="",charset="utf8mb4",autocommit=True)
    with connection.cursor() as cursor:
        cursor.execute("CREATE DATABASE "+database_name+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci")
        cursor.execute("USE "+database_name)
        baseline=(Path(__file__).parents[2]/"infra/db/migration/V1__baseline.sql").read_text(encoding="utf-8-sig")
        baseline="\n".join(line for line in baseline.splitlines() if not line.lstrip().startswith("--"))
        for statement in baseline.split(";"):
            if statement.strip():
                cursor.execute(statement)
        cursor.execute("INSERT INTO col_source (id,name,config_version) VALUES (9001,'SYNTHETIC','synthetic-v1')")
    for key,value in {"HOST":"127.0.0.1","PORT":str(mysql_server),"USER":"root","PASSWORD":"","DATABASE":database_name}.items():
        monkeypatch.setenv("ASP_ETL_MYSQL_"+key,value)
    yield Database.from_env()
    with connection.cursor() as cursor:
        cursor.execute("DROP DATABASE "+database_name)
    connection.close()


def receipt(n=1):
    return Receipt(event_id=f"native-{n}",task_id="native-task",shard_id=f"native-shard-{n}",trace_id="native-trace")


def test_real_innodb_four_types_replay_and_versions(native_database,etl_records):
    merger=Merger(native_database,formal=False)
    result=merger.apply(etl_records,receipt())
    assert result.created==4
    assert merger.apply(etl_records,receipt()).replayed
    with native_database.transaction() as db:
        assert db.one("SELECT COUNT(*) n FROM out_output")["n"]==4
        assert db.one("SELECT COUNT(*) n FROM evt_outbox")["n"]==4
    changed=etl_records[0].model_copy(update={"source_version":2,"citation_count":7})
    oid=result.output_ids[0]
    with pytest.raises(Conflict,match="乐观锁"):
        merger.apply([changed],receipt(2),expected_versions={oid:3})
    assert merger.apply([changed],receipt(2),expected_versions={oid:1}).updated==1
    with pytest.raises(Conflict,match="旧来源版本"):
        merger.apply([etl_records[0]],receipt(3))


@pytest.mark.parametrize("stage",["after_fact","after_outbox"])
def test_real_innodb_rollback(native_database,etl_records,stage):
    def crash(at):
        if at==stage:
            raise OSError("synthetic transaction interruption")
    with pytest.raises(OSError):
        Merger(native_database,formal=False,checkpoint=crash).apply(etl_records,receipt())
    with native_database.transaction() as db:
        for table in ["out_output","evt_outbox","evt_consumed","out_source_record","sch_scholar"]:
            assert db.one("SELECT COUNT(*) n FROM "+table)["n"]==0


def test_real_mysql_outbox_confirm_window(native_database,etl_records):
    Merger(native_database,formal=False).apply(etl_records,receipt())
    delivered=[]
    class Broker:
        def publish(self,event):
            delivered.append(event.eventId)
            return True
    def crash():
        raise OSError("confirmed before mysql mark")
    with pytest.raises(OSError):
        Publisher(native_database,Broker(),checkpoint=crash).run_once()
    first=delivered[0]
    assert Publisher(native_database,Broker()).run_once()==4
    assert delivered.count(first)==2
    with native_database.transaction() as db:
        assert db.one("SELECT COUNT(*) n FROM evt_outbox WHERE published_at IS NULL")["n"]==0
