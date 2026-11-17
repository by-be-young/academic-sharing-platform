"""把架构设计阶段的 Markdown 事实源转换为课程 Word 提交稿。

用法（需 python-docx，建议 Python 3.10+）：
    python scripts/build-architecture-submission-docx.py
    python scripts/build-architecture-submission-docx.py --only 02
    python scripts/build-architecture-submission-docx.py --package <输出zip路径>

正文以 Markdown 为准；Word 稿为派生物，修改内容应先改 Markdown 再重新生成。
"""

from __future__ import annotations

import argparse
import re
import zipfile
from pathlib import Path

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor


ROOT = Path(__file__).resolve().parents[1]
DIRECTORY = ROOT / "docs/04-架构设计"
SUBMISSION = DIRECTORY / "提交材料"

COURSE = "软件系统分析与设计"
PROJECT = "格物志 SCHOLARIS 学术成果分享平台"
TEAM = "格物志"

MEMBERS = [
    ("24371379", "吴昌骏", "A 组 PR、架构整合与提交材料", "1.015"),
    ("24373150", "雷俊杰", "逻辑架构图与模型归档", "1.015"),
    ("24373146", "林绍宁", "部署拓扑详细说明、ADR", "1.015"),
    ("24371078", "张曹远臻", "系统架构说明书、调研与合并建议", "1.009"),
    ("22376204", "王立斌", "B 组 ADR 与索引", "1.009"),
    ("24373192", "吕海齐", "B 组 PR、系统说明书综合与合并", "1.009"),
    ("24371355", "邹恒洲", "架构调研报告、双组取舍建议", "1.015"),
    ("24373526", "吴文轩", "B 组系统架构说明书与架构图", "0.965"),
    ("24371380", "刘凯文", "B 组逻辑架构图说明与模型归档", "0.965"),
    ("24373343", "刘正阳", "部署拓扑图、说明与绘制清单", "0.983"),
]

DOCUMENTS = [
    ("01", DIRECTORY / "架构调研报告.md", "软件架构调研分析报告", "软件架构调研分析报告",
     "编制：张曹远臻；修改：吕海齐；审核：吴昌骏"),
    ("02", DIRECTORY / "系统架构设计说明书.md", "系统架构设计说明书", "系统架构设计说明书",
     "编制：张曹远臻；修改：吕海齐；审核：吴昌骏"),
    ("05", DIRECTORY / "架构决策记录ADR.md", "架构决策记录（ADR）", "架构决策记录ADR",
     "编制：林绍宁；修改：吕海齐；审核：吴昌骏"),
    ("07", SUBMISSION / "07-组内过程记录.md", "组内过程记录", "组内过程记录",
     "编制：吕海齐；审核：吴昌骏"),
    ("08", SUBMISSION / "08-修改说明与版本记录表.md", "修改说明与版本记录表", "修改说明与版本记录表",
     "编制：吕海齐；审核：吴昌骏"),
    ("09", SUBMISSION / "09-AI使用声明.md", "AI 使用声明", "AI使用声明",
     "编制：吕海齐；审核：吴昌骏"),
    ("10", SUBMISSION / "10-提交材料自查清单.md", "提交材料自查清单", "提交材料自查清单",
     "编制：吕海齐；审核：吴昌骏"),
]

BODY_FONT = ("宋体", "Times New Roman")
HEADING_FONT = "黑体"
MONO_FONT = "等线"


def clear_style_colour(style) -> None:
    """内置标题样式默认带主题蓝色，须移除后统一为黑色。"""
    rpr = style.element.get_or_add_rPr()
    for colour in rpr.findall(qn("w:color")):
        rpr.remove(colour)


def set_style_font(style, east: str, latin: str, size: float, bold: bool | None = None) -> None:
    style.font.name = latin
    style.font.size = Pt(size)
    if bold is not None:
        style.font.bold = bold
    rpr = style.element.get_or_add_rPr()
    fonts = rpr.find(qn("w:rFonts"))
    if fonts is None:
        fonts = OxmlElement("w:rFonts")
        rpr.insert(0, fonts)
    fonts.set(qn("w:ascii"), latin)
    fonts.set(qn("w:hAnsi"), latin)
    fonts.set(qn("w:eastAsia"), east)
    clear_style_colour(style)
    style.font.color.rgb = RGBColor(0x00, 0x00, 0x00)


