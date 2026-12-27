"""按真实数据采集计划把 OpenAlex 与 Crossref 公开成果导入生产事实库。

仅调用 `etl.clean` 与唯一事实写入口 `etl.merge`；请求遵守 2 秒/域名下限、
robots/许可准入与失败重试，原始分页快照保留在工作目录用于复核。默认按
页抓取、按分片事务归并，重复执行时由分片回执实现幂等。
"""
import argparse
import http.client
import json
import re
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from etl.clean import clean_batch, name_normalize, text as clean_text
from etl.dedup import digest
from etl.merge import Merger, identifier
from etl.merge.database import Database
from etl.merge.registration import register_sources
from etl.merge.taxonomy import (
    enrich_secondary_fields,
    seed_secondary_fields,
)
from etl.models import Receipt, SourceSpec
from collector.sources.openalex import map_openalex_work

UA = "SCHOLARIS-data-plane/0.1 (public metadata collector; respectful rate limit)"
TAXONOMY = "openalex-v1"
FIELD_NAMES = {
    "OA-LIFE": "生命科学",
    "OA-PHYS": "物理科学",
    "OA-HEALTH": "健康科学",
    "OA-SOC": "社会科学",
}
FIELD_MAPPING = {
    "Life Sciences": "OA-LIFE",
    "Physical Sciences": "OA-PHYS",
    "Health Sciences": "OA-HEALTH",
    "Social Sciences": "OA-SOC",
}
FIELD_KEYWORDS = {
    "medicine": "OA-HEALTH", "medical": "OA-HEALTH", "clinical": "OA-HEALTH",
    "health": "OA-HEALTH", "nursing": "OA-HEALTH", "dentistry": "OA-HEALTH",
    "pharmacolog": "OA-HEALTH", "epidemiolog": "OA-HEALTH",
    "biology": "OA-LIFE", "biolog": "OA-LIFE", "genetic": "OA-LIFE",
    "biochem": "OA-LIFE", "agricultur": "OA-LIFE", "ecolog": "OA-LIFE",
    "plant": "OA-LIFE", "zoolog": "OA-LIFE", "microbiolog": "OA-LIFE",
    "physics": "OA-PHYS", "chemistry": "OA-PHYS", "chemical": "OA-PHYS",
    "material": "OA-PHYS", "engineering": "OA-PHYS", "mathemat": "OA-PHYS",
    "computer": "OA-PHYS", "astronom": "OA-PHYS", "geolog": "OA-PHYS",
    "earth": "OA-PHYS", "energy": "OA-PHYS", "environmental": "OA-PHYS",
    "economics": "OA-SOC", "econom": "OA-SOC", "social": "OA-SOC",
    "psycholog": "OA-SOC", "sociolog": "OA-SOC", "education": "OA-SOC",
    "politic": "OA-SOC", "law": "OA-SOC", "business": "OA-SOC",
    "management": "OA-SOC", "history": "OA-SOC", "philosophy": "OA-SOC",
    "art": "OA-SOC", "linguistic": "OA-SOC", "geograph": "OA-SOC",
}
OPENALEX_SELECT = [
    "id", "title", "updated_date", "created_date", "authorships", "topics",
    "primary_topic", "keywords", "primary_location", "biblio", "publication_year",
    "publication_date", "publication_date_precision", "doi", "cited_by_count",
    "abstract_inverted_index", "type",
]


def openalex_page_paths(work_dir: Path) -> list[Path]:
    """按数值页码排序 OpenAlex 原始分页，避免 page-1000 被字典序排到 page-101 前。"""
    def page_number(path: Path) -> int:
        match = re.fullmatch(r"page-(\d+)\.json", path.name)
        return int(match.group(1)) if match else 10**9
    return sorted((work_dir / "raw" / "openalex").glob("page-*.json"), key=page_number)

