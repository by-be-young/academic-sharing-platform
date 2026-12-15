"""纯 Python Jaro-Winkler 字符串相似度实现（SPEC-ETL-002 §2.4）。"""

from __future__ import annotations


def jaro_similarity(s1: str, s2: str) -> float:
    """计算标准 Jaro 相似度（范围 [0.0, 1.0]）。"""
    if s1 == s2:
        return 1.0
    len1, len2 = len(s1), len(s2)
    if len1 == 0 or len2 == 0:
        return 0.0

    match_distance = max(len1, len2) // 2 - 1
    if match_distance < 0:
        match_distance = 0

    s1_matches = [False] * len1
    s2_matches = [False] * len2
    matches = 0
    transpositions = 0

    for i in range(len1):
        start = max(0, i - match_distance)
        end = min(i + match_distance + 1, len2)
        for j in range(start, end):
            if s2_matches[j] or s1[i] != s2[j]:
                continue
            s1_matches[i] = True
            s2_matches[j] = True
            matches += 1
            break

    if matches == 0:
        return 0.0

    k = 0
    for i in range(len1):
        if not s1_matches[i]:
            continue
        while not s2_matches[k]:
            k += 1
        if s1[i] != s2[k]:
            transpositions += 1
        k += 1

    return (
        (matches / len1) + (matches / len2) + ((matches - transpositions / 2.0) / matches)
    ) / 3.0


def jaro_winkler(s1: str, s2: str, prefix_weight: float = 0.1, max_prefix: int = 4) -> float:
    """计算标准 Jaro-Winkler 相似度（SPEC-ETL-002 §2.2 B）。"""
    jaro = jaro_similarity(s1, s2)
    if jaro < 0.7:
        return jaro
    prefix = 0
    for c1, c2 in zip(s1[:max_prefix], s2[:max_prefix]):
        if c1 == c2:
            prefix += 1
        else:
            break
    return min(1.0, jaro + prefix * prefix_weight * (1.0 - jaro))
