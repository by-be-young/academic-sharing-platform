"""OpenAlex Works 公开元数据只读适配器。

只请求 https://<注册域名>/works（默认 api.openalex.org），运行前检查 robots.txt
并失败关闭；只映射公开元数据白名单字段，不保存全文、原始响应或个人敏感信息。
游标分页使用 OpenAlex cursor，增量通过免费公开 API 支持的 from_publication_date
过滤（不调用付费 daily sync 过滤），source_version 取自 updated_date 的 UTC
秒级时间戳，保证同来源同版本幂等与内容变更可追踪。
"""
import json
import re
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any, Callable, Mapping, Protocol
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen
from urllib.robotparser import RobotFileParser

from pydantic import ValidationError

from collector.sources.errors import FetchFailure
from collector.sources.real import OpenAlexConfig, RealPage, RealRecord
from etl.clean import PRIVACY, text as clean_text

WORK_ID = re.compile(r"^W\d{1,20}$")
ORCID = re.compile(r"^\d{4}-\d{4}-\d{4}-\d{3}[\dX]$")
SHARD = re.compile(r"^page-(\d+)$")


@dataclass(frozen=True)
class HttpResponse:
    """传输层最小响应对象，便于离线测试注入替身。"""

    status: int
    headers: Mapping[str, str]
    body: bytes
    url: str


class HttpTransport(Protocol):
    """只读 HTTP 传输协议；真实实现仅允许 GET。"""

    def request(self, method: str, url: str, headers: Mapping[str, str], timeout: float) -> HttpResponse:
        ...


class UrllibTransport:
    """标准库 urllib 只读传输实现，不引入额外依赖。"""

    def __init__(self, max_bytes: int = 5_000_000):
        self.max_bytes = max_bytes

    def request(self, method: str, url: str, headers: Mapping[str, str], timeout: float) -> HttpResponse:
        if method != "GET":
            raise ValueError("公开元数据采集仅允许 GET")
        request = Request(url, method="GET", headers=dict(headers))
        try:
            with urlopen(request, timeout=timeout) as response:
                body = response.read(self.max_bytes + 1)
                normalized = {key.lower(): value for key, value in response.headers.items()}
                return HttpResponse(int(response.status), normalized, body, response.geturl())
        except HTTPError as error:
            try:
                body = error.read(self.max_bytes + 1)
            except Exception:  # 错误响应体读取失败不影响状态码判定。
                body = b""
            normalized = {key.lower(): value for key, value in (error.headers.items() if error.headers else [])}
            return HttpResponse(int(error.code), normalized, body, error.geturl() or url)
        except (URLError, TimeoutError, OSError) as error:
            raise FetchFailure("OPENALEX_NETWORK_ERROR", retryable=True, detail=type(error).__name__) from None


def _public_text(value: Any, limit: int | None = None) -> str | None:
    """清洗字符串并在命中隐私模式时整项丢弃，快照不保留敏感值。"""
    if not isinstance(value, str):
        return None
    cleaned = clean_text(value)
    if not cleaned or PRIVACY.search(cleaned):
        return None
    return cleaned[:limit] if limit is not None else cleaned


def _openalex_identity(work: Mapping[str, Any]) -> tuple[str, str] | None:
    raw = work.get("id")
    if not isinstance(raw, str):
        return None
    parsed = urlsplit(raw)
    host = (parsed.hostname or "").lower()
    identifier = parsed.path.lstrip("/")
    if parsed.scheme != "https" or host != "openalex.org" or not WORK_ID.fullmatch(identifier):
        return None
    return identifier, f"https://openalex.org/{identifier}"


def _source_version(work: Mapping[str, Any]) -> int | None:
    """从 updated_date（回退 created_date）取 UTC 秒级来源版本。"""
    for key in ("updated_date", "created_date"):
        raw = work.get(key)
        if not isinstance(raw, str) or not raw.strip():
            continue
        value = raw.strip().replace("Z", "+00:00")
        try:
            parsed = datetime.fromisoformat(value)
        except ValueError:
            continue
        if parsed.tzinfo is None:
            parsed = parsed.replace(tzinfo=timezone.utc)
        epoch = int(parsed.timestamp())
        if epoch >= 1:
            return epoch
    return None