SOURCES = {
    "openalex": {
        "etl_source_id": 9401,
        "source_id": "openalex-works",
        "source_code": "openalex-works",
        "source_name": "OpenAlex Works",
        "source_type": "paper",
        "access_method": "http_json",
        "domain": "api.openalex.org",
        "config_version": "openalex-v1",
        "mock_data_ref": "data/samples/real-openalex.json",
        "status": "active",
        "permission_status": "approved",
        "robots_allowed": True,
        "license": "CC0 1.0 (OpenAlex public metadata)",
        "attribution": "OpenAlex",
        "rate_limit": {"request_interval_seconds": 2.0, "concurrency": 2},
        "crawl_delay": 0.0,
        "paid": False,
        "requires_login": False,
        "requires_captcha": False,
        "synthetic": False,
    },
    "crossref": {
        "etl_source_id": 9402,
        "source_id": "crossref-works",
        "source_code": "crossref-works",
        "source_name": "Crossref Works",
        "source_type": "paper",
        "access_method": "http_json",
        "domain": "api.crossref.org",
        "config_version": "crossref-v1",
        "mock_data_ref": "data/samples/real-crossref.json",
        "status": "active",
        "permission_status": "approved",
        "robots_allowed": True,
        "license": "Crossref public metadata (open REST API)",
        "attribution": "Crossref",
        "rate_limit": {"request_interval_seconds": 2.0, "concurrency": 1},
        "crawl_delay": 0.0,
        "paid": False,
        "requires_login": False,
        "requires_captcha": False,
        "synthetic": False,
    },
}


def emit(payload: dict[str, Any]) -> None:
    print(json.dumps(payload, ensure_ascii=False), flush=True)


def request_json(url: str, accept: str = "application/json", attempts: int = 4) -> dict[str, Any]:
    """只读 GET；429/5xx/网络错误退避重试，其它状态直接报错。"""
    last: Exception | None = None
    for attempt in range(1, attempts + 1):
        request = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": accept})
        try:
            with urllib.request.urlopen(request, timeout=60) as response:
                body = response.read()
                if len(body) > 20_000_000:
                    raise ValueError("响应超过 20MB 上限")
                return json.loads(body)
        except urllib.error.HTTPError as error:
            last = RuntimeError(f"HTTP {error.code} {url[:160]}")
            if error.code not in (408, 425, 429, 500, 502, 503, 504):
                raise
            wait = min(60, 5 * attempt * attempt)
        except (urllib.error.URLError, TimeoutError, OSError) as error:
            last = RuntimeError(f"network {type(error).__name__} {url[:160]}")
            wait = min(60, 5 * attempt * attempt)
        except (json.JSONDecodeError, http.client.HTTPException) as error:
            last = RuntimeError(f"invalid response {type(error).__name__} {url[:160]}")
            wait = min(60, 5 * attempt * attempt)
        emit({"stage": "retry", "attempt": attempt, "wait": wait, "error": str(last)})
        time.sleep(wait)
    raise RuntimeError(f"请求失败：{last}")


def fetch_openalex_pages(work_dir: Path, pages: int, per_page: int) -> int:
    raw_dir = work_dir / "raw" / "openalex"
    raw_dir.mkdir(parents=True, exist_ok=True)
    base = "https://api.openalex.org/works"
    count = 0
    for page in range(1, pages + 1):
        path = raw_dir / f"page-{page:03d}.json"
        if path.exists():
            payload = json.loads(path.read_text(encoding="utf-8"))
        else:
            params = {
                "per-page": per_page,
                "page": page,
                "select": ",".join(OPENALEX_SELECT),
                "filter": "type:article,from_publication_date:2024-01-01",
                "sort": "publication_date:desc",
            }
            url = base + "?" + urllib.parse.urlencode(params)
            payload = request_json(url)
            path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
            time.sleep(2.2)
        results = payload.get("results") or []
        count += len(results)
        emit({"stage": "fetch-openalex", "page": page, "records": len(results), "total": payload.get("meta", {}).get("count")})
        if not results:
            break
    return count


