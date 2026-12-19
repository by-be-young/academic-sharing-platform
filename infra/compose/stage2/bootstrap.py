"""只在首次启动建立索引，后续启动沿用原读别名；同时发布公开参考快照。"""
import os
import subprocess
import sys
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import urlopen

import pika


def main() -> None:
    """先声明事件交换机与回执队列，再启动持久投影消费者。"""
    connection = pika.BlockingConnection(pika.ConnectionParameters(
        host=os.environ["ASP_ETL_MQ_HOST"], credentials=pika.PlainCredentials(
            os.environ["ASP_ETL_MQ_USER"], os.environ["ASP_ETL_MQ_PASSWORD"])))
    channel = connection.channel()
    exchange = os.environ["ASP_ETL_MQ_EXCHANGE"]
    channel.exchange_declare(exchange, "topic", durable=True)
    channel.queue_declare("asp.admin.receipts", durable=True)
    channel.queue_bind("asp.admin.receipts", exchange, "collection.#")
    connection.close()
    try:
        with urlopen(os.environ["ASP_ES_ENDPOINT"] + "/_alias/asp_outputs", timeout=10):
            pass
    except HTTPError as error:
        if error.code != 404:
            raise
        with urlopen(os.environ["ASP_ES_ENDPOINT"]
                     + "/_cluster/health?wait_for_status=yellow&timeout=60s", timeout=90):
            pass
        subprocess.run([sys.executable, "-m", "etl.index", "rebuild", "--version", "1",
                        "--template", "template.json"], check=True)
    references = os.environ.get("ASP_OUTPUT_REFERENCES")
    if references:
        Path(references).parent.mkdir(parents=True, exist_ok=True)
        subprocess.run([sys.executable, "-m", "etl.index.references", "--output", references], check=True)
    Path("initialized").touch()
    os.execl(sys.executable, sys.executable, "-m", "etl.index", "consume")


if __name__ == "__main__":
    main()
