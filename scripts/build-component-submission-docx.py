"""把构件设计阶段的 Markdown 事实源转换为课程 Word 提交稿。

用法：
    python scripts/build-component-submission-docx.py
    python scripts/build-component-submission-docx.py --only db
"""
from __future__ import annotations

import argparse
import importlib.util
import re
import shutil
from pathlib import Path

from docx import Document
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.shared import Cm, Pt, RGBColor

ROOT = Path(__file__).resolve().parents[1]
DIRECTORY = ROOT / "docs/05-构件设计"
SUBMISSION = DIRECTORY / "提交材料"

spec = importlib.util.spec_from_file_location(
    "arch_docx", ROOT / "scripts/build-architecture-submission-docx.py")
arch = importlib.util.module_from_spec(spec)
spec.loader.exec_module(arch)

COURSE = "软件系统分析与设计"
PROJECT = "学术成果分享平台——格物志"
GROUP = "点击输入文字"
TEACHER = "谭火彬"
STAGE = "构件设计阶段"

MEMBERS = [
    ("24371379", "吴昌骏", "UI 说明书与原型、总分支整合、提交包", "1.015"),
    ("24373150", "雷俊杰", "接口说明书与 7 份 OpenAPI", "1.015"),
    ("24373146", "林绍宁", "数据库说明书与 DDL", "1.015"),
    ("24371078", "张曹远臻", "接口规范与后端契约", "1.014"),
    ("22376204", "王立斌", "其他构件参数与采集口径核对", "0.98"),
    ("24373192", "吕海齐", "B 组 UI 页面、视觉规范与阶段整合", "1.015"),
    ("24371355", "邹恒洲", "B 组数据库说明书、过程文档", "1.015"),
    ("24373526", "吴文轩", "B 组数据库模型、DDL、字段字典", "0.991"),
    ("24371380", "刘凯文", "采集统计接口草案、其他构件设计", "0.98"),
    ("24373343", "刘正阳", "B 组 UI 页面文档与状态说明", "0.96"),
]

DOCUMENTS = [
    ("db", DIRECTORY / "database/数据库设计说明书.md", "数据库设计说明书",
     DIRECTORY / "database/数据库设计说明书.docx", "01-数据库设计说明书-格物志.docx"),
    ("ui", DIRECTORY / "ui/UI设计说明书.md", "UI 设计说明书",
     DIRECTORY / "ui/UI设计说明书.docx", "04-UI设计说明书-格物志.docx"),
    ("api", DIRECTORY / "api/接口设计说明书.md", "接口设计说明书",
     SUBMISSION / "06-接口设计说明书-格物志.docx", "06-接口设计说明书-格物志.docx"),
    ("08", SUBMISSION / "08-组内过程记录-构件设计.md", "组内过程记录",
     SUBMISSION / "08-组内过程记录-格物志.docx", "08-组内过程记录-格物志.docx"),
    ("09", SUBMISSION / "09-AI使用声明-构件设计.md", "AI 使用声明",
     SUBMISSION / "09-AI使用声明-格物志.docx", "09-AI使用声明-格物志.docx"),
]


def read_table(lines: list[str], start: int) -> tuple[list[list[str]], int]:
    """读取 start 处连续的 Markdown 表格，返回行与结束位置。"""
    rows: list[list[str]] = []
    index = start
    while index < len(lines) and lines[index].strip().startswith("|"):
        if not arch.is_separator(lines[index]):
            rows.append(arch.split_row(lines[index]))
        index += 1
    return rows, index


def section_table(lines: list[str], title: str) -> list[list[str]]:
    for index, line in enumerate(lines):
        if re.match(rf"^#{{1,4}}\s+{re.escape(title)}\s*$", line.strip()):
            index += 1
            while index < len(lines) and not lines[index].strip().startswith("|"):
                if re.match(r"^#{1,4}\s+", lines[index].strip()):
                    return []
                index += 1
            if index < len(lines):
                return read_table(lines, index)[0]
    return []


def add_cover(document: Document, title: str, version: str, date: str) -> None:
    def centred(text: str, size: float, bold: bool = False, before: float = 0) -> None:
        paragraph = document.add_paragraph()
        paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
        paragraph.paragraph_format.first_line_indent = Pt(0)
        paragraph.paragraph_format.space_before = Pt(before)
        run = paragraph.add_run(text)
        run.font.size = Pt(size)
        run.font.bold = bold
        run.font.name = arch.HEADING_FONT
        run._element.rPr.rFonts.set(arch.qn("w:eastAsia"), arch.HEADING_FONT)

    centred(COURSE, 16, True, 60)
    centred("课程作业", 14, False, 10)
    centred(PROJECT, 14, False, 40)
    centred(title, 26, True, 30)
    centred(STAGE, 18, False, 12)
    centred(f"课程名称：{COURSE}", 12, False, 40)
    centred("小组编号：第 17 组", 12, False, 6)
    centred(f"小组名称：{GROUP}", 12, False, 6)
    centred(f"指导教师：{TEACHER}", 12, False, 6)
    centred(f"提交日期：{date}", 12, False, 6)
    centred(f"版本：{version}", 12, False, 6)
    centred("二〇二六年十一月", 14, False, 14)
    document.add_page_break()