def fetch_openalex_window_pages(work_dir: Path, windows: list[tuple[str, str]], pages_per_window: int,
                                per_page: int, start_page: int = 501) -> int:
    """按互不重叠的出版日期窗口补充采集 OpenAlex 成果。

    每个日期查询使用 OpenAlex 基本分页最多抓取前 50 页（10,000 条）；多个窗口
    分别写入连续全局页码，保持单域名 ≤1 req/s 的请求间隔，已缓存页自动跳过。
    """
    raw_dir = work_dir / "raw" / "openalex"
    raw_dir.mkdir(parents=True, exist_ok=True)
    base = "https://api.openalex.org/works"
    tasks: list[tuple[str, str, int, int, Path]] = []
    global_page = start_page
    for from_date, to_date in windows:
        for page in range(1, pages_per_window + 1):
            path = raw_dir / f"page-{global_page:03d}.json"
            if not path.exists():
                tasks.append((from_date, to_date, page, global_page, path))
            global_page += 1
    rate_lock = threading.Lock()
    last_start = [0.0]

    def fetch_one(task: tuple[str, str, int, int, Path]) -> int:
        from_date, to_date, page, gp, path = task
        with rate_lock:
            wait = 2.2 - (time.monotonic() - last_start[0])
            if wait > 0:
                time.sleep(wait)
            last_start[0] = time.monotonic()
        params = {
            "per-page": per_page,
            "page": page,
            "select": ",".join(OPENALEX_SELECT),
            "filter": f"type:article,from_publication_date:{from_date},to_publication_date:{to_date}",
            "sort": "publication_date:desc",
        }
        url = base + "?" + urllib.parse.urlencode(params)
        payload = request_json(url)
        tmp_path = path.with_name(path.name + ".tmp")
        tmp_path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
        tmp_path.replace(path)
        results = payload.get("results") or []
        emit({"stage": "fetch-openalex-window", "window": f"{from_date}..{to_date}", "window_page": page,
              "page": gp, "records": len(results), "total": payload.get("meta", {}).get("count")})
        return len(results)

    count = 0
    if tasks:
        with ThreadPoolExecutor(max_workers=2) as pool:
            for fetched in pool.map(fetch_one, tasks):
                count += fetched
    emit({"stage": "fetch-openalex-window-done", "fetched": count, "pending_tasks": len(tasks)})
    return count


def fetch_openalex_year_pages(work_dir: Path, years: list[int], pages_per_year: int, per_page: int,
                               start_page: int = 51) -> int:
    """无 API key 时按出版年份分区使用基本分页，每个分区最多前 50 页（10,000 条）。

    全局请求起点间隔 ≥2.2 秒且最多 2 个并发在途，满足单域名 ≤1 req/s、并发 ≤2。
    """
    raw_dir = work_dir / "raw" / "openalex"
    raw_dir.mkdir(parents=True, exist_ok=True)
    base = "https://api.openalex.org/works"
    rate_lock = threading.Lock()
    last_start = [0.0]

    def fetch_one(task: tuple[int, int, int, Path]) -> int:
        year, page, global_page, path = task
        with rate_lock:
            wait = 2.2 - (time.monotonic() - last_start[0])
            if wait > 0:
                time.sleep(wait)
            last_start[0] = time.monotonic()
        params = {
            "per-page": per_page,
            "page": page,
            "select": ",".join(OPENALEX_SELECT),
            "filter": f"type:article,publication_year:{year}",
            "sort": "publication_date:desc",
        }
        url = base + "?" + urllib.parse.urlencode(params)
        payload = request_json(url)
        path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
        results = payload.get("results") or []
        emit({"stage": "fetch-openalex-year", "year": year, "year_page": page, "page": global_page,
              "records": len(results), "total": payload.get("meta", {}).get("count"), "cached": False})
        return len(results)

    tasks: list[tuple[int, int, int, Path]] = []
    for year_index, year in enumerate(years):
        base_page = start_page + year_index * pages_per_year
        for page in range(1, pages_per_year + 1):
            global_page = base_page + page - 1
            path = raw_dir / f"page-{global_page:03d}.json"
            if not path.exists():
                tasks.append((year, page, global_page, path))
    count = 0
    if tasks:
        with ThreadPoolExecutor(max_workers=2) as pool:
            for fetched in pool.map(fetch_one, tasks):
                count += fetched
    emit({"stage": "fetch-openalex-year-done", "fetched": count, "pending_tasks": len(tasks)})
    return count


