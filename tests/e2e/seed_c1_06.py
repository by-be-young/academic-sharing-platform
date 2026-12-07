"""为 C1-06 联调首次发布公开成果索引、学者状态和参考快照。"""
import argparse
import json
from pathlib import Path

from etl.index.__main__ import TEMPLATE
from etl.index.elasticsearch import Elasticsearch
from etl.index.operations import OutputIndex
from etl.merge.database import Database


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("references", type=Path)
    args = parser.parse_args()
    database = Database.from_env()
    elasticsearch = Elasticsearch.from_env()
    existing = elasticsearch.request("GET", "/_resolve/index/asp_*")
    if existing["indices"] or existing["aliases"]:
        raise ValueError("请为 C1-06 联调使用全新的隔离 ES")
    OutputIndex(database, elasticsearch, args.references).rebuild("asp_outputs_v106", TEMPLATE, 2)
    scholars = TEMPLATE.with_name("asp_scholars.template.json")
    elasticsearch.request("PUT", "/_index_template/asp_scholars", json.loads(scholars.read_text(encoding="utf-8")))
    elasticsearch.request("PUT", "/asp_scholars_v106", {})
    snapshot = json.loads(args.references.read_text(encoding="utf-8"))
    for scholar_id, scholar in snapshot["references"]["scholars"].items():
        elasticsearch.request("PUT", f"/asp_scholars_v106/_doc/{scholar_id}", {
            "scholar_id": scholar_id, "name": scholar["name"], "claim_status": scholar["claimState"],
        })
    elasticsearch.request("POST", "/asp_scholars_v106/_refresh")


if __name__ == "__main__":
    main()
