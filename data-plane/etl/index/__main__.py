"""启动持续投影，或执行一次版本化索引重建与回退。"""
import argparse
import logging
import os
from pathlib import Path

from etl.index.consumer import run
from etl.index.elasticsearch import Elasticsearch
from etl.index.operations import OutputIndex
from etl.merge.database import Database

TEMPLATE = Path("docs/05-构件设计/database/es/mappings/asp_outputs.template.json")


def positive(value: str) -> int:
    number = int(value)
    if number < 1:
        raise argparse.ArgumentTypeError("需要正整数")
    return number


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("consume")
    rebuild = commands.add_parser("rebuild")
    rebuild.add_argument("--version", type=positive, required=True)
    rebuild.add_argument("--template", type=Path, default=TEMPLATE)
    rebuild.add_argument("--batch-size", type=positive, default=200)
    rollback = commands.add_parser("rollback")
    rollback.add_argument("--from-version", type=positive, required=True)
    rollback.add_argument("--to-version", type=positive, required=True)
    rollback.add_argument("--batch-size", type=positive, default=200)
    args = parser.parse_args()

    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    references = os.environ.get("ASP_OUTPUT_REFERENCES")
    index = OutputIndex(Database.from_env(), Elasticsearch.from_env(), Path(references) if references else None)
    if args.action == "consume":
        run(index)
    elif args.action == "rebuild":
        index.rebuild(f"asp_outputs_v{args.version}", args.template, args.batch_size)
    else:
        index.rollback(f"asp_outputs_v{args.from_version}", f"asp_outputs_v{args.to_version}", args.batch_size)


if __name__ == "__main__":
    main()
