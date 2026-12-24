"""合规来源登记：把注册表元数据写入 col_source 并保留许可、授权与速率依据。"""
import json
import re
from datetime import datetime, timezone
from typing import Any, Mapping

from etl.merge import Conflict
from etl.merge.database import Database, Session

SYNTHETIC_DOMAIN = re.compile(r"^[a-z0-9.-]+\.invalid$")
PUBLIC_DOMAIN = re.compile(r"^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$")
RELATIVE_MOCK_REF = re.compile(r"^(?!/)(?!.*://)(?!.*(?:^|/)\.\.(?:/|$)).+$")


def _utc_now() -> str:
    return datetime.now(timezone.utc).replace(tzinfo=None).isoformat(sep=" ", timespec="microseconds")


def validate_registration(source: Mapping[str, Any]) -> tuple[list[str], float, float, int]:
    """校验 robots/许可/速率/许可状态，返回原因、生效间隔、入库 QPS 与并发。

    与 COLL-001 保持一致：任一红线命中或关键字段缺失即拒绝登记，
    这里只校验元数据，不触发网络探测。
    """
    reasons: list[str] = []
    raw_source_id = source.get("etl_source_id", source.get("source_id"))
    try:
        source_id = int(raw_source_id)
    except (TypeError, ValueError):
        source_id = 0
    if isinstance(raw_source_id, bool) or raw_source_id is None or source_id <= 0:
        reasons.append("source_id 必须为正整数")
    if not str(source.get("source_name") or source.get("name") or "").strip():
        reasons.append("缺少来源名称")
    if not str(source.get("config_version") or "").strip():
        reasons.append("缺少 config_version")
    if source.get("robots_allowed") is not True:
        reasons.append("robots_allowed 必须明确允许")
    license_name = str(source.get("license") or "").strip()
    if not license_name:
        reasons.append("缺少 license")
    if source.get("paid") or source.get("requires_login") or source.get("requires_captcha"):
        reasons.append("收费/登录/验证码红线")
    if source.get("permission_status") != "approved" or source.get("status") != "active":
        reasons.append("来源未准入或未启用")
    synthetic = source.get("synthetic")
    domain = str(source.get("domain") or "")
    mock_ref = str(source.get("mock_data_ref") or "")
    if synthetic is True:
        if source.get("access_method") != "synthetic":
            reasons.append("合成来源 access_method 必须为 synthetic")
        if not SYNTHETIC_DOMAIN.fullmatch(domain):
            reasons.append("合成来源域名必须为 .invalid")
        if "synthetic" not in mock_ref.lower():
            reasons.append("合成来源 mock_data_ref 必须明确标识 synthetic")
    elif synthetic is False:
        if source.get("access_method") != "http_json":
            reasons.append("真实来源 access_method 必须为 http_json")
        if domain.endswith(".invalid") or not PUBLIC_DOMAIN.fullmatch(domain):
            reasons.append("真实来源域名必须为合法公网域名")
        if not RELATIVE_MOCK_REF.fullmatch(mock_ref):
            reasons.append("真实来源 mock_data_ref 必须为仓库相对路径")
    else:
        reasons.append("来源必须明确 synthetic 布尔标记")

    rate = source.get("rate_limit")
    configured_interval: float | None = None
    concurrency = 2
    stored_qps: float | None = None
    if isinstance(rate, Mapping):
        interval = rate.get("request_interval_seconds")
        if interval is not None:
            try:
                configured_interval = float(interval)
            except (TypeError, ValueError):
                reasons.append("rate_limit.request_interval_seconds 非法")
            else:
                if configured_interval < 0 or configured_interval != configured_interval:
                    reasons.append("rate_limit.request_interval_seconds 非法")
        try:
            concurrency = int(rate.get("concurrency", 2))
        except (TypeError, ValueError):
            reasons.append("rate_limit.concurrency 非法")
            concurrency = 2
        if concurrency < 1 or concurrency > 2:
            reasons.append("rate_limit.concurrency 必须为 1..2")
    elif isinstance(rate, (int, float)) and not isinstance(rate, bool):
        stored_qps = float(rate)
        if not (0 < stored_qps <= 1):
            reasons.append("rate_limit 必须满足 0 < qps <= 1")
    else:
        reasons.append("缺少 rate_limit")

    crawl_delay = source.get("crawl_delay")
    try:
        crawl_value = float(crawl_delay) if crawl_delay is not None else 0.0
    except (TypeError, ValueError):
        reasons.append("crawl_delay 非法")
        crawl_value = 0.0
    if crawl_value < 0:
        reasons.append("crawl_delay 非法")
    interval = max(2.0, 10.0 if configured_interval is None else configured_interval, crawl_value)
    if interval < 2:
        reasons.append("请求间隔不得低于 2 秒硬下限")
    if stored_qps is None:
        stored_qps = min(1.0, 1.0 / interval)
    if not (0 < stored_qps <= 1):
        reasons.append("入库 rate_limit 必须满足 0 < qps <= 1")
    return reasons, interval, stored_qps, concurrency


