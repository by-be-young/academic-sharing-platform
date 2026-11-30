"""从逻辑架构合并建议 Markdown 派生课程模板 LaTeX，不改写源文档。"""

from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


def main() -> None:
    """与逻辑架构说明共用封面、成员表及三行版本历史排版。"""
    spec = spec_from_file_location("logical_architecture", ROOT / "scripts/build-logical-architecture.py")
    if spec is None or spec.loader is None:
        raise RuntimeError("无法加载逻辑架构文档转换器")
    renderer = module_from_spec(spec)
    spec.loader.exec_module(renderer)
    renderer.build_document(
        ROOT / "docs/10-过程记录/合并建议/逻辑架构分支合并建议/逻辑架构分支合并建议.md", "逻辑架构分支合并建议"
    )


if __name__ == "__main__":
    main()
