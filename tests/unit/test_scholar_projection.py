"""编排学者投影：公开字段、撤销认领与有效成果统计随重发布同步。"""
import importlib.util
import json
from pathlib import Path

from etl.index.elasticsearch import EsError
from etl.merge.database import Database


def _module():
    path = Path(__file__).resolve().parents[2] / "infra/compose/stage2/scholar_projection.py"
    spec = importlib.util.spec_from_file_location("stage2_scholar_projection", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class FakeElasticsearch:
    def __init__(self):
        self.alias: set[str] = set()
        self.documents: dict[str, dict[str, dict]] = {}
        self.actions = []
        self.endpoint = "http://es.test"
        self.headers = {"Content-Type": "application/json"}

    def request(self, method: str, path: str, data=None):
        self.actions.append((method, path))
        if method == "GET" and path == "/_alias/asp_scholars":
            if not self.alias:
                raise EsError(404, {"error": "alias_missing_exception"})
            return {name: {"aliases": {"asp_scholars": {}}} for name in sorted(self.alias)}
        if method == "PUT" and path.count("/") == 1:
            return {"acknowledged": True}
        if method == "PUT" and "/_doc/" in path:
            index, doc_id = path.strip("/").split("/_doc/")
            self.documents.setdefault(index, {})[doc_id] = data
            return {}
        if method == "POST" and path.endswith("/_refresh"):
            return {}
        if method == "GET" and path.endswith("/_count"):
            return {"count": len(self.documents.get(path.strip("/").split("/")[0], {}))}
        if method == "POST" and path == "/_aliases":
            for action in data["actions"]:
                if "remove" in action:
                    self.alias.discard(action["remove"]["index"])
                if "add" in action:
                    self.alias.add(action["add"]["index"])
            return {}
        raise AssertionError(f"未预期的 ES 请求 {method} {path}")


def test_scholar_projection_publishes_public_fields_and_tracks_visibility(
        tmp_path, monkeypatch, etl_database):
    module = _module()
    (tmp_path / "scholars.json").write_text(
        json.dumps({"template": {"settings": {}, "mappings": {}, "aliases": {"asp_scholars": {}}}}),
        encoding="utf8")
    monkeypatch.chdir(tmp_path)
    with etl_database.transaction() as db:
        db.execute("CREATE TABLE clm_portal_grant(scholar_id INTEGER, revoked_at TEXT)")
        db.execute("INSERT INTO sch_field(id,code,name,taxonomy_version) VALUES (1,'AI','人工智能','v1')")
        db.execute("INSERT INTO sch_scholar(id,display_name,name_norm) VALUES (1,'学者甲','xuezhejia')")
        db.execute("INSERT INTO sch_scholar(id,display_name,name_norm) VALUES (2,'学者乙','xuezheyi')")
        db.execute("INSERT INTO sch_institution(id,name,name_norm) VALUES (10,'样本大学','yangben')")
        db.execute("INSERT INTO sch_scholar_institution VALUES (1,10)")
        db.execute("INSERT INTO sch_scholar_field VALUES (1,1)")
        db.execute("INSERT INTO clm_portal_grant VALUES (1,NULL)")
        db.execute("INSERT INTO clm_portal_grant VALUES (2,'2026-12-01T00:00:00Z')")
        for output_id, public in ((100, 1), (101, 0), (102, 1)):
            db.execute("""INSERT INTO out_output(id,output_type,title,related_year,date_precision,
                          content_hash,deleted,is_public,is_simulated,version)
                          VALUES (?,'paper','样本',2024,'year','hash',0,?,0,1)""", (output_id, public))
            db.execute("""INSERT INTO out_paper(output_id,doi,venue,abstract,keywords,citation_count)
                          VALUES (?,?, '期刊','摘要','[]',5)""", (output_id, f"10.1/test-{output_id}"))
        db.execute("INSERT INTO out_output_author(id,output_id,scholar_id,author_order) VALUES (1,100,1,1)")
        db.execute("INSERT INTO out_output_author(id,output_id,scholar_id,author_order) VALUES (2,101,1,2)")
        db.execute("INSERT INTO out_output_author(id,output_id,scholar_id,author_order) VALUES (3,102,2,1)")

    fake = FakeElasticsearch()

    class FakeBulkResponse:
        def __init__(self, payload):
            self._data = json.dumps(payload).encode("utf-8")

        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def read(self):
            return self._data

    def fake_urlopen(request, timeout=0):
        assert request.full_url == fake.endpoint + "/_bulk"
        assert request.headers["Content-type"] == "application/x-ndjson"
        lines = [json.loads(line) for line in request.data.decode("utf-8").splitlines() if line.strip()]
        for meta, doc in zip(lines[::2], lines[1::2], strict=True):
            action = meta["index"]
            fake.documents.setdefault(action["_index"], {})[action["_id"]] = doc
        return FakeBulkResponse({"errors": False, "items": []})

    monkeypatch.setattr(module, "urlopen", fake_urlopen)
    monkeypatch.setattr(module.Elasticsearch, "from_env", classmethod(lambda cls: fake))
    monkeypatch.setattr(Database, "from_env", classmethod(lambda cls: etl_database))

    module.publish()
    assert fake.alias == {"asp_scholars_v1"}
    first = fake.documents["asp_scholars_v1"]
    assert first["1"]["claim_status"] == "claimed"
    assert first["1"]["institution_name"] == ["样本大学"] and first["1"]["field_codes"] == ["AI"]
    assert first["1"]["output_count"] == 1 and first["1"]["citation_sum"] == 5
    assert first["2"]["claim_status"] == "unclaimed"

    with etl_database.transaction() as db:
        db.execute("UPDATE clm_portal_grant SET revoked_at='2026-12-20T00:00:00Z' WHERE scholar_id=1")
        db.execute("UPDATE out_output SET is_public=0 WHERE id=100")
    module.publish()
    assert fake.alias == {"asp_scholars_v2"}
    second = fake.documents["asp_scholars_v2"]
    assert second["1"]["claim_status"] == "unclaimed"
    assert "output_count" not in second["1"] and "citation_sum" not in second["1"]
    assert second["2"]["output_count"] == 1