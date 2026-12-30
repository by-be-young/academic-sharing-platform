"""仅在一次性内部网络测量四类合成成果提交到检索可见的时间。"""
import json
import os
from pathlib import Path
import secrets
import tempfile
import subprocess
from time import monotonic, sleep


def measure() -> None:
    """在一次性 ETL 容器使用项目归并、发件箱和消费者，等待自然 refresh。"""
    from etl.clean import clean_batch
    from etl.events import OutputEvent
    from etl.index.elasticsearch import Elasticsearch
    from etl.index.facts import load
    from etl.index.operations import OutputIndex
    from etl.merge import Merger
    from etl.merge.database import Database
    from etl.merge.outbox import Publisher, RabbitTransport
    from etl.models import SourceSpec, Receipt

    db = Database.from_env()
    es = Elasticsearch.from_env()
    if es.active() is not None or os.environ["ASP_ETL_MYSQL_DATABASE"] != "sync_fixture":
        raise RuntimeError("需要全新隔离环境")
    with db.transaction() as tx:
        tx.execute("INSERT INTO col_source(id,name,config_version) VALUES(9001,'SYNTHETIC','synthetic-v1')")
    sample = json.loads(Path("/case/sample.json").read_text())
    records = clean_batch(sample["records"], SourceSpec.model_validate(sample["source"]), formal=False).records
    template = json.loads(Path("/case/template.json").read_text())
    template["template"]["settings"]["number_of_replicas"] = 0
    path = Path(tempfile.gettempdir()) / "fixture.json"
    path.write_text(json.dumps(template))
    index = OutputIndex(db, es)
    index.rebuild("asp_outputs_v1", path, 2)
    transport = RabbitTransport()
    try:
        channel = transport.channel
        exchange = os.environ["ASP_ETL_MQ_EXCHANGE"]
        channel.exchange_declare(exchange, exchange_type="topic", durable=True)
        queue = channel.queue_declare("", exclusive=True).method.queue
        channel.queue_bind(queue, exchange, routing_key="output.ingested")
        result = Merger(db, formal=False, publish_synthetic=True).apply(records, Receipt.model_validate(sample["receipt"]))
        start = monotonic()
        assert result.created == 4
        published = Publisher(db, transport).run_once()
        assert published == 4
        for _ in records:
            method, props, body = channel.basic_get(queue)
            event = OutputEvent.model_validate_json(body)
            assert props.message_id == event.eventId
            index.consume(event)
            channel.basic_ack(method.delivery_tag)
        while es.request("GET", "/asp_outputs/_count")["count"] != 4:
            if monotonic()-start > 300:
                raise TimeoutError("超过 5 分钟")
            sleep(0.1)
        visible = monotonic()-start
    finally:
        transport.close()
    with db.transaction() as tx:
        expected = {str(r["id"]): load(tx, r["id"]) for r in tx.all("SELECT id FROM out_output")}
    rebuild = monotonic()
    index.rebuild("asp_outputs_v2", path, 2)
    elapsed = monotonic()-rebuild
    assert es.active() == "asp_outputs_v2"
    for name in ("asp_outputs_v1", "asp_outputs_v2"):
        for key, projection in expected.items():
            doc = es.request("GET", f"/{name}/_doc/{key}")
            assert doc["_source"] == projection.document and not doc["_source"].get("is_deleted")
    print(json.dumps(dict(facts=len(expected), published=published, visibleSeconds=round(visible,3),
                          rebuildSeconds=round(elapsed,3), matchedBothIndexes=len(expected))))


def main() -> None:
    """所有服务使用本地镜像和独立凭据，禁止映射宿主端口。"""
    project = "sync-test-" + secrets.token_hex(6)
    secret = secrets.token_hex(24)
    root = Path.cwd()
    case = Path(__file__).resolve().parent
    mount = lambda src, dst: f"{src.resolve(strict=True)}:{dst}:ro"
    def health(cmd: str) -> dict:
        return dict(test=["CMD-SHELL", cmd], interval="3s", retries=45, timeout="5s")

    es_home = Path(subprocess.check_output(["docker", "image", "inspect", "-f", "{{.Config.WorkingDir}}",
                                            "scholaris-es:latest"], text=True).strip())
    services = {
        "mysql": dict(image="docker.1panel.live/library/mysql:8.0.45",
                      environment=dict(MYSQL_DATABASE="sync_fixture", MYSQL_USER="asp", MYSQL_PASSWORD=secret,
                                       MYSQL_ROOT_PASSWORD=secrets.token_hex(24)),
                      volumes=[mount(root/"infra/db/migration/V1__baseline.sql", "/docker-entrypoint-initdb.d/01.sql")],
                      healthcheck=health("MYSQL_PWD=$$MYSQL_PASSWORD mysql -h127.0.0.1 -uasp sync_fixture -e 'SELECT id FROM out_output LIMIT 0'")),
        "mq": dict(image="docker.1panel.live/library/rabbitmq:4.1-management-alpine",
                   environment=dict(RABBITMQ_DEFAULT_USER="asp", RABBITMQ_DEFAULT_PASS=secret),
                   healthcheck=health("rabbitmq-diagnostics -q check_running && rabbitmq-diagnostics -q check_port_connectivity")),
        "es": dict(image="scholaris-es:latest",
                   environment={"discovery.type":"single-node", "xpack.security.enabled":"false",
                                "ES_JAVA_OPTS":"-Xms768m -Xmx768m"},
                   volumes=[mount(root/"data/seeds/synonyms.txt",str(es_home / "config/analysis/synonyms.txt"))],
                   healthcheck=health("curl -fsS 'localhost:9200/_cluster/health?wait_for_status=yellow&timeout=3s' | grep -q '\"timed_out\":false'")),
        "probe": dict(image="scholaris-etl:latest", command=["python","/case/sync_fixture.py"],
                      volumes=[mount(Path(__file__),"/case/sync_fixture.py"),
                               mount(case/"etl-four-types.json","/case/sample.json"),
                               mount(case/"asp_outputs.template.json","/case/template.json"),
                               mount(case/"data-plane/etl","/work/etl"),
                               mount(case/"data-plane/commons","/work/commons")],
                      environment=dict(PYTHONPATH="/work", ASP_ETL_MYSQL_USER="asp", ASP_ETL_MYSQL_HOST="mysql",
                                       ASP_ETL_MYSQL_PORT="3306", ASP_ETL_MYSQL_PASSWORD=secret,
                                       ASP_ETL_MYSQL_DATABASE="sync_fixture", ASP_ES_ENDPOINT="http://es:9200",
                                       ASP_ETL_MQ_HOST="mq", ASP_ETL_MQ_USER="asp", ASP_ETL_MQ_PASSWORD=secret,
                                       ASP_ETL_MQ_EXCHANGE="fixture.events", ASP_ETL_MQ_VHOST="/", ASP_ETL_MQ_PORT="5672")),
    }
    config = json.dumps(dict(services=services, networks={"default":{"internal":True}}))
    def compose(*args: str) -> None:
        subprocess.run(["docker","compose","--progress","quiet","-p",project,"-f","-",*args],
                       input=config, text=True, check=True)
    try:
        compose("up","-d","--pull","never","--wait","mysql","mq","es")
        compose("run","--rm","--no-deps","-T","probe")
    finally:
        compose("down","-v","--timeout","5")


if __name__ == "__main__":
    if os.environ.get("ASP_ETL_MYSQL_DATABASE") == "sync_fixture":
        measure()
    else:
        main()
