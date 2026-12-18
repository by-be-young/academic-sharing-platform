"""事务内候选缓存；仅排除按原 compare 必为 new 的记录，不改变阈值。"""
import json
from collections import Counter, defaultdict
from typing import Iterator

from etl.config import Policy
from etl.dedup import exact_key
from etl.models import CleanedRecord
from etl.merge.database import Session


def possible(left: CleanedRecord, right: CleanedRecord, policy: Policy) -> bool:
    """字符多重集给出 Jaro-Winkler 上界；低于人工阈值才安全跳过。"""
    if left.output_type != right.output_type:
        return False
    if any(getattr(left, field) and getattr(left, field) == getattr(right, field) for field in ('doi_norm', 'patent_no')):
        return True
    if exact_key(left) is not None and exact_key(left) == exact_key(right):
        return True
    if not left.title_norm or not right.title_norm:
        return True
    return title_possible(left.title_norm, right.title_norm, policy.fuzzy_review)


def title_possible(left: str, right: str, threshold: float) -> bool:
    a, b = Counter(left), Counter(right)
    matches = sum(min(count, b.get(char, 0)) for char, count in a.items())
    if not matches:
        return False
    # 真正的窗口匹配数不超过共有字符数，换位数至少 0，前缀奖励最多 0.4。
    upper = (matches / len(left) + matches / len(right) + 1) / 3
    return upper + 0.4 * (1 - upper) + 1e-12 >= threshold


class Candidates:
    """在 merge 锁内加载一次归一证据，新写事实立即加入同一事务缓存。"""
    def __init__(self, db: Session):
        self.records: dict[int, list[CleanedRecord]] = {}
        self.by_type: dict[str, set[int]] = defaultdict(set)
        self.by_year: dict[tuple[str, int | None], set[int]] = defaultdict(set)
        self.strong: dict[str, set[int]] = defaultdict(set)
        self.missing_title: dict[str, set[int]] = defaultdict(set)
        snapshots = db.all("SELECT object_id,after_value FROM sys_audit_log WHERE action='etl.merge' AND object_type='output' ORDER BY created_at,id")
        latest = {int(row['object_id']): row['after_value'] for row in snapshots}
        for row in db.all("SELECT id FROM out_output WHERE deleted=0 AND merged_into IS NULL"):
            saved = latest.get(row['id'])
            if saved is None:
                raise ValueError('事实缺少 ETL 归一快照，需回源建基线')
            saved = json.loads(saved) if isinstance(saved, str) else saved
            self.put(row['id'], [CleanedRecord.model_validate(raw) for raw in saved['records']])

    def put(self, output_id: int, records: list[CleanedRecord]) -> None:
        self.records[output_id] = records
        for record in records:
            self.by_type[record.output_type].add(output_id)
            self.by_year[record.output_type, record.related_year].add(output_id)
            if record.doi_norm or record.patent_no:
                self.strong[record.output_type].add(output_id)
            if not record.title_norm:
                self.missing_title[record.output_type].add(output_id)

    def find(self, record: CleanedRecord, policy: Policy) -> Iterator[tuple[int, CleanedRecord]]:
        kind, year = record.output_type, record.related_year
        if year is None or not record.title_norm:
            ids = self.by_type[kind].copy()
        else:
            ids = self.by_year[kind, None].copy()
            for candidate_year in range(year - policy.year_gap, year + policy.year_gap + 1):
                ids.update(self.by_year[kind, candidate_year])
            # 强标识冲突按既有 compare 在年份判断前送审，必须保留跨年候选。
            if record.doi_norm or record.patent_no:
                ids.update(self.strong[kind])
            ids.update(self.missing_title[kind])
        for output_id in sorted(ids):
            for saved in self.records[output_id]:
                if possible(record, saved, policy):
                    yield output_id, saved
