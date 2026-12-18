"""持久离线索引验收适配器；使用既有 OutputIndex 投影，不冒充 Elasticsearch。"""
import json
import sqlite3
from pathlib import Path

from etl.index.facts import Projection


class LocalIndex:
    def __init__(self, path: Path):
        self.path = path
        with sqlite3.connect(path) as db:
            db.execute('CREATE TABLE IF NOT EXISTS documents (id TEXT PRIMARY KEY, version INTEGER NOT NULL, body TEXT NOT NULL)')

    def active(self) -> str:
        return 'asp_outputs_v1'

    def write(self, index: str, projection: Projection) -> None:
        if index != self.active():
            raise ValueError('离线适配器只写版本化物理索引')
        body = json.dumps(projection.document, ensure_ascii=False, sort_keys=True)
        with sqlite3.connect(self.path) as db:
            old = db.execute('SELECT version,body FROM documents WHERE id=?', (projection.output_id,)).fetchone()
            if old and old[0] > projection.version:
                return
            if old and old[0] == projection.version:
                if old[1] != body:
                    raise ValueError('同版本投影异内容')
                return
            db.execute('INSERT INTO documents VALUES (?,?,?) ON CONFLICT(id) DO UPDATE SET version=excluded.version,body=excluded.body',
                       (projection.output_id, projection.version, body))

    def verify(self, index: str, expected: list[Projection]) -> None:
        with sqlite3.connect(self.path) as db:
            for item in expected:
                row = db.execute('SELECT version,body FROM documents WHERE id=?', (item.output_id,)).fetchone()
                if row is None or row[0] != item.version or json.loads(row[1]) != item.document:
                    raise RuntimeError(f'离线索引对账失败 {item.output_id}')

    def verify_count(self, index: str, total: int) -> None:
        with sqlite3.connect(self.path) as db:
            if db.execute('SELECT COUNT(*) FROM documents').fetchone()[0] != total:
                raise RuntimeError('离线索引计数不一致')
