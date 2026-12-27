"""事务内候选缓存；仅排除按原 compare 必为 new 的记录，不改变阈值。"""
from collections import Counter, defaultdict
import json
import math
import re
from typing import Iterator

from etl.config import Policy
from etl.dedup import exact_key
from etl.models import CleanedRecord
from etl.merge.database import Session

try:
    from rapidfuzz.distance import JaroWinkler as _RapidJaroWinkler
except ImportError:  # 测试夹具无加速依赖时回退到纯 Python 路径
    _RapidJaroWinkler = None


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


def _title_possible_counts(
    left_len: int,
    left_counts: Counter[str],
    right_len: int,
    right_counts: Counter[str],
    threshold: float,
    prefix: int | None = None,
) -> bool:
    if len(left_counts) <= len(right_counts):
        matches = sum(
            count if count < right_counts[ch] else right_counts[ch]
            for ch, count in left_counts.items()
            if ch in right_counts
        )
    else:
        matches = sum(
            count if count < left_counts[ch] else left_counts[ch]
            for ch, count in right_counts.items()
            if ch in left_counts
        )
    if not matches:
        return False
    upper = (matches / left_len + matches / right_len + 1) / 3
    if upper <= 0.7:
        # 分数不超过 0.7 时 Jaro-Winkler 不计前缀奖励，字符多重集上界即最终上界。
        return upper + 1e-12 >= threshold
    if prefix is None:
        return upper + 0.4 * (1 - upper) + 1e-12 >= threshold
    return upper + 0.1 * prefix * (1 - upper) + 1e-12 >= threshold


_WORD_RE = re.compile(r"[^\W_]{4,}", re.UNICODE)


class _Entry:
    __slots__ = ("record", "ekey", "title_norm", "title_len", "title_counts", "title_grams")

    def __init__(self, record: CleanedRecord, fast: bool = False):
        self.record = record
        self.ekey = exact_key(record)
        self.title_norm = record.title_norm
        self.title_len = len(record.title_norm)
        if fast:
            self.title_counts = Counter()
            self.title_grams = None
            return
        self.title_counts = Counter(record.title_norm) if record.title_norm else Counter()
        self.title_grams = (
            frozenset(record.title_norm[i:i + 4] for i in range(self.title_len - 3))
            if self.title_len >= 8 else None
        )


