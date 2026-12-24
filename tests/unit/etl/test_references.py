"""验证成果来源公开投影保留许可准入状态，供来源完整度读取。"""

from etl.index.references import snapshot


class ReferenceSession:
    def all(self, sql: str):
        if "display_name" in sql:
            return []
        if "i.name" in sql:
            return []
        if "f.name" in sql:
            return []
        return [
            {"id": 7, "license": "CC BY 4.0", "permission_status": "approved"},
            {"id": 8, "license": None, "permission_status": "pending"},
        ]


def test_snapshot_keeps_approved_status_and_only_licensed_sources():
    references = snapshot(ReferenceSession())["references"]

    assert references["sourceLicenses"] == {"7": "CC BY 4.0"}
    assert references["approvedSources"] == {"7": True, "8": False}
