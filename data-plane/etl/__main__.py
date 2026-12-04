"""本地四类合成样本闭环与生产 Outbox 单次投递入口。"""
import argparse
import json
from pathlib import Path

from etl.clean import clean_batch
from etl.merge import Merger
from etl.merge.database import Database
from etl.merge.outbox import Publisher, RabbitTransport
from etl.models import Receipt, SourceSpec


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["demo", "publish"])
    parser.add_argument("--db", type=Path, default=Path("build/etl/demo.sqlite3"))
    parser.add_argument("--sample", type=Path, default=Path(__file__).parents[1] / "samples/etl-four-types.json")
    args = parser.parse_args()
    if args.action == "publish":
        transport = RabbitTransport()
        try:
            print(json.dumps({"published": Publisher(Database.from_env(), transport).run_once()}))
        finally:
            transport.close()
        return
    sample = json.loads(args.sample.read_text(encoding="utf-8"))
    source = SourceSpec.model_validate(sample["source"])
    database = Database(args.db)
    database.initialize_fixture()
    with database.transaction() as db:
        if not db.one("SELECT id FROM col_source WHERE id=?", (source.source_id,)):
            db.execute("INSERT INTO col_source (id,name) VALUES (?,?)", (source.source_id, source.source_code))
    cleaned = clean_batch(sample["records"], source, formal=False)
    result = Merger(database, formal=False).apply(cleaned.records, Receipt.model_validate(sample["receipt"]))
    with database.transaction() as db:
        events = [json.loads(r["payload"]) for r in db.all("SELECT payload FROM evt_outbox ORDER BY created_at")]
    output = {"result": result.model_dump(), "skipped": cleaned.skipped, "events": events, "synthetic": True}
    print(json.dumps(output, ensure_ascii=False))


if __name__ == "__main__":
    main()
