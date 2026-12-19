"""离线本地投影适配器：版本、对账、别名与索引切换测试。"""
from pathlib import Path

import pytest

from etl.index.elasticsearch import EsError
from etl.index.facts import Projection
from etl.index.local import LocalElasticsearch
from etl.index.operations import OutputIndex
from etl.merge.database import Database

ROOT = Path(__file__).resolve().parents[2]
TEMPLATE = ROOT / "docs" / "05-构件设计" / "database" / "es" / "mappings" / "asp_outputs.template.json"


def test_local_index_versioning_verification_and_routing(tmp_path):
    es = LocalElasticsearch(tmp_path / "local.sqlite3")
    try:
        assert es.active() is None
        es.create("asp_outputs_v1", TEMPLATE)
        assert es.active() is None
        with pytest.raises(RuntimeError):
            es.verify_count("asp_outputs_v1", 1)
        doc = Projection("101", 1, {"output_id": "101", "output_type": "paper", "title": "SYNTHETIC 甲"})
        es.write("asp_outputs_v1", doc)
        es.verify("asp_outputs_v1", [doc])
        es.verify_count("asp_outputs_v1", 1)
        es.route(None, "asp_outputs_v1")
        assert es.active() == "asp_outputs_v1"
        assert es.stats()["documents"] == 1
        assert es.stats()["synthetic_mock_documents"] == 0
        # 低版本与同版本写入都不能覆盖已有投影。
        es.write("asp_outputs_v1", Projection("101", 1, {"output_id": "101", "title": "changed"}))
        es.write("asp_outputs_v1", Projection("101", 0, {"output_id": "101", "title": "older"}))
        assert es.documents("asp_outputs_v1")[0]["source"]["title"] == "SYNTHETIC 甲"
        es.write("asp_outputs_v1", Projection("101", 2, {"output_id": "101", "title": "SYNTHETIC 乙"}))
        assert es.documents("asp_outputs_v1")[0]["version"] == 2
        with pytest.raises(RuntimeError, match="索引对账失败"):
            es.verify("asp_outputs_v1", [doc])
        with pytest.raises(ValueError, match="版本"):
            es.create("asp_outputs_v1", TEMPLATE)
        es.create("asp_outputs_v2", TEMPLATE)
        newer = Projection("101", 2, {"output_id": "101", "title": "SYNTHETIC 乙"})
        es.write("asp_outputs_v2", newer)
        es.route("asp_outputs_v1", "asp_outputs_v2")
        assert es.active() == "asp_outputs_v2"
        assert es.request("GET", "/asp_outputs_v2/_count")["count"] == 1
        assert es.request("GET", "/_alias/asp_outputs") == {
            "asp_outputs_v2": {"aliases": {"asp_outputs": {}}}}
        with pytest.raises(EsError):
            es.request("GET", "/asp_outputs_v9/_mapping")
        with pytest.raises(RuntimeError):
            es.route("asp_outputs_v1", "asp_outputs_v2")
    finally:
        es.close()


def test_output_index_rebuild_and_rollback_against_local_projection(tmp_path):
    database = Database(tmp_path / "facts.sqlite3")
    database.initialize_fixture()
    es = LocalElasticsearch(tmp_path / "local.sqlite3")
    try:
        index = OutputIndex(database, es)
        index.rebuild("asp_outputs_v1", TEMPLATE, 100)
        assert es.active() == "asp_outputs_v1"
        index.rebuild("asp_outputs_v2", TEMPLATE, 100)
        assert es.active() == "asp_outputs_v2"
        # 回退操作要求目标版本低于当前活动索引并把旧索引重新带回别名。
        with pytest.raises(ValueError, match="旧物理索引"):
            index.rollback("asp_outputs_v1", "asp_outputs_v2", 100)
        index.rollback("asp_outputs_v2", "asp_outputs_v1", 100)
        assert es.active() == "asp_outputs_v1"
        assert es.stats("asp_outputs_v1")["documents"] == 0
    finally:
        es.close()