def fetch_crossref_pages(work_dir: Path, pages: int, rows: int) -> int:
    raw_dir = work_dir / "raw" / "crossref"
    raw_dir.mkdir(parents=True, exist_ok=True)
    cursor = "*"
    count = 0
    for page in range(1, pages + 1):
        path = raw_dir / f"page-{page:03d}.json"
        if path.exists():
            payload = json.loads(path.read_text(encoding="utf-8"))
        else:
            params = {
                "filter": "type:journal-article,from-pub-date:2025-01-01",
                "rows": rows,
                "cursor": cursor,
                "select": "DOI,title,author,published,container-title,abstract,is-referenced-by-count,type,subject,indexed,URL,publisher",
            }
            url = "https://api.crossref.org/works?" + urllib.parse.urlencode(params)
            payload = request_json(url)
            path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
            time.sleep(2.2)
        message = payload.get("message") or {}
        items = message.get("items") or []
        count += len(items)
        cursor = message.get("next-cursor") or cursor
        emit({"stage": "fetch-crossref", "page": page, "records": len(items), "total": message.get("total-results")})
        if not items or not message.get("next-cursor"):
            break
    return count


def _orcid(value: Any) -> str | None:
    if not isinstance(value, str):
        return None
    candidate = re.sub(r"^https?://orcid\.org/", "", value.strip()).lower()
    return candidate if re.fullmatch(r"\d{4}-\d{4}-\d{4}-\d{3}[\dx]", candidate) else None


def _date_from_parts(parts: Any) -> str | None:
    if not isinstance(parts, list) or not parts or not isinstance(parts[0], list) or not parts[0]:
        return None
    p = parts[0]
    try:
        y = int(p[0])
    except (TypeError, ValueError):
        return None
    if not 1 <= y <= 9999:
        return None
    if len(p) >= 3:
        try:
            return datetime(y, int(p[1]), int(p[2])).date().isoformat()
        except (ValueError, TypeError):
            pass
    if len(p) >= 2:
        try:
            datetime(y, int(p[1]), 1)
            return f"{y:04d}-{int(p[1]):02d}"
        except (ValueError, TypeError):
            pass
    return f"{y:04d}"


def _timestamp(value: str | None, fallback_date: str | None) -> int:
    for raw in (value, fallback_date):
        if not raw:
            continue
        try:
            parsed = datetime.fromisoformat(str(raw).replace("Z", "+00:00"))
            if parsed.tzinfo is None:
                parsed = parsed.replace(tzinfo=timezone.utc)
            epoch = int(parsed.timestamp())
            if epoch >= 1:
                return epoch
        except ValueError:
            continue
    return 1