def setup_styles(document: Document) -> None:
    """统一中文正文与标题字体、行距和段前段后。"""
    section = document.sections[0]
    section.page_width = Cm(21.0)
    section.page_height = Cm(29.7)
    section.top_margin = Cm(2.54)
    section.bottom_margin = Cm(2.54)
    section.left_margin = Cm(2.8)
    section.right_margin = Cm(2.8)

    normal = document.styles["Normal"]
    set_style_font(normal, BODY_FONT[0], BODY_FONT[1], 12)
    normal.paragraph_format.line_spacing = 1.5
    normal.paragraph_format.space_before = Pt(0)
    normal.paragraph_format.space_after = Pt(0)
    normal.paragraph_format.first_line_indent = Pt(24)

    for name, size, before, after in (
        ("Heading 1", 16, 18, 12),
        ("Heading 2", 14, 14, 8),
        ("Heading 3", 12.5, 10, 6),
        ("Heading 4", 12, 8, 4),
    ):
        style = document.styles[name]
        set_style_font(style, HEADING_FONT, HEADING_FONT, size, bold=True)
        style.paragraph_format.space_before = Pt(before)
        style.paragraph_format.space_after = Pt(after)
        style.paragraph_format.first_line_indent = Pt(0)
        style.paragraph_format.line_spacing = 1.4
        style.paragraph_format.keep_with_next = True


def add_page_number_footer(document: Document) -> None:
    paragraph = document.sections[0].footer.paragraphs[0]
    paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
    run = paragraph.add_run()
    for element in ("begin", None, "separate", None, "end"):
        if element is None:
            text = OxmlElement("w:instrText")
            text.set(qn("xml:space"), "preserve")
            text.text = " PAGE "
            run._r.append(text)
        else:
            char = OxmlElement("w:fldChar")
            char.set(qn("w:fldCharType"), element)
            run._r.append(char)


def add_field_paragraph(document: Document, instruction: str, placeholder: str) -> None:
    """插入域（目录/页码）。Word 打开后按 F9 更新即可显示实际页码。"""
    paragraph = document.add_paragraph()
    paragraph.paragraph_format.first_line_indent = Pt(0)
    run = paragraph.add_run()
    begin = OxmlElement("w:fldChar")
    begin.set(qn("w:fldCharType"), "begin")
    run._r.append(begin)
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = instruction
    run._r.append(instr)
    separate = OxmlElement("w:fldChar")
    separate.set(qn("w:fldCharType"), "separate")
    run._r.append(separate)
    run.add_text(placeholder)
    end = OxmlElement("w:fldChar")
    end.set(qn("w:fldCharType"), "end")
    run._r.append(end)


def display_width(text: str) -> int:
    """中文按两个字符宽度估算，用于表格列宽分配。"""
    return sum(2 if ord(char) > 0x2E7F else 1 for char in text)


def fit_table(table, total_cm: float = 15.3) -> None:
    """按内容长度分配列宽，避免窄页下表格溢出。"""
    columns = len(table.columns)
    if not columns:
        return
    weights = []
    for index in range(columns):
        longest = max((display_width(row.cells[index].text) for row in table.rows),
                      default=4)
        weights.append(max(6, min(longest, 60)))
    scale = sum(weights)
    widths = [max(1.7, min(total_cm * weight / scale, 9.0)) for weight in weights]
    factor = total_cm / sum(widths)
    widths = [width * factor for width in widths]

    table.autofit = False
    layout = OxmlElement("w:tblLayout")
    layout.set(qn("w:type"), "fixed")
    table._tbl.tblPr.append(layout)
    for index, width in enumerate(widths):
        table.columns[index].width = Cm(width)
        for cell in table.columns[index].cells:
            cell.width = Cm(width)


def style_table(table, header_rows: int = 1) -> None:
    """全边框表格；表头加粗、浅底纹并跨页重复。"""
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    table.autofit = True
    for row_index, row in enumerate(table.rows):
        for cell in row.cells:
            for paragraph in cell.paragraphs:
                paragraph.paragraph_format.first_line_indent = Pt(0)
                paragraph.paragraph_format.space_before = Pt(2)
                paragraph.paragraph_format.space_after = Pt(2)
                paragraph.paragraph_format.line_spacing = 1.15
                for run in paragraph.runs:
                    run.font.size = Pt(9.5)
                    run.font.name = BODY_FONT[1]
                    run._element.rPr.rFonts.set(qn("w:eastAsia"), BODY_FONT[0])
            if row_index < header_rows:
                shade = OxmlElement("w:shd")
                shade.set(qn("w:val"), "clear")
                shade.set(qn("w:fill"), "E8EDF4")
                cell._tc.get_or_add_tcPr().append(shade)
                for paragraph in cell.paragraphs:
                    for run in paragraph.runs:
                        run.font.bold = True
        if row_index < header_rows:
            tr_pr = row._tr.get_or_add_trPr()
            repeat = OxmlElement("w:tblHeader")
            repeat.set(qn("w:val"), "true")
            tr_pr.append(repeat)