def _publication_date(work: Mapping[str, Any]) -> str | None:
    """按 OpenAlex publication_date_precision 保留来源实际精度，避免拔高日期精度。"""
    precision = work.get("publication_date_precision")
    published = work.get("publication_date")
    year = work.get("publication_year")
    valid_year = year if isinstance(year, int) and not isinstance(year, bool) and 1 <= year <= 9999 else None
    if isinstance(published, str):
        value = published.strip()
        if precision == "day" and re.fullmatch(r"\d{4}-\d{2}-\d{2}", value):
            return value
        if precision == "month" and re.fullmatch(r"\d{4}-\d{2}(?:-\d{2})?", value):
            return value[:7]
        if precision == "year":
            if valid_year is not None:
                return f"{valid_year:04d}"
            if re.fullmatch(r"\d{4}", value):
                return value
    if valid_year is not None:
        return f"{valid_year:04d}"
    return None


def _authors(work: Mapping[str, Any]) -> list[dict[str, Any]]:
    raw_items = work.get("authorships")
    if not isinstance(raw_items, list):
        return []
    authors: list[dict[str, Any]] = []
    for index, item in enumerate(raw_items[:500]):
        if not isinstance(item, dict):
            continue
        author = item.get("author") if isinstance(item.get("author"), dict) else {}
        name = _public_text(author.get("display_name") or item.get("raw_author_name"), 255)
        if not name:
            continue
        affiliation: str | None = None
        raw_affiliations = item.get("raw_affiliation_strings")
        if isinstance(raw_affiliations, list):
            for candidate in raw_affiliations[:3]:
                affiliation = _public_text(candidate, 255)
                if affiliation:
                    break
        if not affiliation:
            institutions = item.get("institutions")
            if isinstance(institutions, list):
                for institution in institutions[:3]:
                    if isinstance(institution, dict):
                        affiliation = _public_text(institution.get("display_name"), 255)
                        if affiliation:
                            break
        raw_orcid = author.get("orcid")
        orcid = None
        if isinstance(raw_orcid, str):
            candidate = re.sub(r"^https?://orcid\.org/", "", raw_orcid.strip())
            orcid = candidate if ORCID.fullmatch(candidate) else None
        authors.append({
            "name": name,
            "order": index + 1,
            "role": "author",
            "affiliation": affiliation,
            "orcid": orcid,
        })
    return authors


def _abstract_text(inverted: Any) -> str | None:
    """从 OpenAlex abstract_inverted_index 重建公开摘要纯文本。"""
    if not isinstance(inverted, dict) or not inverted:
        return None
    positions: dict[int, str] = {}
    for word, locations in inverted.items():
        if not isinstance(word, str) or not isinstance(locations, list):
            continue
        safe_word = _public_text(word, 128)
        if not safe_word:
            continue
        for position in locations:
            if isinstance(position, int) and not isinstance(position, bool) and 0 <= position < 50000:
                positions[position] = safe_word
    if not positions:
        return None
    return " ".join(positions[index] for index in sorted(positions))


def _keywords(work: Mapping[str, Any]) -> list[str] | None:
    raw_keywords = work.get("keywords")
    if not isinstance(raw_keywords, list):
        return None
    keywords: list[str] = []
    for item in raw_keywords[:50]:
        value = item.get("display_name") if isinstance(item, dict) else item
        cleaned = _public_text(value, 128)
        if cleaned and cleaned not in keywords:
            keywords.append(cleaned)
    return keywords or None


def _topic_fields(work: Mapping[str, Any]) -> list[str] | None:
    """取主主题 domain 作为一级领域标签，缺失时回退首个 topic 的 domain。"""
    primary = work.get("primary_topic")
    topics = work.get("topics")
    candidates: list[Any] = []
    if isinstance(primary, dict):
        candidates.append(primary)
    if isinstance(topics, list) and topics and isinstance(topics[0], dict):
        candidates.append(topics[0])
    for topic in candidates:
        domain = topic.get("domain")
        if isinstance(domain, dict):
            label = _public_text(domain.get("display_name"), 128)
            if label:
                return [label]
    return None


def _details(work: Mapping[str, Any]) -> dict[str, str] | None:
    biblio = work.get("biblio") if isinstance(work.get("biblio"), dict) else {}

    def biblio_value(key: str) -> str | None:
        value = biblio.get(key)
        if isinstance(value, bool) or not isinstance(value, (str, int)):
            return None
        return _public_text(str(value), 64)

    first_page = biblio_value("first_page")
    last_page = biblio_value("last_page")
    if first_page and last_page and first_page != last_page:
        pages = f"{first_page}-{last_page}"
    else:
        pages = first_page or last_page
    values = {
        "volume": biblio_value("volume"),
        "issue": biblio_value("issue"),
        "pages": pages,
        "citationSource": "OpenAlex",
    }
    cleaned = {key: value for key, value in values.items() if value}
    return cleaned or None