def map_crossref_item(item: dict[str, Any], fetched_at: str) -> dict[str, Any] | None:
    doi_raw = clean_text(item.get("DOI") or "")
    titles = item.get("title") or []
    title = clean_text(titles[0]) if isinstance(titles, list) and titles else ""
    if not doi_raw or not title:
        return None
    doi = doi_raw.lower()
    authors: list[dict[str, Any]] = []
    for index, person in enumerate((item.get("author") or [])[:500]):
        if not isinstance(person, dict):
            continue
        name = " ".join(part for part in (person.get("given"), person.get("family")) if part) or person.get("name") or ""
        name = clean_text(name)[:255]
        if not name:
            continue
        affiliation = None
        affs = person.get("affiliation")
        if isinstance(affs, list) and affs and isinstance(affs[0], dict):
            affiliation = clean_text(affs[0].get("name") or "")[:255] or None
        authors.append({"name": name, "order": index + 1, "role": "author",
                        "affiliation": affiliation, "orcid": _orcid(person.get("ORCID"))})
    published = _date_from_parts((item.get("published") or {}).get("date-parts"))
    indexed = ((item.get("indexed") or {}).get("date-time") if isinstance(item.get("indexed"), dict) else None)
    containers = item.get("container-title") or []
    venue = clean_text(containers[0]) if isinstance(containers, list) and containers else None
    abstract = clean_text(item.get("abstract") or "") or None
    subject = [clean_text(s) for s in (item.get("subject") or []) if clean_text(s)][:20]
    cited = item.get("is-referenced-by-count")
    payload: dict[str, Any] = {
        "synthetic": False,
        "source_code": "crossref-works",
        "source_url": f"https://doi.org/{doi_raw}",
        "title": title,
        "fetched_at": fetched_at,
        "external_id": doi_raw[:255],
        "source_version": _timestamp(indexed, published),
        "type": "paper",
        "date": published,
        "authors": authors or None,
        "doi": doi_raw,
        "venue": venue[:255] if venue else None,
        "abstract": abstract[:16383] if abstract else None,
        "keywords": subject or None,
        "citationCount": cited if isinstance(cited, int) and cited >= 0 else None,
        "fields": subject or None,
        "details": {"citationSource": "Crossref"},
    }
    return {k: v for k, v in payload.items() if v is not None}


def enrich_openalex_work(work: dict[str, Any], fetched_at: str, aliases: dict[str, dict[str, Any]]) -> dict[str, Any] | None:
    """映射 OpenAlex 作品，并把作者机构显示名登记为机构别名以支持机构特征消歧。"""
    mapped = map_openalex_work(work, "openalex-works", fetched_at)
    if mapped is None:
        return None
    authorships = work.get("authorships") if isinstance(work.get("authorships"), list) else []
    for index, author in enumerate(mapped.get("authors") or []):
        order = author.get("order") or index + 1
        raw_authorship = authorships[order - 1] if 0 <= order - 1 < len(authorships) else None
        if not isinstance(raw_authorship, dict):
            continue
        chosen = None
        country = None
        for inst in raw_authorship.get("institutions") or []:
            if isinstance(inst, dict) and isinstance(inst.get("display_name"), str) and inst["display_name"].strip():
                chosen = clean_text(inst["display_name"])[:255]
                code = inst.get("country_code")
                country = code.upper() if isinstance(code, str) and len(code) == 2 else None
                break
        if chosen:
            author["affiliation"] = chosen
            norm = name_normalize(chosen)
            if norm:
                aliases.setdefault(norm, {"id": identifier("institution", "name", norm), "name": chosen, "country": country})
    return mapped


def collect_openalex_aliases(page_paths: list[Path], fetched_at: str) -> dict[str, dict[str, Any]]:
    """仅收集本分片页面的机构别名，避免每次续跑重扫全部分页。"""
    aliases: dict[str, dict[str, Any]] = {}
    for path in page_paths:
        for work in (json.loads(path.read_text(encoding="utf-8")).get("results") or []):
            mapped = map_openalex_work(work, "openalex-works", fetched_at)
            if mapped:
                enrich_openalex_work(work, fetched_at, aliases)
    return aliases


def build_spec(key: str, aliases: dict[str, list[int]]) -> SourceSpec:
    source = SOURCES[key]
    return SourceSpec(
        source_id=source["etl_source_id"], source_code=source["source_code"],
        attribution=source["attribution"], robots_allowed=True, license=source["license"],
        rate_limit=0.5, approved=True, synthetic=False, taxonomy_version=TAXONOMY,
        institution_aliases=aliases, field_mapping=FIELD_MAPPING, field_keywords=FIELD_KEYWORDS,
    )


