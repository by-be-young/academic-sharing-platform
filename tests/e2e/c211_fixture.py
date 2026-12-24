"""合成账号与已批准治理项，只在 C2-11 独占的 Compose 测试项目运行。"""
import json
from pathlib import Path
import secrets
import subprocess
import bcrypt

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "build/c211"
COMPOSE = ["docker", "compose", "--env-file", ".c204b.local/runtime.env", "-p", "scholaris-b2-c211",
           "-f", "infra/compose/stage2/compose.yaml", "-f", str(OUT / "images.json")]


def sql(statement):
    """只向隔离容器的标准输入发送测试夹具，异常不回显 SQL。"""
    result = subprocess.run([*COMPOSE, "exec", "-T", "mysql", "sh", "-ec",
                             'MYSQL_PWD="$MYSQL_PASSWORD" mysql -uasp -BN --default-character-set=utf8mb4 asp'],
                            input=statement.encode(), capture_output=True, cwd=ROOT)
    if result.returncode:
        raise RuntimeError("隔离 MySQL 夹具执行失败")
    return result.stdout.decode().strip()


def prepare():
    if sql("SELECT COUNT(*) FROM sys_user") != "0" or sql(
            "SELECT COUNT(*) FROM out_output WHERE is_simulated=1 AND is_public=1") != "10436":
        raise RuntimeError("需在空账号、完成 C2-03 合成目录归并的专用库运行")
    # 仅选取有明确署名关系、可追溯的两条不同论文。
    pairs = sql("""SELECT o.id,MIN(a.scholar_id),o.version FROM out_output o
        JOIN out_output_author a ON o.id=a.output_id WHERE o.output_type='paper' AND o.is_public=1
        AND o.is_simulated=1 AND o.merged_into IS NULL AND o.deleted=0
        GROUP BY o.id ORDER BY o.id LIMIT 2""").splitlines()
    output, scholar, _ = pairs[0].split()
    target, _, version = pairs[1].split()
    evidence = sql(f"SELECT MIN(source_ref_id) FROM out_output_source WHERE output_id={target}")
    assert all(x.isdigit() for x in (target, version, evidence, output, scholar))
    credentials = {name: secrets.token_urlsafe(24) for name in ["c211owner", "c211reviewer"]}
    hashes = [bcrypt.hashpw(p.encode(), bcrypt.gensalt()).decode() for p in credentials.values()]
    note = json.dumps(dict(approved=True, outputId=target, version=int(version),
                           patch={"title": "SYNTHETIC C211 verified title"}))
    sql(f"""START TRANSACTION;
        INSERT INTO sys_user(id,username,password_hash) VALUES
        (21101,'c211owner','{hashes[0]}'),(21102,'c211reviewer','{hashes[1]}');
        INSERT INTO sys_role(id,code,name) VALUES(21103,'c211review','C211 synthetic reviewer');
        INSERT INTO sys_role_permission VALUES(21103,'claim:review'),(21103,'data:govern');
        INSERT INTO sys_user_role(id,account_id,role_id) VALUES(21104,21102,21103);
        INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref,decision_note)
            VALUES(21105,'correction','output',{target},'{evidence}','{note}');
        COMMIT;""")
    item = dict(id="21105", kind="correction", status="pending", objectId=target, version=1,
                evidence=dict(kind="snapshot", referenceId=evidence, summary="SYNTHETIC C211"))
    queue = {"items": {"21105": dict(value=item, actors=["21102"], createdAt="2026-12-20T10:00:00Z")}}
    (OUT / "queue.json").write_text(json.dumps(queue), encoding="utf8")
    override = {"services": {"admin": {"environment": {"ASP_ADMIN_FIXTURE": "/case/queue.json"},
                                       "volumes": [{"type": "bind", "source": str(OUT / "queue.json"),
                                                    "target": "/case/queue.json", "read_only": True}]}}}
    (OUT / "case.json").write_text(json.dumps(override), encoding="utf8")
    return credentials, output, scholar, target, int(version)