def cover_page(document: Document, title: str, attribution: str,
               version: str, submission_date: str) -> None:
    def centred(text: str, size: float, bold: bool = False, before: float = 0,
                font: str = HEADING_FONT) -> None:
        paragraph = document.add_paragraph()
        paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
        paragraph.paragraph_format.first_line_indent = Pt(0)
        paragraph.paragraph_format.space_before = Pt(before)
        run = paragraph.add_run(text)
        run.font.size = Pt(size)
        run.font.bold = bold
        run.font.name = font
        run._element.rPr.rFonts.set(qn("w:eastAsia"), font)

    centred(COURSE, 16, True, 60)
    centred("课程实践作业 4", 14, False, 10)
    centred(PROJECT, 14, False, 40)
    centred(title, 26, True, 30)
    centred("架构设计阶段", 18, False, 12)
    centred(f"课程名称：{COURSE}", 12, False, 40)
    centred("小组编号：第 17 组", 12, False, 6)
    centred("小组名称：点击输入文字", 12, False, 6)
    centred(f"团队名称：{TEAM}", 12, False, 6)
    centred("指导教师：谭火彬", 12, False, 6)
    centred(f"提交日期：{submission_date}", 12, False, 6)
    centred(f"版本：{version}", 12, False, 6)
    centred(attribution, 12, False, 18)
    centred("二〇二六年十一月", 14, False, 12)
    document.add_page_break()

    heading = document.add_paragraph("项目组成员", style="Heading 1")
    heading.alignment = WD_ALIGN_PARAGRAPH.CENTER
    table = document.add_table(rows=1, cols=4)
    for index, caption in enumerate(("学号", "姓名", "主要承担工作", "作业占比")):
        table.rows[0].cells[index].text = caption
    for post, name, duty, weight in MEMBERS:
        cells = table.add_row().cells
        cells[0].text = post
        cells[1].text = name
        cells[2].text = duty
        cells[3].text = weight
    style_table(table)
    fit_table(table)
    note = document.add_paragraph(
        "说明：学号采用课程模板登记信息；主要承担工作按本阶段提交内容简写；作业占比按组内贡献安排登记，审核与复核不计入。"
    )
    note.paragraph_format.first_line_indent = Pt(0)
    note.paragraph_format.space_before = Pt(6)
    for run in note.runs:
        run.font.size = Pt(10)
    document.add_page_break()

    document.add_paragraph("目录", style="Heading 1")
    add_field_paragraph(document, r'TOC \o "1-3" \h \z \u',
                        "（目录：在 Word/WPS 中全选后按 F9 更新域即可生成）")
    document.add_page_break()


INLINE_LINK = re.compile(r"\[([^\]]*)\]\(([^)]+)\)")
IMAGE = re.compile(r"^!\[([^\]]*)\]\(([^)]+)\)\s*$")


def plain(text: str) -> str:
    """链接转文字；行内代码保留内容并去掉反引号。"""
    text = INLINE_LINK.sub(lambda m: m.group(1), text)
    text = text.replace("`", "")
    return text.replace("**", "").replace("\\", "")


def add_runs(paragraph, text: str, size: float | None = None, bold: bool = False) -> None:
    """按 **加粗** 与 `代码` 切分，保留行内强调。"""
    text = INLINE_LINK.sub(lambda m: m.group(1), text)
    for piece in re.split(r"(\*\*[^*]+\*\*|`[^`]+`)", text):
        if not piece:
            continue
        run = paragraph.add_run()
        if piece.startswith("**") and piece.endswith("**"):
            run.text = piece[2:-2]
            run.font.bold = True
        elif piece.startswith("`") and piece.endswith("`"):
            run.text = piece[1:-1]
            run.font.name = MONO_FONT
            run._element.rPr.rFonts.set(qn("w:eastAsia"), MONO_FONT)
        else:
            run.text = piece.replace("\\", "")
            run.font.bold = bold
        if size is not None:
            run.font.size = Pt(size)