def prepare_reference(db: Database, aliases: dict[str, dict[str, Any]]) -> None:
    register_sources(db, [SOURCES["openalex"], SOURCES["crossref"]])
    with db.transaction() as session:
        for code, name in FIELD_NAMES.items():
            if session.one("SELECT id FROM sch_field WHERE code=? AND taxonomy_version=?", (code, TAXONOMY)):
                continue
            if db.mysql:
                session.execute(
                    "INSERT INTO sch_field (id,code,name,taxonomy_version,depth) VALUES (?,?,?,?,?)",
                    (identifier("field", TAXONOMY, code), code, name, TAXONOMY, 1),
                )
            else:
                session.execute(
                    "INSERT INTO sch_field (id,code,name,taxonomy_version) VALUES (?,?,?,?)",
                    (identifier("field", TAXONOMY, code), code, name, TAXONOMY),
                )
        for norm, meta in aliases.items():
            if session.one("SELECT id FROM sch_institution WHERE id=?", (meta["id"],)):
                continue
            if db.mysql:
                session.execute(
                    "INSERT INTO sch_institution (id,name,name_norm,country_code) VALUES (?,?,?,?)",
                    (meta["id"], meta["name"][:255], norm[:255], meta.get("country")),
                )
            else:
                session.execute(
                    "INSERT INTO sch_institution (id,name,name_norm) VALUES (?,?,?)",
                    (meta["id"], meta["name"][:255], norm[:255]),
                )


