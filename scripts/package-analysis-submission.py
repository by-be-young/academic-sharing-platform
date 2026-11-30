#!/usr/bin/env python3
"""按课程命名规范打包需求分析提交材料。

只读取仓库内已存在的产物，复制为 `序号-文件名-团队名.扩展名` 后压缩到 `dist/`（已被 .gitignore 忽略），
避免在版本库中重复保存二进制文件。严格要求三份 PDF、四张 PNG 与综合 PPT；
缺项即失败，不再以 Word 或历史单组 PPT 代替。打包不代表 CodeArts 或课程平台验收。
仅依赖 Python 3 标准库。
"""

import argparse
import sys
import zipfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
ANALYSIS = REPO / "docs" / "03-需求分析"
SUBMISSION = ANALYSIS / "提交材料"

# (包内序号与名称, 源文件, 首选扩展名)
ITEMS = [
    ("01-需求分析报告", ANALYSIS / "03-需求分析报告.pdf", ".pdf"),
    ("02-核心业务类图", ANALYSIS / "figures" / "业务类图.png", ".png"),
    ("03-数据采集入库时序图", ANALYSIS / "figures" / "数据采集入库时序图.png", ".png"),
    ("04-门户认领审核时序图", ANALYSIS / "figures" / "门户认领审核时序图.png", ".png"),
    ("05-检索请求处理时序图", ANALYSIS / "figures" / "检索请求处理时序图.png", ".png"),
    ("06-汇报PPT", SUBMISSION / "格物志·学术成果分享平台-需求分析阶段成果汇报.pptx", ".pptx"),
    ("07-修改说明与版本记录表", REPO / "docs" / "08-交付与答辩" / "修改说明与版本记录表" / "修改说明与版本记录表.pdf", ".pdf"),
    ("08-AI使用声明", REPO / "docs" / "08-交付与答辩" / "AI使用声明" / "AI使用声明.pdf", ".pdf"),
]


def validate_source(source: Path, extension: str) -> None:
    """拒绝空文件、伪装格式及损坏的 Office 容器，不代替内容与视觉核验。"""
    if source.stat().st_size == 0:
        raise ValueError("源文件为空")
    if extension == ".pptx":
        with zipfile.ZipFile(source) as archive:
            if "ppt/presentation.xml" not in archive.namelist() or archive.testzip() is not None:
                raise ValueError("PPTX 文件结构损坏或格式不符")
    elif extension == ".pdf":
        if not source.read_bytes().startswith(b"%PDF-"):
            raise ValueError("源文件不是 PDF")
    elif source.read_bytes()[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("源文件不是 PNG")


def main() -> int:
    parser = argparse.ArgumentParser(description="打包需求分析提交材料")
    parser.add_argument("--team", default="格物志", help="团队名，用于包内文件命名")
    parser.add_argument("--group", default="第十七组", help="组号，用于压缩包命名")
    parser.add_argument("--out", default=str(REPO / "dist"), help="输出目录")
    parser.add_argument("--validate-only", action="store_true", help="只核查八项文件，不写压缩包")
    args = parser.parse_args()

    # 输出始终限制在仓库内；命名参数只作为单个文件名片段，不接受目录穿越。
    output_dir = Path(args.out).resolve()
    try:
        output_dir.relative_to(REPO)
    except ValueError:
        # 兼容 Python 3.8：Path.is_relative_to 自 3.9 才提供。
        parser.error("--out 必须位于仓库内")
    for name in (args.team, args.group):
        if not name.strip() or any(c in name for c in '<>:"/\\|?*') or name in {".", ".."}:
            parser.error("组号和团队名必须是有效的单个文件名片段")
    missing = []
    for label, source, ext in ITEMS:
        if not source.exists():
            missing.append(str(source.relative_to(REPO)).replace("\\", "/"))
            continue
        try:
            validate_source(source, ext)
        except (OSError, ValueError, zipfile.BadZipFile) as error:
            missing.append(source.relative_to(REPO).as_posix() + ": " + str(error))

    if missing:
        print("[FAIL] 缺少或无效的源文件：")
        for item in missing:
            print("  - " + item)
        return 1

    if args.validate_only:
        print("[OK] 八项材料格式与容器检查通过；平台模型和人工验收另行登记。")
        return 0

    archive = output_dir / ("%s-%s-需求分析成果.zip" % (args.group, args.team))
    archive.parent.mkdir(parents=True, exist_ok=True)
    # 直接从核验后的文件打包，不递归清空目录；成功后原子替换唯一目标压缩包。
    temporary = archive.with_suffix(".zip.tmp")
    with zipfile.ZipFile(temporary, "w", zipfile.ZIP_DEFLATED) as zf:
        for label, source, ext in ITEMS:
            zf.write(source, "%s-%s%s" % (label, args.team, ext))
    with zipfile.ZipFile(temporary) as zf:
        if len(zf.namelist()) != 8 or zf.testzip() is not None:
            raise ValueError("压缩包校验失败，未替换最终产物")
    temporary.replace(archive)

    print("[OK] %s" % archive.relative_to(REPO).as_posix())
    for label, _, ext in ITEMS:
        print("  - %s-%s%s" % (label, args.team, ext))
    return 0


if __name__ == "__main__":
    sys.exit(main())
