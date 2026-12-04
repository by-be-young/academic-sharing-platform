"""ETL 单元夹具仅使用明确合成记录。"""
import json
from pathlib import Path

import pytest

from etl.clean import clean_record
from etl.config import load_policy
from etl.models import SourceSpec


@pytest.fixture
def sample():
    return json.loads((Path(__file__).parents[3] / "data-plane/samples/etl-four-types.json").read_text(encoding="utf-8"))


@pytest.fixture
def etl_source(sample):
    return SourceSpec.model_validate(sample["source"])


@pytest.fixture
def record(sample, etl_source):
    return clean_record(sample["records"][0], etl_source, formal=False)


@pytest.fixture
def policy():
    return load_policy()
