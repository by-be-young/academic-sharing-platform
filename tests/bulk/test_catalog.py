"""C2-03 合成目录清单、标记与确定性生成测试。"""
from pathlib import Path

from collector.sources.catalog import CatalogSource, load_catalog_config, tiny_config
from etl.dedup import jaro_winkler

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / "data-plane" / "config" / "c2-03-synthetic-catalog.json"


def test_production_manifest_totals_and_synthetic_markers():
    config = load_catalog_config(MANIFEST)
    assert config.synthetic is True
    assert len(config.sources) == 12
    assert all(source.synthetic and source.access_method == "synthetic" for source in config.sources)
    assert all(source.domain.endswith(".invalid") for source in config.sources)
    assert all(source.robots_allowed is True and source.license for source in config.sources)
    assert config.canonical_per_type() == 2600
    base_total = sum(CatalogSource(config, source).total_records(config.base_generation)
                     for source in config.sources)
    incremental_total = sum(CatalogSource(config, source).total_records(config.incremental_generation)
                            for source in config.sources)
    assert base_total == 11000
    assert incremental_total == 144
    source = CatalogSource(config, config.sources[0])
    page = source.page("page-0001")
    assert len(page.records) == config.page_size
    for record in page.records:
        assert record.synthetic is True
        assert record.title.startswith("SYNTHETIC ")
        assert record.source_url.startswith("https://paper-a.scholaris.invalid/")
        assert record.type == "paper"
    assert page.checkpoint.startswith("cursor:syn-paper-a:g0:page-0001:")


def test_titles_are_distinct_and_fuzzy_variant_matches_by_similarity():
    config = tiny_config()
    source = CatalogSource(config, config.sources[0])
    titles = [source._title("paper", key) for key in range(30)]
    assert len(set(titles)) == 30
    for index, left in enumerate(titles):
        for right in titles[index + 1:]:
            assert jaro_winkler(left.lower(), right.lower()) < 0.88
    fuzzy = source._title("paper", 1, fuzzy=True)
    assert fuzzy != source._title("paper", 1)
    assert jaro_winkler(fuzzy.lower(), source._title("paper", 1).lower()) >= 0.92


def test_duplicate_targets_keep_year_for_policy_and_fuzzy_keys_present():
    config = load_catalog_config(MANIFEST)
    for source_def in config.sources:
        source = CatalogSource(config, source_def)
        targets = source._duplicate_target_keys()
        assert len(targets) == source.slot.duplicates
        assert all(source._date(source_def.source_type, key) is not None for key in targets)
        assert all(key < config.canonical_per_type() for key in targets)
        if source.slot.duplicates:
            records = source.page("page-0001").records
            assert records
    duplicate_sources = [CatalogSource(config, item) for item in config.sources
                         if config.slots[item.slot].duplicates]
    assert duplicate_sources
    for source in duplicate_sources:
        targets = source._duplicate_target_keys()
        assert all(key in targets for key in config.fuzzy_duplicate_keys)