def split_row(line: str) -> list[str]:
    cells = line.strip().strip("|").split("|")
    return [cell.strip() for cell in cells]


def is_separator(line: str) -> bool:
    return bool(re.fullmatch(r"\|[\s:|\-]+\|", line.strip()))


def add_markdown_table(document: Document, rows: list[list[str]]) -> None:
    width = max(len(row) for row in rows)
    table = document.add_table(rows=0, cols=width)
    for source in rows:
        cells = table.add_row().cells
        for index in range(width):
            value = plain(source[index]) if index < len(source) else ""
            cells[index].text = value
    style_table(table)
    fit_table(table)
    spacer = document.add_paragraph()
    spacer.paragraph_format.first_line_indent = Pt(0)
    spacer.paragraph_format.space_before = Pt(0)
    spacer.paragraph_format.space_after = Pt(0)


def add_image(document: Document, base: Path, alt: str, target: str) -> None:
    path = (base / target).resolve()
    if not path.is_file():
        paragraph = document.add_paragraph(f"[缺图：{target}]")
        paragraph.paragraph_format.first_line_indent = Pt(0)
        return
    paragraph = document.add_paragraph()
    paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
    paragraph.paragraph_format.first_line_indent = Pt(0)
    paragraph.paragraph_format.space_before = Pt(6)
    paragraph.add_run().add_picture(str(path), width=Cm(15.2))
    caption = document.add_paragraph()
    caption.alignment = WD_ALIGN_PARAGRAPH.CENTER
    caption.paragraph_format.first_line_indent = Pt(0)
    caption.paragraph_format.space_after = Pt(10)
    run = caption.add_run(plain(alt))
    run.font.size = Pt(10)
    run.font.name = BODY_FONT[1]
    run._element.rPr.rFonts.set(qn("w:eastAsia"), BODY_FONT[0])


def add_code_block(document: Document, lines: list[str]) -> None:
    for line in lines:
        paragraph = document.add_paragraph()
        paragraph.paragraph_format.first_line_indent = Pt(0)
        paragraph.paragraph_format.left_indent = Cm(0.8)
        paragraph.paragraph_format.line_spacing = 1.0
        style = paragraph._p.get_or_add_pPr()
        shade = OxmlElement("w:shd")
        shade.set(qn("w:val"), "clear")
        shade.set(qn("w:fill"), "F4F5F7")
        style.append(shade)
        run = paragraph.add_run(line)
        run.font.size = Pt(9.5)
        run.font.name = MONO_FONT
        run._element.rPr.rFonts.set(qn("w:eastAsia"), MONO_FONT)


def add_paragraph(document: Document, text: str, *, indent: bool = True,
                  size: float = 12, colour: RGBColor | None = None) -> None:
    paragraph = document.add_paragraph()
    if not indent:
        paragraph.paragraph_format.first_line_indent = Pt(0)
    add_runs(paragraph, text, size=size)
    if colour is not None:
        for run in paragraph.runs:
            run.font.color.rgb = colour


def version_meta(source: Path) -> tuple[str, str]:
    """读取 Markdown 版本变更历史最后一行，供封面版本与提交日期使用。"""
    lines = source.read_text(encoding="utf-8-sig").splitlines()
    start = next((i for i, line in enumerate(lines)
                  if line.strip().startswith("| 版本 |") and "提交日期" in line), None)
    if start is None:
        return "v1.0", "2026 年 11 月"
    rows = []
    for line in lines[start + 2:]:
        if not line.strip().startswith("|"):
            break
        cells = [cell.strip() for cell in line.strip().strip("|").split("|")]
        if len(cells) >= 2 and re.match(r"v\d+\.\d+", cells[0]):
            rows.append(cells)
    if not rows:
        return "v1.0", "2026 年 11 月"
    version, date = rows[-1][0], rows[-1][1]
    if re.match(r"\d{4}-\d{2}-\d{2}", date):
        parts = date.split("-")
        date = f"{parts[0]} 年 {parts[1]} 月 {parts[2]} 日"
    return version, date


