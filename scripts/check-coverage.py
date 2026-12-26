#!/usr/bin/env python3
"""覆盖率门禁：解析四类核心模块的 line coverage，至少三类 >= 80% 才通过。

报告来源：
- 清洗、消歧：data-plane 的 coverage.py XML
- 排序：output-service 的 JaCoCo XML（RelatedOutputRanker 与其直接应用层调用 ReadOutputs）
- 统计：stats-service 的 JaCoCo XML（application 与 domain 层）

本脚本不排除核心业务类；只读取已生成报告，不运行测试、不修改报告。
缺报告、报告无匹配类或达标类别少于 3 类时返回非零。
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

THRESHOLD = 80.0
REQUIRED_CATEGORIES = 3


@dataclass
class Result:
    name: str
    covered: int = 0
    total: int = 0
    classes: int = 0
    report: str = ""

    @property
    def percent(self) -> float:
        return 100.0 * self.covered / self.total if self.total else 0.0

    @property
    def valid(self) -> bool:
        return self.classes > 0 and self.total > 0

    @property
    def passed(self) -> bool:
        return self.valid and self.percent >= THRESHOLD


def _data_plane(path: Path, token: str) -> Result:
    """读取 coverage.py XML，按源文件路径包含 token 的类汇总行覆盖。"""
    result = Result("", report=str(path))
    if not path.is_file():
        return result
    root = ET.parse(path).getroot()
    for cls in root.iter("class"):
        filename = (cls.get("filename") or "").replace("\\", "/")
        if token not in filename:
            continue
        lines = cls.find("lines")
        if lines is None:
            continue
        result.classes += 1
        for line in lines.findall("line"):
            result.total += 1
            if int(line.get("hits", "0")) > 0:
                result.covered += 1
    return result


def _jacoco(path: Path, class_filter) -> Result:
    """读取 JaCoCo XML，按类名筛选后汇总 class 级 LINE 计数器。"""
    result = Result("", report=str(path))
    if not path.is_file():
        return result
    root = ET.parse(path).getroot()
    for cls in root.findall(".//class"):
        name = cls.get("name") or ""
        if not class_filter(name):
            continue
        counter = next((c for c in cls.findall("counter") if c.get("type") == "LINE"), None)
        if counter is None:
            continue
        missed = int(counter.get("missed", "0"))
        covered = int(counter.get("covered", "0"))
        if missed + covered == 0:
            continue
        result.classes += 1
        result.covered += covered
        result.total += missed + covered
    return result


def _ranking_class(name: str) -> bool:
    return name.startswith("com/asp/output/application/RelatedOutputRanker") or name.startswith(
        "com/asp/output/application/ReadOutputs"
    )


def _stats_class(name: str) -> bool:
    return name.startswith("com/asp/stats/application/") or name.startswith("com/asp/stats/domain/")


def collect(root: Path) -> list[Result]:
    data_plane_xml = root / "build/reports/coverage/data-plane/coverage.xml"
    output_xml = root / "services/output-service/target/site/jacoco/jacoco.xml"
    stats_xml = root / "services/stats-service/target/site/jacoco/jacoco.xml"
    results = [
        _data_plane(data_plane_xml, "etl/clean/"),
        _data_plane(data_plane_xml, "etl/disambig/"),
        _jacoco(output_xml, _ranking_class),
        _jacoco(stats_xml, _stats_class),
    ]
    for name, result in zip(("清洗", "消歧", "排序", "统计"), results):
        result.name = name
    return results


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent,
                        help="仓库根目录（默认脚本所在仓库）")
    args = parser.parse_args()
    root = args.root.resolve()
    results = collect(root)

    print("四类核心模块行覆盖率（阈值 80%，至少 3 类达标）")
    print(f"{'类别':<6}{'覆盖行':>8}{'总行':>8}{'覆盖率':>10}  {'结果':<4}报告")
    for r in results:
        status = "达标" if r.passed else ("无数据" if not r.valid else "未达标")
        print(f"{r.name:<6}{r.covered:>8}{r.total:>8}{r.percent:>9.2f}%  {status:<4}{r.report}")
    passed = sum(1 for r in results if r.passed)
    missing = [r.name for r in results if not r.valid]
    print(f"达标类别：{passed}/4（要求至少 {REQUIRED_CATEGORIES} 类）；无有效报告的类别：{', '.join(missing) or '无'}")
    if passed < REQUIRED_CATEGORIES:
        print(f"覆盖率门禁失败：达标类别不足 {REQUIRED_CATEGORIES} 类或报告缺失", file=sys.stderr)
        return 1
    print("覆盖率门禁通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