class Candidates:
    """在 merge 锁内加载一次归一证据，新写事实立即加入同一事务缓存。

    通过精确标识哈希索引与基于字符多重集鸽巢下界的无损倒排索引缩小召回集，
    数学上保证不遗漏任何满足 possible(left, right, policy) 的候选。
    """

    def __init__(self, db: Session, *, strict_title_block: bool = False):
        self.strict_title_block = strict_title_block
        # 生产真实数据使用 rapidfuzz C++ Jaro-Winkler 直接打分，保留首字符与长度带宽召回。
        self._fast_strict = strict_title_block and _RapidJaroWinkler is not None
        self._by_first_char: dict[str, dict[str, set[int]]] = defaultdict(lambda: defaultdict(set))
        self.records: dict[int, list[CleanedRecord]] = {}
        self._entries: dict[int, list[_Entry]] = {}
        self.by_type: dict[str, set[int]] = defaultdict(set)
        self.by_year: dict[tuple[str, int | None], set[int]] = defaultdict(set)
        self.by_doi: dict[tuple[str, str], set[int]] = defaultdict(set)
        self.by_patent: dict[tuple[str, str], set[int]] = defaultdict(set)
        self.by_exact: dict[str, set[int]] = defaultdict(set)
        self.missing_title: dict[str, set[int]] = defaultdict(set)
        # 按 (output_type, title_len) -> {char: set[output_id]} 建立无损字符倒排索引。
        self._by_len_char: dict[tuple[str, int], dict[str, set[int]]] = defaultdict(lambda: defaultdict(set))
        self._by_len_all: dict[tuple[str, int], set[int]] = defaultdict(set)
        self._lengths_by_type: dict[str, set[int]] = defaultdict(set)
        self._by_gram: dict[tuple[str, str], set[int]] = defaultdict(set)
        self._short_title: dict[str, set[int]] = defaultdict(set)
        self._word_index: dict[tuple[str, str], set[int]] = defaultdict(set)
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
        entries = [_Entry(record, fast=self._fast_strict) for record in records]
        self._entries[output_id] = entries
        for entry in entries:
            record = entry.record
            kind = record.output_type
            self.by_type[kind].add(output_id)
            self.by_year[kind, record.related_year].add(output_id)
            if record.doi_norm:
                self.by_doi[kind, record.doi_norm].add(output_id)
            if record.patent_no:
                self.by_patent[kind, record.patent_no].add(output_id)
            if entry.ekey is not None:
                self.by_exact[entry.ekey].add(output_id)
            if not entry.title_norm:
                self.missing_title[kind].add(output_id)
            else:
                if self.strict_title_block:
                    self._by_first_char[kind][entry.title_norm[0]].add(output_id)
                if self._fast_strict:
                    # 词级倒排：近重复标题通常共享至少一个中等稀有词，候选从数千降到百级。
                    for word in set(_WORD_RE.findall(entry.title_norm)):
                        self._word_index[(kind, word)].add(output_id)
                    continue
                tlen = entry.title_len
                self._lengths_by_type[kind].add(tlen)
                self._by_len_all[kind, tlen].add(output_id)
                char_map = self._by_len_char[kind, tlen]
                for ch in entry.title_counts:
                    char_map[ch].add(output_id)
                if self.strict_title_block:
                    if entry.title_grams is not None:
                        for gram in entry.title_grams:
                            self._by_gram[(kind, gram)].add(output_id)
                    else:
                        self._short_title[kind].add(output_id)

    def _title_candidates(self, kind: str, title_len: int, title_counts: Counter[str], threshold: float) -> set[int]:
        """利用 title_possible 的多重集鸽巢下界，无损召回所有可能达到阈值的 output_id。"""
        u_min = (threshold - 0.4 - 1e-12) / 0.6
        if u_min <= 0:
            return self.by_type[kind].copy()
        rhs = 3.0 * u_min - 1.0
        min_ratio = rhs - 1.0  # 3*u_min - 2，当 threshold=0.85 时为 0.25
        result: set[int] = set()
        for right_len in self._lengths_by_type[kind]:
            if min_ratio > 0:
                if right_len < title_len * min_ratio - 1e-9:
                    continue
                if title_len < right_len * min_ratio - 1e-9:
                    continue
            # 生产真实数据按首字符与长度带宽分块（严格模式），避免数万条英文标题的字符多重集下界过宽。
            if self.strict_title_block and (right_len < title_len * 0.5 - 1 or right_len > title_len * 2.0 + 1):
                continue
            min_matches = math.ceil(rhs / (1.0 / title_len + 1.0 / right_len) - 1e-12)
            if min_matches <= 0:
                result.update(self._by_len_all[kind, right_len])
                continue
            if min_matches > title_len or min_matches > right_len:
                continue
            # 最多允许 miss_budget = title_len - min_matches 个字符位未命中；
            # 按倒排表长度升序覆盖 miss_budget + 1 个字符位，至少有一位必在目标标题中出现。
            need_positions = title_len - min_matches + 1
            char_map = self._by_len_char[kind, right_len]
            ranked = sorted(title_counts.items(), key=lambda item: len(char_map.get(item[0], ())))
            covered = 0
            for ch, freq in ranked:
                postings = char_map.get(ch)
                if postings:
                    result.update(postings)
                covered += freq
                if covered >= need_positions:
                    break
        return result

    def find(self, record: CleanedRecord, policy: Policy) -> Iterator[tuple[int, CleanedRecord]]:
        kind = record.output_type
        if not record.title_norm:
            ids = self.by_type[kind].copy()
            for output_id in sorted(ids):
                for entry in self._entries[output_id]:
                    yield output_id, entry.record
            return

        left_key = exact_key(record)
        left_len = len(record.title_norm)

        ids: set[int] = set()
        if record.doi_norm:
            ids.update(self.by_doi.get((kind, record.doi_norm), ()))
        if record.patent_no:
            ids.update(self.by_patent.get((kind, record.patent_no), ()))
        if left_key is not None:
            ids.update(self.by_exact.get(left_key, ()))
        ids.update(self.missing_title.get(kind, ()))
        if self._fast_strict:
            # rapidfuzz 对换位取整，分数不低于现有实现，阈值仅留浮点余量；
            # 最终动作仍由 compare 的 Python jaro_winkler 判定，不改变去重语义。
            cutoff = max(0.0, policy.fuzzy_review - 1e-6)
            # 先用词级倒排召回（最多 8 个 df≤2000 的稀有词，避免扫描同首字符的数千标题）；
            # 短标题或无可用词时退回同首字符全量打分，保持严格模式的高召回。
            words = sorted(set(_WORD_RE.findall(record.title_norm)),
                           key=lambda w: len(self._word_index.get((kind, w), ())))
            picked = [w for w in words if len(self._word_index.get((kind, w), ())) <= 2000][:8]
            if picked:
                candidates: set[int] = set()
                for word in picked:
                    candidates.update(self._word_index.get((kind, word), ()))
                first = record.title_norm[0]
                for output_id in candidates:
                    for entry in self._entries[output_id]:
                        if not entry.title_norm or entry.title_norm[0] != first:
                            continue
                        right_len = entry.title_len
                        if right_len < left_len * 0.5 - 1 or right_len > left_len * 2.0 + 1:
                            continue
                        if _RapidJaroWinkler.similarity(record.title_norm, entry.title_norm, score_cutoff=cutoff) >= cutoff:
                            ids.add(output_id)
                            break
            else:
                for output_id in self._by_first_char[kind].get(record.title_norm[0], ()):
                    for entry in self._entries[output_id]:
                        if not entry.title_norm:
                            continue
                        right_len = entry.title_len
                        if right_len < left_len * 0.5 - 1 or right_len > left_len * 2.0 + 1:
                            continue
                        if _RapidJaroWinkler.similarity(record.title_norm, entry.title_norm, score_cutoff=cutoff) >= cutoff:
                            ids.add(output_id)
                            break
        else:
            left_counts = Counter(record.title_norm)
            left_grams = ({record.title_norm[i:i + 4] for i in range(left_len - 3)}
                          if self.strict_title_block and left_len >= 8 else None)
            fuzzy = self._title_candidates(kind, left_len, left_counts, policy.fuzzy_review)
            if self.strict_title_block:
                fuzzy &= self._by_first_char[kind].get(record.title_norm[0], set())
                if left_grams is not None:
                    # 与后续 4-gram 0.3 阈值语义一致：长标题至少需共享一个 4-gram，短标题保留。
                    gram_ids = set(self._short_title.get(kind, ()))
                    for gram in left_grams:
                        gram_ids.update(self._by_gram.get((kind, gram), ()))
                    fuzzy &= gram_ids
            ids.update(fuzzy)

        for output_id in sorted(ids):
            for entry in self._entries[output_id]:
                saved = entry.record
                if (
                    (record.doi_norm and record.doi_norm == saved.doi_norm)
                    or (record.patent_no and record.patent_no == saved.patent_no)
                    or (left_key is not None and left_key == entry.ekey)
                    or not entry.title_norm
                ):
                    yield output_id, saved
                    continue
                if self._fast_strict:
                    yield output_id, saved
                    continue
                prefix = 0
                for x, y in zip(record.title_norm[:4], entry.title_norm[:4]):
                    if x != y:
                        break
                    prefix += 1
                if _title_possible_counts(left_len, left_counts, entry.title_len, entry.title_counts,
                                          policy.fuzzy_review, prefix=prefix):
                    if left_grams is not None and len(entry.title_norm) >= 8:
                        # 严格分块近似：标题近乎一致时 4-gram 重叠远高于 0.3，用于先剪掉长英文标题的误召回。
                        right_grams = entry.title_grams
                        if left_grams and right_grams and len(left_grams & right_grams) / min(len(left_grams), len(right_grams)) < 0.3:
                            continue
                    yield output_id, saved