def register_source(db: Session, source: Mapping[str, Any], *, validated_at: str | None = None) -> dict[str, Any]:
    """在调用方事务内幂等写入一条来源登记；无效登记抛 ValueError 并回滚。"""
    reasons, interval, stored_qps, concurrency = validate_registration(source)
    if reasons:
        raise ValueError("来源登记不合法：" + "；".join(reasons))
    source_id = int(source.get("etl_source_id", source["source_id"]))
    name = str(source.get("source_name") or source.get("name") or "").strip()
    config_version = str(source["config_version"]).strip()
    reasons_text = json.dumps(reasons, ensure_ascii=False)
    existing = db.one("SELECT * FROM col_source WHERE id=?", (source_id,))
    if existing and existing.get("config_version") not in (None, "", config_version):
        raise Conflict("来源配置版本不可原地覆盖")
    timestamp = validated_at or _utc_now()
    values = (
        name, int(source["robots_allowed"] is True), str(source["license"]).strip(), stored_qps,
        config_version, str(source.get("status") or "active"), str(source.get("permission_status") or "pending"),
        reasons_text, timestamp,
    )
    if existing:
        db.execute(
            "UPDATE col_source SET name=?,robots_allowed=?,license=?,rate_limit=?,config_version=?,"
            "status=?,permission_status=?,validation_reasons=?,validated_at=? WHERE id=?",
            (*values, source_id),
        )
    else:
        db.execute(
            "INSERT INTO col_source (name,robots_allowed,license,rate_limit,config_version,status,"
            "permission_status,validation_reasons,validated_at,id) VALUES (?,?,?,?,?,?,?,?,?,?)",
            (*values, source_id),
        )
    return {
        "source_id": source_id,
        "source_code": str(source.get("source_code") or name),
        "source_name": name,
        "source_type": source.get("source_type"),
        "domain": source.get("domain"),
        "access_method": source.get("access_method"),
        "attribution": source.get("attribution"),
        "mock_data_ref": source.get("mock_data_ref"),
        "synthetic": source.get("synthetic") is True,
        "robots_allowed": source.get("robots_allowed") is True,
        "license": str(source["license"]).strip(),
        "rate_limit": {
            "stored_qps": stored_qps,
            "effective_interval_seconds": interval,
            "concurrency": concurrency,
            "crawl_delay": float(source.get("crawl_delay") or 0),
        },
        "config_version": config_version,
        "status": source.get("status"),
        "permission_status": source.get("permission_status"),
        "validation_reasons": reasons,
        "validated_at": timestamp,
    }


def register_sources(database: Database, sources: list[Mapping[str, Any]], *, validated_at: str | None = None) -> list[dict[str, Any]]:
    """登记一批来源；每批单事务，清单重复 source_id 直接拒绝。"""
    ids = [source.get("etl_source_id", source.get("source_id")) for source in sources]
    if len(set(ids)) != len(ids):
        raise ValueError("来源登记 source_id 重复")
    timestamp = validated_at or _utc_now()
    with database.transaction() as db:
        return [register_source(db, source, validated_at=timestamp) for source in sources]
