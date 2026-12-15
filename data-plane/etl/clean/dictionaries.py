"""机构别名与领域分类词典（SPEC-ETL-001 R3/R6、领域分类方案 §4-§5）。

词典支持从 JSON 文件加载，加载失败时 fail-fast 抛出 DictionaryLoadError，不静默放行。
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass, field
from pathlib import Path


class DictionaryLoadError(RuntimeError):
    """词典或映射表加载失败（SPEC-ETL-001 §2.3 fail-fast）。"""


_SUFFIX_PATTERNS = (
    r"\s+university$",
    r"\s+univ\.?$",
    r"\s+institute\s+of\s+technology$",
    r"\s+institute$",
    r"\s+college$",
    r"大学$",
    r"学院$",
    r"研究所$",
    r"研究院$",
)


def _norm_key(text: str) -> str:
    return re.sub(r"[\s,.;:()（）\-_/]+", " ", text.strip().lower()).strip()


@dataclass
class InstitutionDict:
    """小规模可维护的机构别名表与白名单（SPEC-ETL-001 §2.2 R3 / §2.5）。"""

    aliases: dict[str, tuple[int, str]] = field(default_factory=dict)
    whitelist: dict[str, tuple[int, str]] = field(default_factory=dict)

    @classmethod
    def from_json_file(cls, path: str | Path) -> "InstitutionDict":
        p = Path(path)
        if not p.exists():
            raise DictionaryLoadError(f"机构词典文件不存在: {p}")
        try:
            raw = json.loads(p.read_text(encoding="utf-8"))
        except Exception as exc:
            raise DictionaryLoadError(f"机构词典解析失败: {p}") from exc
        if not isinstance(raw, dict):
            raise DictionaryLoadError("机构词典根节点必须为对象")
        aliases = {_norm_key(k): (int(v["id"]), str(v["name"])) for k, v in raw.get("aliases", {}).items()}
        whitelist = {_norm_key(k): (int(v["id"]), str(v["name"])) for k, v in raw.get("whitelist", {}).items()}
        return cls(aliases=aliases, whitelist=whitelist)

    def resolve(self, raw_affiliation: str) -> tuple[int | None, str]:
        """按「别名表 -> 后缀裁剪 -> 白名单」顺序归一机构；返回 (institution_id, canonical_name)。"""
        key = _norm_key(raw_affiliation)
        if not key:
            return None, ""
        if key in self.aliases:
            return self.aliases[key]
        if key in self.whitelist:
            return self.whitelist[key]

        trimmed = key
        for pattern in _SUFFIX_PATTERNS:
            trimmed = re.sub(pattern, "", trimmed, flags=re.IGNORECASE).strip()
        if trimmed in self.aliases:
            return self.aliases[trimmed]
        if trimmed in self.whitelist:
            return self.whitelist[trimmed]
        return None, raw_affiliation.strip()


@dataclass
class FieldTaxonomyDict:
    """三级领域分类映射表（依据 docs/01&02-需求调研&需求建模/01-需求调研/领域分类方案.md）。"""

    taxonomy_version: str = "v1"
    exact_map: dict[str, str] = field(default_factory=dict)
    keyword_rules: list[tuple[str, str]] = field(default_factory=list)

    @classmethod
    def from_json_file(cls, path: str | Path) -> "FieldTaxonomyDict":
        p = Path(path)
        if not p.exists():
            raise DictionaryLoadError(f"领域映射表文件不存在: {p}")
        try:
            raw = json.loads(p.read_text(encoding="utf-8"))
        except Exception as exc:
            raise DictionaryLoadError(f"领域映射表解析失败: {p}") from exc
        if not isinstance(raw, dict):
            raise DictionaryLoadError("领域映射表根节点必须为对象")
        exact = {k.strip().lower(): str(v) for k, v in raw.get("exact", {}).items()}
        kw = [(str(item[0]).lower(), str(item[1])) for item in raw.get("keywords", [])]
        return cls(
            taxonomy_version=str(raw.get("taxonomy_version", "v1")),
            exact_map=exact,
            keyword_rules=kw,
        )

    def map_labels(self, labels: list[str], fallback_text: str = "") -> tuple[list[str], str | None, bool]:
        """把来源标签映射到领域代码；无法命中时进入 UNCLASSIFIED 且不丢弃记录。

        返回: (field_codes, primary_field_code, unclassified)
        """
        mapped: list[str] = []
        seen: set[str] = set()

        for label in labels:
            norm = label.strip().lower()
            if not norm:
                continue
            code = self.exact_map.get(norm)
            if code is None:
                # 尝试前缀匹配（如 IPC G06F -> CS_AI / NSFC F02 -> CS）
                for prefix, target in self.keyword_rules:
                    if prefix in norm:
                        code = target
                        break
            if code and code not in seen:
                seen.add(code)
                mapped.append(code)

        if not mapped and fallback_text.strip():
            lowered = fallback_text.lower()
            for kw, target in self.keyword_rules:
                if kw in lowered and target not in seen:
                    seen.add(target)
                    mapped.append(target)

        if not mapped:
            return ["UNCLASSIFIED"], None, True
        return mapped, mapped[0], False


def default_institution_dict() -> InstitutionDict:
    """常用无歧义首批机构别名表与白名单（SPEC-ETL-001 §2.5）。"""
    entries: dict[str, tuple[int, str]] = {
        "buaa": (1001, "北京航空航天大学"),
        "beihang": (1001, "北京航空航天大学"),
        "beihang university": (1001, "北京航空航天大学"),
        "beijing university of aeronautics and astronautics": (1001, "北京航空航天大学"),
        "北京航空航天大学": (1001, "北京航空航天大学"),
        "北航": (1001, "北京航空航天大学"),
        "tsinghua": (1002, "清华大学"),
        "tsinghua university": (1002, "清华大学"),
        "清华大学": (1002, "清华大学"),
        "pku": (1003, "北京大学"),
        "peking university": (1003, "北京大学"),
        "北京大学": (1003, "北京大学"),
        "cas": (1004, "中国科学院"),
        "chinese academy of sciences": (1004, "中国科学院"),
        "中国科学院": (1004, "中国科学院"),
        "中科院": (1004, "中国科学院"),
        "zju": (1005, "浙江大学"),
        "zhejiang university": (1005, "浙江大学"),
        "浙江大学": (1005, "浙江大学"),
    }
    return InstitutionDict(aliases=dict(entries), whitelist=dict(entries))


def default_field_taxonomy(taxonomy_version: str = "v1") -> FieldTaxonomyDict:
    """依据领域分类方案 §4-§5 建立默认映射表（含 OpenAlex/DBLP/IPC/NSFC）。"""
    exact = {
        "computer science": "CS",
        "artificial intelligence": "CS_AI",
        "machine learning": "CS_AI_ML",
        "natural language processing": "CS_AI_NLP",
        "computer vision": "CS_AI_CV",
        "software engineering": "CS_SE",
        "software testing": "CS_SE_TEST",
        "computer systems": "CS_SYS",
        "data and database": "CS_DB",
        "databases": "CS_DB",
        "electronic information": "EE",
        "mathematics": "MATH",
        "statistics": "STAT",
        "physics": "PHY",
        "chemistry": "CHEM",
        "biology": "BIO",
        "medicine": "MED",
        "materials science": "ENG_MAT",
        "earth and ocean sciences": "GEO",
        "economics and management": "ECON",
        "fintech": "ECON_FIN",
        "psychology": "PSY",
        # NSFC 学部/一级代码与 IPC 部/大类样例
        "f02": "CS",
        "f06": "CS_AI",
        "g06f": "CS",
        "g06n": "CS_AI",
        "h04l": "EE_COMM",
        "人工智能": "CS_AI",
        "软件工程": "CS_SE",
        "计算机科学": "CS",
        "电子信息": "EE",
        "金融科技": "ECON_FIN",
    }
    keywords = [
        ("machine learning", "CS_AI_ML"),
        ("natural language", "CS_AI_NLP"),
        ("computer vision", "CS_AI_CV"),
        ("artificial intelligence", "CS_AI"),
        ("software engineering", "CS_SE"),
        ("database", "CS_DB"),
        ("knowledge graph", "CS_DB"),
        ("retrieval", "CS_DB"),
        ("g06n", "CS_AI"),
        ("g06f", "CS"),
        ("f02", "CS"),
        ("f06", "CS_AI"),
        ("人工智能", "CS_AI"),
        ("机器学习", "CS_AI_ML"),
        ("软件工程", "CS_SE"),
        ("知识图谱", "CS_DB"),
        ("检索", "CS_DB"),
        ("数学", "MATH"),
        ("物理", "PHY"),
        ("化学", "CHEM"),
        ("海洋", "GEO"),
        ("金融", "ECON_FIN"),
        ("心理", "PSY"),
    ]
    return FieldTaxonomyDict(
        taxonomy_version=taxonomy_version,
        exact_map=exact,
        keyword_rules=keywords,
    )