def merge_pages(db: Database, merger: Merger, key: str, page_paths: list[Path], aliases: dict[str, dict[str, Any]],
                fetched_at: str, shard: str, task: str, stats: dict[str, int]) -> None:
    started = time.monotonic()
    spec = build_spec(key, {norm: [meta["id"]] for norm, meta in aliases.items()})
    raw_records: list[dict[str, Any]] = []
    for path in page_paths:
        payload = json.loads(path.read_text(encoding="utf-8"))
        if key == "openalex":
            works = payload.get("results") or []
            for work in works:
                mapped = enrich_openalex_work(work, fetched_at, aliases)
                if mapped:
                    raw_records.append(mapped)
        else:
            items = (payload.get("message") or {}).get("items") or []
            for item in items:
                mapped = map_crossref_item(item, fetched_at)
                if mapped:
                    raw_records.append(mapped)
    cleaned = clean_batch(raw_records, spec, formal=True)
    receipt = Receipt(
        event_id=f"real-{key}-{shard}", task_id=task, shard_id=shard, trace_id="real-import-20261227",
    )
    result = merger.apply(cleaned.records, receipt)
    stats["raw"] += len(raw_records)
    stats["cleaned"] += len(cleaned.records)
    stats["skipped"] += cleaned.skipped
    stats["created"] += result.created
    stats["updated"] += result.updated
    stats["unchanged"] += result.unchanged
    stats["governance"] += result.governance
    stats["notices"] += result.notices
    emit({"stage": "merge", "source": key, "shard": shard, "raw": len(raw_records),
          "cleaned": len(cleaned.records), "skipped": cleaned.skipped,
          "created": result.created, "updated": result.updated, "unchanged": result.unchanged,
          "governance": result.governance, "notices": result.notices, "replayed": result.replayed,
          "elapsed_s": round(time.monotonic() - started, 1)})


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work-dir", type=Path, default=Path(tempfile.gettempdir()) / "real-import")
    parser.add_argument("--openalex-pages", type=int, default=50)
    parser.add_argument("--openalex-years", default="", help="按出版年份分区补抓的年份，逗号分隔，如 2026,2025")
    parser.add_argument("--openalex-year-pages", type=int, default=50)
    parser.add_argument("--openalex-windows", default="",
                        help="按出版日期窗口补抓，逗号分隔 from:to，如 2025-01-01:2025-04-30,...")
    parser.add_argument("--openalex-window-pages", type=int, default=50)
    parser.add_argument("--openalex-start-page", type=int, default=501)
    parser.add_argument("--crossref-pages", type=int, default=10)
    parser.add_argument("--per-page", type=int, default=200)
    parser.add_argument("--crossref-rows", type=int, default=500)
    parser.add_argument("--shard-pages", type=int, default=5)
    parser.add_argument("--sqlite", type=Path, default=None, help="仅测试：使用隔离 SQLite 夹具而非生产 MySQL")
    parser.add_argument("--fetch-only", action="store_true")
    parser.add_argument("--skip-fetch", action="store_true", help="仅使用已缓存分页执行归并，不发起网络请求")
    parser.add_argument("--max-new-shards", type=int, default=0, help="本次最多处理的新分片数，0 表示不限")
    args = parser.parse_args()

    work_dir = args.work_dir
    work_dir.mkdir(parents=True, exist_ok=True)
    fetched_at = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")

    windows = []
    for item in args.openalex_windows.split(","):
        if item.strip():
            parts = item.strip().split(":")
            if len(parts) != 2 or not parts[0] or not parts[1]:
                raise SystemExit(f"无效的 --openalex-windows 项：{item}")
            windows.append((parts[0], parts[1]))
    years = [int(item) for item in args.openalex_years.split(",") if item.strip()]
    if not args.skip_fetch:
        if windows:
            fetch_openalex_window_pages(work_dir, windows, args.openalex_window_pages, args.per_page,
                                        start_page=args.openalex_start_page)
        elif years:
            fetch_openalex_pages(work_dir, 50, args.per_page)
            fetch_openalex_year_pages(work_dir, years, args.openalex_year_pages, args.per_page, start_page=51)
        else:
            fetch_openalex_pages(work_dir, args.openalex_pages, args.per_page)
    oa_count = sum(len(json.loads(path.read_text(encoding="utf-8")).get("results") or [])
                   for path in openalex_page_paths(work_dir))
    cr_count = (sum(len((json.loads(path.read_text(encoding="utf-8")).get("message") or {}).get("items") or [])
                    for path in sorted((work_dir / "raw" / "crossref").glob("page-*.json")))
                if args.skip_fetch else fetch_crossref_pages(work_dir, args.crossref_pages, args.crossref_rows))
    emit({"stage": "fetched", "openalex_records": oa_count, "crossref_records": cr_count})
    if args.fetch_only:
        return 0

    db = Database(args.sqlite) if args.sqlite else Database.from_env()
    if args.sqlite:
        if args.sqlite.exists():
            args.sqlite.unlink()
        db.initialize_fixture()

    # 先登记来源与领域词典；机构别名按分片惰性登记，支持快速中断续跑。
    prepare_reference(db, {})

    merger = Merger(db, formal=True, publish_real=True, strict_title_block=True)
    stats = {k: 0 for k in ("raw", "cleaned", "skipped", "created", "updated", "unchanged", "governance", "notices")}
    with db.transaction() as session:
        completed_shards = {row["object_id"] for row in session.all(
            "SELECT object_id FROM sys_audit_log WHERE action='etl.receipt' AND object_type='etl_shard'")}

    oa_pages = openalex_page_paths(work_dir)
    processed_new = 0
    limit_reached = False
    for start in range(0, len(oa_pages), args.shard_pages):
        group = oa_pages[start:start + args.shard_pages]
        shard = f"p{start + 1:03d}-p{start + len(group):03d}"
        if digest(["real-openalex-20261227", shard]) in completed_shards:
            emit({"stage": "merge-skip", "source": "openalex", "shard": shard, "reason": "receipt"})
            continue
        shard_aliases = collect_openalex_aliases(group, fetched_at)
        prepare_reference(db, shard_aliases)
        merge_pages(db, merger, "openalex", group, shard_aliases, fetched_at, shard, "real-openalex-20261227", stats)
        processed_new += 1
        if args.max_new_shards and processed_new >= args.max_new_shards:
            limit_reached = True
            break
    if not limit_reached:
        cr_pages = sorted((work_dir / "raw" / "crossref").glob("page-*.json"))
        cr_shard = min(args.shard_pages, 2)
        for start in range(0, len(cr_pages), cr_shard):
            group = cr_pages[start:start + cr_shard]
            shard = f"p{start + 1:03d}-p{start + len(group):03d}"
            if digest(["real-crossref-20261227", shard]) in completed_shards:
                emit({"stage": "merge-skip", "source": "crossref", "shard": shard, "reason": "receipt"})
                continue
            merge_pages(db, merger, "crossref", group, {}, fetched_at, shard, "real-crossref-20261227", stats)
            processed_new += 1
            if args.max_new_shards and processed_new >= args.max_new_shards:
                limit_reached = True
                break
    if limit_reached:
        emit({"stage": "merge-paused", "processed_new_shards": processed_new, "merge": stats})
        return 0

    from bulk.openalex_secondary import collect_pairs
    seed_secondary_fields(db, TAXONOMY)
    pairs, missing_code, invalid_work = collect_pairs(oa_pages)
    secondary_stats = enrich_secondary_fields(db, pairs.items(), source_id=9401,
                                             taxonomy_version=TAXONOMY, batch_size=1000)
    emit({"stage": "secondary-fields", "source_pairs": len(pairs), "missing_code": missing_code,
          "invalid_work": invalid_work, **secondary_stats})

    with db.transaction() as session:
        summary = {
            "total_outputs": int(session.one("SELECT COUNT(*) n FROM out_output")["n"]),
            "public_effective": int(session.one("SELECT COUNT(*) n FROM out_output WHERE is_public=1 AND deleted=0 AND merged_into IS NULL")["n"]),
            "real_outputs": int(session.one("SELECT COUNT(*) n FROM out_output WHERE is_simulated=0")["n"]),
            "real_public_effective": int(session.one("SELECT COUNT(*) n FROM out_output WHERE is_simulated=0 AND is_public=1 AND deleted=0 AND merged_into IS NULL")["n"]),
            "real_by_type": {r["output_type"]: int(r["n"]) for r in session.all(
                "SELECT output_type, COUNT(*) n FROM out_output WHERE is_simulated=0 AND is_public=1 AND deleted=0 AND merged_into IS NULL GROUP BY output_type")},
            "real_by_source": {r["source_name"]: int(r["n"]) for r in session.all(
                "SELECT c.name AS source_name, COUNT(DISTINCT o.id) n FROM out_output o JOIN out_output_source os ON os.output_id=o.id "
                "JOIN out_source_ref r ON r.id=os.source_ref_id JOIN col_source c ON c.id=r.source_id "
                "WHERE o.is_simulated=0 AND o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL GROUP BY c.name")},
            "real_scholars": int(session.one("SELECT COUNT(*) n FROM sch_scholar s WHERE EXISTS (SELECT 1 FROM out_output_author a JOIN out_output o ON o.id=a.output_id WHERE a.scholar_id=s.id AND o.is_simulated=0)")["n"]),
            "real_institutions": int(session.one("SELECT COUNT(*) n FROM sch_scholar_institution")["n"]),
            "institutions_total": int(session.one("SELECT COUNT(*) n FROM sch_institution")["n"]),
            "real_by_field": {r["code"]: int(r["n"]) for r in session.all(
                "SELECT f.code, COUNT(*) n FROM out_output_field b JOIN sch_field f ON f.id=b.field_id "
                "JOIN out_output o ON o.id=b.output_id WHERE o.is_simulated=0 AND o.is_public=1 AND o.deleted=0 AND o.merged_into IS NULL "
                "GROUP BY f.code")},
        }
    report = {"fetched_at": fetched_at, "openalex_records": oa_count, "crossref_records": cr_count,
              "merge": stats, "secondary_fields": secondary_stats, "summary": summary,
              "institutions": summary["institutions_total"]}
    (work_dir / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    emit({"stage": "done", "summary": summary, "merge": stats})
    return 0


if __name__ == "__main__":
    sys.exit(main())