def map_openalex_work(work: Mapping[str, Any], source_code: str, fetched_at: str) -> dict[str, Any] | None:
    """把单条 OpenAlex work 映射为清洗输入白名单字段；缺关键标识返回 None。"""
    identity = _openalex_identity(work)
    version = _source_version(work)
    title = _public_text(work.get("display_name") or work.get("title"))
    if identity is None or version is None or not title:
        return None
    external_id, source_url = identity
    primary_location = work.get("primary_location")
    venue = None
    if isinstance(primary_location, dict):
        location_source = primary_location.get("source")
        if isinstance(location_source, dict):
            venue = _public_text(location_source.get("display_name"), 255)
    cited = work.get("cited_by_count")
    citation_count = cited if isinstance(cited, int) and not isinstance(cited, bool) and cited >= 0 else None
    payload: dict[str, Any] = {
        "synthetic": False,
        "source_code": source_code,
        "source_url": source_url,
        "title": title,
        "fetched_at": fetched_at,
        "external_id": external_id,
        "source_version": version,
        "type": "paper",
        "date": _publication_date(work),
        "authors": _authors(work) or None,
        "doi": _public_text(work.get("doi"), 512),
        "venue": venue,
        "abstract": _abstract_text(work.get("abstract_inverted_index")),
        "keywords": _keywords(work),
        "citationCount": citation_count,
        "fields": _topic_fields(work),
        "details": _details(work),
    }
    return {key: value for key, value in payload.items() if value is not None}