def convert(source: Path, output: Path, title: str, attribution: str) -> int:
    version, submission_date = version_meta(source)
    lines = source.read_text(encoding="utf-8-sig").splitlines()
    document = Document()
    setup_styles(document)
    add_page_number_footer(document)
    cover_page(document, title, attribution, version, submission_date)

    index = 0
    counted = {"tables": 0, "images": 0, "headings": 0}
    skip_member_level = None
    while index < len(lines):
        line = lines[index]
        stripped = line.strip()

        if skip_member_level is not None:
            heading = re.match(r"^(#{1,4})\s+", stripped)
            if heading and len(heading.group(1)) <= skip_member_level:
                skip_member_level = None
            else:
                index += 1
                continue

        if stripped.startswith("```"):
            fence: list[str] = []
            index += 1
            while index < len(lines) and not lines[index].strip().startswith("```"):
                fence.append(lines[index].rstrip())
                index += 1
            add_code_block(document, fence)
            index += 1
            continue

        image = IMAGE.match(stripped)
        if image:
            add_image(document, source.parent, image.group(1), image.group(2))
            counted["images"] += 1
            index += 1
            continue

        if stripped.startswith("|") and index + 1 < len(lines) and is_separator(lines[index + 1]):
            rows: list[list[str]] = [split_row(stripped)]
            index += 2
            while index < len(lines) and lines[index].strip().startswith("|"):
                rows.append(split_row(lines[index]))
                index += 1
            add_markdown_table(document, rows)
            counted["tables"] += 1
            continue

        heading = re.match(r"^(#{1,4})\s+(.*)$", stripped)
        if heading:
            level = len(heading.group(1))
            text = plain(heading.group(2))
            if skip_member_level is not None and level <= skip_member_level:
                skip_member_level = None
            if text == "项目组成员":
                skip_member_level = level
                index += 1
                continue
            if skip_member_level is not None:
                index += 1
                continue
            paragraph = document.add_paragraph(text, style=f"Heading {level}")
            if level == 1:
                paragraph.alignment = WD_ALIGN_PARAGRAPH.CENTER
            counted["headings"] += 1
            index += 1
            continue

        if stripped.startswith(">"):
            add_paragraph(document, stripped.lstrip("> ").strip(), indent=False,
                          size=10, colour=RGBColor(0x44, 0x44, 0x44))
            index += 1
            continue

        if re.match(r"^[-*]\s+", stripped):
            paragraph = document.add_paragraph()
            paragraph.paragraph_format.first_line_indent = Pt(0)
            paragraph.paragraph_format.left_indent = Cm(0.9)
            add_runs(paragraph, "· " + re.sub(r"^[-*]\s+", "", stripped))
            index += 1
            continue

        numbered = re.match(r"^(\d+)[.、]\s+(.*)$", stripped)
        if numbered:
            paragraph = document.add_paragraph()
            paragraph.paragraph_format.first_line_indent = Pt(0)
            paragraph.paragraph_format.left_indent = Cm(0.9)
            add_runs(paragraph, f"{numbered.group(1)}. {numbered.group(2)}")
            index += 1
            continue

        if not stripped or set(stripped) <= {"-", "*", "_"}:
            index += 1
            continue

        add_paragraph(document, stripped)
        index += 1

    output.parent.mkdir(parents=True, exist_ok=True)
    document.save(output)
    print(f"[OK] {output.relative_to(ROOT).as_posix()} "
          f"(heading {counted['headings']}, table {counted['tables']}, figure {counted['images']})")
    return counted["tables"]


def package(target: Path) -> None:
    """按课程命名规范打包：组号-团队名-架构设计成果.zip。"""
    extra = [
        (DIRECTORY / "model-source/逻辑架构图.png", "03-逻辑架构图-格物志.png"),
        (DIRECTORY / "model-source/第一小组_master_20261109170530.zip",
         "03-逻辑架构图源工程-格物志.zip"),
        (DIRECTORY / "figures/部署架构拓扑图.png", "04-部署架构拓扑图-格物志.png"),
        (DIRECTORY / "sources/第一小组_master_20261109022747.zip",
         "04-部署架构拓扑图源工程-格物志.zip"),
    ]
    target.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as archive:
        for number, _, _, stem, _ in DOCUMENTS:
            path = SUBMISSION / f"{number}-{stem}-{TEAM}.docx"
            if path.is_file():
                archive.write(path, path.name)
        for source, name in extra:
            if source.is_file():
                archive.write(source, name)
    print(f"[OK] {target}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--only", help="只转换指定序号，例如 02")
    parser.add_argument("--package", type=Path, help="生成课程提交 zip 的目标路径")
    args = parser.parse_args()

    for number, source, title, stem, attribution in DOCUMENTS:
        if args.only and args.only != number:
            continue
        output = SUBMISSION / f"{number}-{stem}-{TEAM}.docx"
        convert(source, output, title, attribution)

    if args.package:
        package(args.package)


if __name__ == "__main__":
    main()
