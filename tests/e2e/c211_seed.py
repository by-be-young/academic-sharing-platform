"""仅在 B 组隔离 Compose 的 etl 一次性容器内运行，复用 C2-03 合成采集与归并。"""
import json
import os
from tempfile import gettempdir
from pathlib import Path

from bulk.pipeline import Clock, _run_phase, _state_digest, _state_counts
from collector.scheduler.engine import Engine
from collector.scheduler.worker import Worker
from collector.sources.catalog import CatalogSource, load_catalog_config
from collector.sources.cursor import CursorStore
from commons.config import Settings
from etl.merge import Merger, identifier
from etl.merge.database import Database
from etl.merge.registration import register_sources


def collect():
    if os.environ.get("C211_ISOLATED") != "scholaris-b2" or os.environ["ASP_ETL_MYSQL_HOST"] != "mysql":
        raise RuntimeError("需要专用隔离项目")
    db = Database.from_env()
    config = load_catalog_config(Path("/case/catalog.json"))
    with db.transaction() as conn:
        if conn.one("SELECT id FROM sys_user LIMIT 1") or conn.one("SELECT id FROM out_output WHERE is_simulated=0 LIMIT 1"):
            raise RuntimeError("非空验收环境")
    register_sources(db, [s.to_registration() for s in config.sources])
    with db.transaction() as conn:
        for code in config.field_codes:
            if not conn.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?", (code, config.taxonomy_version)):
                conn.execute("INSERT INTO sch_field(id,code,name,taxonomy_version,depth) VALUES (?,?,?,?,1)",
                             (identifier("field", config.taxonomy_version, code), code, "合成领域 " + code,
                              config.taxonomy_version))
    root = Path(gettempdir()) / "c211"
    (root / "collector").mkdir(parents=True, exist_ok=True)
    clock = Clock()
    engine = Engine(Settings(db_path=root / "execution.sqlite3", snapshot_dir=root / "collector/snapshots",
                             max_retries=3, timeout_seconds=1800), clock=clock, jitter=lambda: 0.5)
    catalogs = {s.source_code: CatalogSource(config, s) for s in config.sources}
    workers = {s.source_code: Worker(engine, s.to_source(), catalogs[s.source_code]) for s in config.sources}
    cursor = CursorStore(root / "cursors.sqlite3")
    merger = Merger(db, formal=False, publish_synthetic=True)
    for phase in ("base", "incremental", "refetch"):
        if phase == "refetch":
            before = (_state_digest(db), _state_counts(db))
            for catalog in catalogs.values():
                catalog.prepare_refetch()
        _run_phase(engine, workers, merger, cursor, config, catalogs, db, clock, phase, root)
        with db.transaction() as conn:
            rows = conn.all("SELECT output_type, COUNT(*) AS n FROM out_output WHERE is_public=1 "
                            "AND is_simulated=1 AND deleted=0 AND merged_into IS NULL GROUP BY output_type")
            counts = {r["output_type"]: r["n"] for r in rows}
            print(json.dumps({"phase": phase, "counts": counts}), flush=True)
            if len(counts) != 4 or sum(counts.values()) < 10000:
                raise RuntimeError("成果数量不足")
            if phase == "incremental":
                expected = counts
        if phase == "refetch" and (counts != expected or before != (_state_digest(db), _state_counts(db))):
            raise RuntimeError("重抓后事实或事件变化")


if __name__ == "__main__":
    collect()
