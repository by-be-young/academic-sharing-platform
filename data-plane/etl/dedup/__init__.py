"""ETL-002 确定性去重与候选对决策；小样本入口不承担百万级召回。"""
import hashlib
import json
from typing import Any

from etl.config import Policy
from etl.models import CleanedRecord, Decision


def digest(value: Any) -> str:
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False).encode("utf-8")).hexdigest()


def exact_key(record: CleanedRecord) -> str | None:
    """按 DOI→公开号→标题+年份+第一作者降级；不完整组合不自动去重。"""
    if record.doi_norm:
        return digest([record.output_type, "doi", record.doi_norm])
    if record.patent_no:
        return digest([record.output_type, "patent", record.patent_no])
    first = next((a.name_norm for a in record.authors if a.author_order == 1), None)
    if record.title_norm and record.related_year and first:
        return digest([record.output_type, "title", record.title_norm, record.related_year, first])
    return None


def content_fingerprint(record: CleanedRecord, policy: Policy) -> str:
    """ETL-003 R2：固定版本字段，显式 null；作者位次保留，集合排序。"""
    data = record.model_dump(mode="json")
    data["authors"] = sorted([
        {k: a[k] for k in ("name_norm", "author_order", "author_role", "raw_affiliation", "institution_ids", "orcid")}
        for a in data["authors"]
    ], key=lambda a: (a["author_order"] is None, a["author_order"] or 0, a["name_norm"]))
    for a in data["authors"]:
        a["institution_ids"] = sorted(a["institution_ids"])
    data["fields"] = sorted(data["fields"])
    if data["keywords"] is not None:
        data["keywords"] = sorted(data["keywords"])
    forbidden = {"fetched_at", "source_url", "source_version", "warnings", "snapshot_key", "external_id"}
    if forbidden.intersection(policy.fingerprint_fields):
        raise ValueError("运行时字段禁止参与内容指纹")
    return digest([policy.fingerprint_version, [(k, data[k]) for k in policy.fingerprint_fields]])


def jaro_winkler(left: str, right: str) -> float:
    """Jaro-Winkler 标准匹配窗口与最多四字符前缀；无近似替代算法。

    用字符位置位掩码在同一次扫描内定位窗口内首个未占用字符，与逐位扫描语义等价，
    仅降低批量真实数据去重的时间复杂度常数。
    """
    if left == right:
        return 1.0
    if not left or not right:
        return 0.0
    left_len, right_len = len(left), len(right)
    window = max(0, max(left_len, right_len) // 2 - 1)
    masks: dict[str, int] = {}
    for j, c in enumerate(right):
        masks[c] = masks.get(c, 0) | (1 << j)
    occupied = 0
    matched_left: list[str] = []
    for i, c in enumerate(left):
        available = masks.get(c, 0) & ~occupied
        if not available:
            continue
        lo = max(0, i - window)
        hi = min(right_len, i + window + 1)
        if lo or hi < right_len:
            available &= ((1 << hi) - 1) ^ ((1 << lo) - 1)
        if not available:
            continue
        bit = available & -available
        occupied |= bit
        matched_left.append(c)
    matches = len(matched_left)
    if not matches:
        return 0.0
    matched_right: list[str] = []
    pending = occupied
    while pending:
        bit = pending & -pending
        matched_right.append(right[bit.bit_length() - 1])
        pending ^= bit
    transpositions = sum(a != b for a, b in zip(matched_left, matched_right)) / 2
    score = (matches / left_len + matches / right_len + (matches - transpositions) / matches) / 3
    prefix = 0
    for x, y in zip(left[:4], right[:4]):
        if x != y:
            break
        prefix += 1
    return score + prefix * 0.1 * (1 - score) if score > 0.7 else score


def compare(left: CleanedRecord, right: CleanedRecord, policy: Policy) -> Decision:
    """对已召回候选判定；标识冲突优先送人工，禁止标题覆盖强标识。"""
    if left.output_type != right.output_type:
        return Decision(action="new", reason="different_type")
    for field in ("doi_norm", "patent_no"):
        a, b = getattr(left, field), getattr(right, field)
        if a and b:
            if a == b:
                return Decision(action="match", score=1, reason="exact_identifier")
            similar = jaro_winkler(left.title_norm, right.title_norm) >= policy.fuzzy_review
            return Decision(action="review" if similar else "new", reason="identifier_conflict")
    key = exact_key(left)
    if key is not None and key == exact_key(right):
        return Decision(action="match", score=1, reason="exact_title_year_author")
    if not left.title_norm or not right.title_norm:
        return Decision(action="review", reason="missing_identity")
    score = jaro_winkler(left.title_norm, right.title_norm)
    if left.related_year is None or right.related_year is None:
        return Decision(action="review" if score >= policy.fuzzy_review else "new", score=score, reason="missing_year")
    if abs(left.related_year - right.related_year) > policy.year_gap:
        return Decision(action="new", score=score, reason="year_gap")
    return Decision(action="match" if score >= policy.fuzzy_match else "review" if score >= policy.fuzzy_review else "new",
                    score=score, reason="title_similarity")