class OpenAlexSource:
    """OpenAlex 分页抓取器：preflight 校验 robots 后按游标顺序取页。"""

    def __init__(self, config: OpenAlexConfig, *, transport: HttpTransport | None = None,
                 clock: Callable[[], float] = time.time, phase_filter: str | None = None,
                 initial_cursors: Mapping[str, str | None] | None = None):
        self.config = config
        self.transport = transport or UrllibTransport(config.api.max_response_bytes)
        self.clock = clock
        self.phase_filter = phase_filter
        self._robots_checked = False
        self._robots_info: dict[str, Any] = {}
        self._resolved_cursors: dict[str, str | None] = dict(initial_cursors or {})
        self._pending_cursors: dict[int, str | None] = {}

    def _now_iso(self) -> str:
        return datetime.fromtimestamp(self.clock(), timezone.utc).isoformat().replace("+00:00", "Z")

    def _page_index(self, shard_id: str) -> int:
        match = SHARD.fullmatch(shard_id)
        if match is None:
            raise FetchFailure("OPENALEX_INVALID_SHARD", retryable=False, detail=shard_id)
        index = int(match.group(1))
        if index < 1:
            raise FetchFailure("OPENALEX_INVALID_SHARD", retryable=False, detail=shard_id)
        return index

    def _validate_url(self, url: str) -> None:
        parsed = urlsplit(url)
        host = (parsed.hostname or "").lower()
        if (parsed.scheme != "https" or host != self.config.source.domain.lower()
                or parsed.username or parsed.password or parsed.port not in (None, 443)):
            raise FetchFailure("OPENALEX_URL_NOT_ALLOWED", retryable=False)

    def work_url(self, cursor: str) -> str:
        params: list[tuple[str, str]] = [
            ("per-page", str(self.config.api.per_page)),
            ("select", ",".join(self.config.api.select)),
        ]
        filters = [part for part in (self.config.api.base_filter, self.phase_filter) if part]
        if filters:
            params.append(("filter", ",".join(filters)))
        params.append(("cursor", cursor))
        url = f"{self.config.api.base_url.rstrip('/')}{self.config.api.path}?{urlencode(params)}"
        self._validate_url(url)
        return url

    def _request(self, url: str, accept: str, prefix: str) -> HttpResponse:
        self._validate_url(url)
        headers = {"User-Agent": self.config.api.user_agent, "Accept": accept}
        try:
            response = self.transport.request("GET", url, headers, self.config.api.request_timeout_seconds)
        except FetchFailure:
            raise
        except (TimeoutError, OSError) as error:
            raise FetchFailure(f"{prefix}_NETWORK_ERROR", retryable=True, detail=type(error).__name__) from None
        final = urlsplit(response.url or url)
        if final.scheme != "https" or (final.hostname or "").lower() != self.config.source.domain.lower():
            raise FetchFailure(f"{prefix}_HOST_MISMATCH", retryable=False)
        if response.status in (408, 425, 429) or 500 <= response.status <= 599:
            raise FetchFailure(f"{prefix}_HTTP_{response.status}", retryable=True)
        if response.status != 200:
            raise FetchFailure(f"{prefix}_HTTP_{response.status}", retryable=False)
        if len(response.body) > self.config.api.max_response_bytes:
            raise FetchFailure(f"{prefix}_RESPONSE_TOO_LARGE", retryable=False)
        return response

    def preflight(self) -> dict[str, Any]:
        """抓取前检查 robots.txt 与爬取延迟；任何失败均不进入抓取。"""
        works_url = self.work_url("*")
        robots_url = f"{self.config.api.base_url.rstrip('/')}/robots.txt"
        response = self._request(robots_url, "text/plain", "ROBOTS")
        body = response.body.decode("utf-8", errors="replace")
        parser = RobotFileParser()
        parser.set_url(robots_url)
        parser.parse(body.splitlines())
        if not parser.can_fetch(self.config.api.user_agent, works_url):
            raise FetchFailure("ROBOTS_DISALLOWED", retryable=False)
        delay = parser.crawl_delay(self.config.api.user_agent)
        delay_seconds = float(delay) if delay is not None else 0.0
        effective = self.config.source.effective_interval()
        if delay_seconds > effective:
            raise FetchFailure("ROBOTS_CRAWL_DELAY_EXCEEDS_CONFIG", retryable=False,
                               detail=f"robots={delay_seconds} config={effective}")
        self._robots_checked = True
        self._robots_info = {
            "robots_url": robots_url,
            "allowed": True,
            "crawl_delay_seconds": delay_seconds,
            "effective_interval_seconds": effective,
        }
        return dict(self._robots_info)

    def _checkpoint(self, cursor: str | None, next_cursor: str | None, count: int | None,
                    page: int, exhausted: bool, records: list[RealRecord]) -> str:
        state = {
            "api": "openalex",
            "request_cursor": cursor,
            "next_cursor": next_cursor,
            "count": count,
            "page": page,
            "exhausted": exhausted,
            "last_external_id": records[-1].external_id if records else None,
        }
        return json.dumps(state, ensure_ascii=False, sort_keys=True, separators=(",", ":"))

    def fetch(self, shard_id: str, failures: int) -> RealPage:
        if not self._robots_checked:
            raise FetchFailure("ROBOTS_NOT_CHECKED", retryable=False)
        index = self._page_index(shard_id)
        if shard_id in self._resolved_cursors:
            cursor = self._resolved_cursors[shard_id]
        elif index == 1:
            cursor = "*"
            self._resolved_cursors[shard_id] = cursor
        elif index in self._pending_cursors:
            cursor = self._pending_cursors[index]
            self._resolved_cursors[shard_id] = cursor
        else:
            raise FetchFailure("OPENALEX_CURSOR_UNAVAILABLE", retryable=False, detail=shard_id)
        if not cursor:
            checkpoint = self._checkpoint(None, None, None, index, True, [])
            return RealPage(records=[], failed=0, checkpoint=checkpoint, synthetic=False)
        url = self.work_url(cursor)
        response = self._request(url, "application/json", "OPENALEX")
        try:
            payload = json.loads(response.body.decode("utf-8"))
        except (UnicodeDecodeError, ValueError):
            raise FetchFailure("OPENALEX_INVALID_JSON", retryable=False) from None
        if not isinstance(payload, dict):
            raise FetchFailure("OPENALEX_BAD_PAYLOAD", retryable=False)
        results = payload.get("results")
        meta = payload.get("meta")
        if not isinstance(results, list) or not isinstance(meta, dict):
            raise FetchFailure("OPENALEX_BAD_PAYLOAD", retryable=False)
        next_cursor = meta.get("next_cursor")
        if next_cursor is not None and not isinstance(next_cursor, str):
            raise FetchFailure("OPENALEX_BAD_PAYLOAD", retryable=False)
        if next_cursor and next_cursor == cursor:
            raise FetchFailure("OPENALEX_CURSOR_LOOP", retryable=False)
        raw_count = meta.get("count")
        count = raw_count if isinstance(raw_count, int) and not isinstance(raw_count, bool) else None
        fetched_at = self._now_iso()
        records: list[RealRecord] = []
        failed = 0
        for work in results:
            if not isinstance(work, dict):
                failed += 1
                continue
            mapped = map_openalex_work(work, self.config.source.source_code, fetched_at)
            if mapped is None:
                failed += 1
                continue
            try:
                records.append(RealRecord.model_validate(mapped))
            except ValidationError:
                failed += 1
        exhausted = (not results) or not next_cursor
        next_value = None if exhausted else next_cursor
        self._pending_cursors[index + 1] = next_value
        checkpoint = self._checkpoint(cursor, next_value, count, index, exhausted, records)
        return RealPage(records=records, failed=failed, checkpoint=checkpoint, synthetic=False)

    @property
    def robots_info(self) -> dict[str, Any]:
        return dict(self._robots_info)
