"""采集测试共享夹具：临时日志、虚拟时钟与明确标识的合成来源。"""
from dataclasses import dataclass
from pathlib import Path

import pytest

from collector.scheduler.engine import Engine
from collector.sources import load_registry
from commons.config import Settings

ROOT = Path(__file__).resolve().parents[1]


@dataclass
class Clock:
    value: float = 1796342400

    def __call__(self) -> float:
        return self.value

    def advance(self, seconds: float) -> None:
        self.value += seconds


@pytest.fixture
def clock():
    return Clock()


@pytest.fixture
def source():
    return load_registry(ROOT / "data-plane/config/synthetic-sources.json").sources[0]


@pytest.fixture
def engine(tmp_path, clock):
    return Engine(Settings(db_path=tmp_path / "execution.sqlite3", snapshot_dir=tmp_path / "synthetic"),
                  clock=clock, jitter=lambda: 0.5)


@pytest.fixture
def task(engine, source):
    return engine.create("task", source, ["page-1", "page-2"], "trace", source.config_version)


@pytest.fixture
def etl_sample():
    import json
    return json.loads((ROOT / "data-plane/samples/etl-four-types.json").read_text(encoding="utf-8"))


@pytest.fixture
def etl_records(etl_sample):
    from etl.clean import clean_batch
    from etl.models import SourceSpec
    return clean_batch(etl_sample["records"], SourceSpec.model_validate(etl_sample["source"]), formal=False).records


@pytest.fixture
def etl_database(tmp_path):
    from etl.merge.database import Database
    database = Database(tmp_path / "facts.sqlite3")
    database.initialize_fixture()
    with database.transaction() as db:
        db.execute("INSERT INTO col_source (id,name) VALUES (?,?)", (9001,"synthetic-etl"))
        db.execute("INSERT INTO col_source (id,name) VALUES (?,?)", (9002,"synthetic-other"))
    return database
