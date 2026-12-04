"""合成来源准入、限速默认和正式链路隔离。"""
import json

import pytest
from pydantic import ValidationError

from collector.sources import Source, load_registry, validate_source


@pytest.mark.parametrize("field", ["robots_allowed", "license", "rate_limit"])
def test_missing_registration_rejected(source, field):
    setattr(source, field, None)
    result = validate_source(source)
    assert not result.eligible and result.code == 40001
    assert any(field in reason for reason in result.reasons)


@pytest.mark.parametrize("field", ["paid", "requires_login", "requires_captcha"])
def test_red_lines_rejected(source, field):
    setattr(source, field, True)
    assert not validate_source(source).eligible


def test_effective_rate_uses_stricter_value(source):
    source.rate_limit.request_interval_seconds = None
    source.crawl_delay = None
    assert validate_source(source).interval == 10
    assert validate_source(source).interval_source == "来源：默认值"
    source.rate_limit.request_interval_seconds = 0.1
    assert validate_source(source).interval == 2
    source.crawl_delay = 20
    assert validate_source(source).interval == 20
    assert not validate_source(source, formal=True).eligible


@pytest.mark.parametrize("changes", [{"access_method": "http"}, {"domain": "example.com"},
                                       {"synthetic": False}, {"mock_data_ref": "real.json"}])
def test_only_synthetic_registered_input(source, changes):
    with pytest.raises(ValidationError):
        Source.model_validate({**source.model_dump(), **changes})


def test_registry_fail_closed_and_config_version(engine, source, tmp_path):
    with pytest.raises(FileNotFoundError):
        load_registry(tmp_path / "missing.json")
    path = tmp_path / "registry.json"
    path.write_text("{bad", encoding="utf-8")
    with pytest.raises(ValueError):
        load_registry(path)
    path.write_text(json.dumps({"sources": [source.model_dump()] * 2}), encoding="utf-8")
    with pytest.raises(ValueError, match="重复"):
        load_registry(path)
    with pytest.raises(ValueError, match="版本"):
        engine.create("task", source, ["s"], "trace", "wrong-version")
    source.permission_status = "pending"
    with pytest.raises(ValueError, match="40001"):
        engine.create("task", source, ["s"], "trace", source.config_version)
