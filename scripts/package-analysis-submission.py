#!/usr/bin/env python3
"""按课程命名规范打包需求分析提交材料。

只读取仓库内已存在的产物，复制为 `序号-文件名-团队名.扩展名` 后压缩到 `dist/`（已被 .gitignore 忽略），
避免在版本库中重复保存二进制文件。缺少 Word 版本时以同名 PDF 代替并给出提示，不伪造 .docx。
仅依赖 Python 3 标准库。
"""

import argparse
import shutil
import sys
import zipfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
ANALYSIS = REPO / "docs" / "03-需求分析"
DELIVERY = REPO / "docs" / "08-交付与答辩"

# (包内序号与名称, 源文件, 首选扩展名)
ITEMS = [
    ("01-需求分析报告", ANALYSIS / "03-需求分析报告.pdf", ".pdf"),
    ("02-核心业务类图", ANALYSIS / "figures" / "业务类图.png", ".png"),
    ("03-数据采集入库时序图", ANALYSIS / "figures" / "数据采集入库时序图.png", ".png"),
    ("04-门户认领审核时序图", ANALYSIS / "figures" / "门户认领审核时序图.png", ".png"),
    ("05-检索请求处理时序图", ANALYSIS / "figures" / "检索请求处理时序图.png", ".png"),
    ("06-汇报PPT", ANALYSIS / "提交材料" / "06-需求分析汇报-格物志-A组-v1.1.pptx", ".pptx"),
    ("07-修改说明与版本记录表", DELIVERY / "修改说明与版本记录表" / "修改说明与版本记录表.pdf", ".pdf"),
    ("08-AI使用声明", DELIVERY / "AI使用声明" / "AI使用声明.pdf", ".pdf"),
]

# 课程要求 .docx，仓库仅有 PDF 的条目：以 PDF 入包并提示人工转换
DOCX_PENDING = {"01-需求分析报告", "07-修改说明与版本记录表", "08-AI使用声明"}


def main() -> int:
    parser = argparse.ArgumentParser(description="打包需求分析提交材料")
    parser.add_argument("--team", default="格物志", help="团队名，用于包内文件命名")
    parser.add_argument("--group", default="第十七组", help="组号，用于压缩包命名")
    parser.add_argument("--out", default=str(REPO / "dist"), help="输出目录")
    args = parser.parse_args()

    stage = Path(args.out) / "需求分析成果" / args.team
    if stage.exists():
        shutil.rmtree(stage)
    stage.mkdir(parents=True)

    missing = []
    pending_docx = []
    for label, source, ext in ITEMS:
        if not source.exists():
            missing.append(str(source.relative_to(REPO)).replace("\\", "/"))
            continue
        target = stage / ("%s-%s%s" % (label, args.team, ext))
        shutil.copy2(source, target)
        if label in DOCX_PENDING:
            pending_docx.append(target.name)

    if missing:
        print("[FAIL] 缺少源文件：")
        for item in missing:
            print("  - " + item)
        return 1

    archive = Path(args.out) / ("%s-%s-需求分析成果.zip" % (args.group, args.team))
    archive.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as zf:
        for path in sorted(stage.iterdir()):
            zf.write(path, path.name)

    print("[OK] %s" % archive.relative_to(REPO).as_posix())
    for path in sorted(stage.iterdir()):
        print("  - %s" % path.name)
    if pending_docx:
        print("[NOTE] 以下条目课程要求 .docx，当前以 PDF 入包，需人工转换后替换：")
        for name in pending_docx:
            print("  - " + name)
    return 0


if __name__ == "__main__":
    sys.exit(main())
