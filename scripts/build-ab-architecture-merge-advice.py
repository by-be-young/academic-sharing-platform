"""派生A+B架构合并建议课程LaTeX，复用已有图表与排版。"""

from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main() -> None:
    """使用双组成员表与相同的已验证课程排版函数。"""
    spec = spec_from_file_location("architecture_merge", ROOT / "scripts/build-architecture-merge-advice.py")
    if spec is None or spec.loader is None:
        raise RuntimeError("无法加载架构建议转换器")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    module.build_document(ROOT / "docs/04-架构设计/A+B组架构阶段合并建议.md", "A+B组架构阶段合并建议", True)


if __name__ == "__main__":
    main()