def add_member_table(document: Document) -> None:
    heading = document.add_paragraph("项目组成员", style="Heading 1")
    heading.alignment = WD_ALIGN_PARAGRAPH.CENTER
    table = document.add_table(rows=1, cols=4)
    for i, caption in enumerate(("学号", "姓名", "主要承担工作", "作业占比")):
        table.rows[0].cells[i].text = caption
    for sid, name, duty, weight in MEMBERS:
        cells = table.add_row().cells
        cells[0].text = sid
        cells[1].text = name
        cells[2].text = duty
        cells[3].text = weight
    arch.style_table(table)
    arch.fit_table(table)
    note = document.add_paragraph(
        "说明：学号采用课程模板登记信息；主要承担工作按本阶段提交内容简写；作业占比按组内贡献安排登记，审核与复核不计入。")
    note.paragraph_format.first_line_indent = Pt(0)
    note.paragraph_format.space_before = Pt(6)
    for run in note.runs:
        run.font.size = Pt(10)
    document.add_page_break()


def add_table_section(document: Document, title: str, rows: list[list[str]]) -> None:
    if not rows:
        return
    document.add_paragraph(title, style="Heading 2")
    arch.add_markdown_table(document, rows)


def add_toc(document: Document) -> None:
    document.add_paragraph("目录", style="Heading 1")
    arch.add_field_paragraph(document, r'TOC \o "1-3" \h \z \u',
                             "（目录：在 Word/WPS 中全选后按 F9 更新域即可生成）")
    document.add_page_break()


def build(source: Path, output: Path, title: str) -> None:
    lines = source.read_text(encoding="utf-8-sig").splitlines()
    versions = section_table(lines, "版本变更历史")
    revisions = section_table(lines, "修订记录")
    version = "v1.0"
    date = "2026 年 11 月"
    if versions:
        last = versions[-1]
        if len(last) >= 2:
            version = last[0]
            date = last[1]
            if re.match(r"\d{4}-\d{2}-\d{2}", date):
                parts = date.split("-")
                date = f"{parts[0]} 年 {parts[1]} 月 {parts[2]} 日"

    document = Document()
    arch.setup_styles(document)
    arch.add_page_number_footer(document)
    add_cover(document, title, version, date)
    add_member_table(document)
    add_table_section(document, "版本变更历史", versions)
    add_table_section(document, "修订记录", revisions)
    add_toc(document)

    skip_level = None
    index = 0
    first_h1 = True
    while index < len(lines):
        line = lines[index]
        stripped = line.strip()

        if skip_level is not None:
            heading = re.match(r"^(#{1,4})\s+", stripped)
            if heading and len(heading.group(1)) <= skip_level:
                skip_level = None
            else:
                index += 1
                continue

        if stripped.startswith("```"):
            fence: list[str] = []
            index += 1
            while index < len(lines) and not lines[index].strip().startswith("```"):
                fence.append(lines[index].rstrip())
                index += 1
            arch.add_code_block(document, fence)
            index += 1
            continue

        image = arch.IMAGE.match(stripped)
        if image:
            arch.add_image(document, source.parent, image.group(1), image.group(2))
            index += 1
            continue

        if stripped.startswith("|") and index + 1 < len(lines) and arch.is_separator(lines[index + 1]):
            rows = [arch.split_row(stripped)]
            index += 2
            while index < len(lines) and lines[index].strip().startswith("|"):
                rows.append(arch.split_row(lines[index]))
                index += 1
            arch.add_markdown_table(document, rows)
            continue

        heading = re.match(r"^(#{1,4})\s+(.*)$", stripped)
        if heading:
            level = len(heading.group(1))
            text = arch.plain(heading.group(2))
            if level == 1 and first_h1:
                first_h1 = False
                index += 1
                continue
            if text in ("项目组成员", "版本变更历史", "修订记录"):
                skip_level = level
                index += 1
                continue
            out_level = 1 if level <= 2 else level - 1
            paragraph = document.add_paragraph(text, style=f"Heading {out_level}")
            if out_level == 1:
                paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
            index += 1
            continue

        if stripped.startswith(">"):
            arch.add_paragraph(document, stripped.lstrip("> ").strip(), indent=False,
                               size=10, colour=RGBColor(0x44, 0x44, 0x44))
            index += 1
            continue

        if re.match(r"^[-*]\s+", stripped):
            paragraph = document.add_paragraph()
            paragraph.paragraph_format.first_line_indent = Pt(0)
            paragraph.paragraph_format.left_indent = Cm(0.9)
            arch.add_runs(paragraph, "· " + re.sub(r"^[-*]\s+", "", stripped))
            index += 1
            continue

        numbered = re.match(r"^(\d+)[.、]\s+(.*)$", stripped)
        if numbered:
            paragraph = document.add_paragraph()
            paragraph.paragraph_format.first_line_indent = Pt(0)
            paragraph.paragraph_format.left_indent = Cm(0.9)
            arch.add_runs(paragraph, f"{numbered.group(1)}. {numbered.group(2)}")
            index += 1
            continue

        if not stripped or set(stripped) <= {"-", "*", "_"}:
            index += 1
            continue

        arch.add_paragraph(document, stripped)
        index += 1

    output.parent.mkdir(parents=True, exist_ok=True)
    document.save(output)
    print(f"[OK] {output.relative_to(ROOT).as_posix()}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--only", help="只转换指定编号：db/ui/api/08/09")
    args = parser.parse_args()
    for number, source, title, output, official in DOCUMENTS:
        if args.only and args.only != number:
            continue
        build(source, output, title)
        if output.parent != SUBMISSION:
            shutil.copyfile(output, SUBMISSION / official)
            print(f"[COPY] {(SUBMISSION / official).relative_to(ROOT).as_posix()}")


if __name__ == "__main__":
    main()
