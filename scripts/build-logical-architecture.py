"""用公共课程模板转换器生成逻辑架构图详细说明的同版 LaTeX。"""

from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs/04-架构设计/逻辑架构图详细说明.md"
TEMPLATE = ROOT / "docs/00-课程要求/02-文档模板/课程报告模板.tex"
ROLES = {
    "吴昌骏": "A 组前端与 PR 协调（既有岗位）",
    "雷俊杰": "A 组采集（既有岗位）",
    "林绍宁": "A 组测试（既有岗位）",
    "张曹远臻": "A 组后端（既有岗位）",
}


def build_document(source: Path, title: str) -> None:
    """复用已验证的表格排版，避免继承其他阶段的贡献和审核记录。"""
    spec = spec_from_file_location("submission_tex", ROOT / "scripts/build-submission-tex.py")
    if spec is None or spec.loader is None:
        raise RuntimeError("无法加载课程报告转换器")
    renderer = module_from_spec(spec)
    spec.loader.exec_module(renderer)
    # 学号仅复用课程模板已有条目；岗位按名单，不推定本次实际贡献。
    template = TEMPLATE.read_text(encoding="utf-8")
    members = re.findall(r"^(\d+) & ([^&]+) &", template, re.MULTILINE)
    renderer.MEMBERS = [
        (student_id, name.strip(), ROLES[name.strip()], "未单独核算")
        for student_id, name in members if name.strip() in ROLES
    ]
    if len(renderer.MEMBERS) != len(ROLES):
        raise RuntimeError("课程模板缺少 A 组成员条目，请核对名单与模板")

    tex = renderer.build_tex(
        str(source), title, title, None, None, None
    )
    tex = tex.replace("二〇二六年十月", "二〇二六年十一月")
    tex = tex.replace("提交日期： &", "编制日期： &")
    member_start = tex.index("% ========== 项目组成员 ==========")
    history_start = tex.index("% ========== 版本变更历史 ==========")
    member_part = tex[member_start:history_start]
    member_part = re.sub(
        re.escape(r"\begin{tabularx}{\linewidth}{") + r"[^\n]+\n",
        lambda _: r"\begin{tabularx}{\linewidth}{|p{2cm}|p{1.7cm}|X|p{2.1cm}|}" + "\n",
        member_part, count=1,
    )
    member_part = member_part.replace(
        r"\end{table}",
        r"\end{table}" + "\n" + r"\noindent 本表沿用A组既有岗位，贡献占比未单独核算。本稿作者、授权人、复核人均为张曹远臻，所有版本均已复核，依据2026年11月9日用户确认登记。AI仅辅助编写与校核，B组未参与本次编制。",
    )
    tex = tex[:member_start] + member_part + tex[history_start:]
    # 三行版本史按课程要求使用短表 tabularx；长正文表仍由转换器自动跨页。
    history_start = tex.index(r"\begin{longtable}", tex.index("% ========== 版本变更历史 =========="))
    history_end = tex.index(r"\end{longtable}", history_start) + len(r"\end{longtable}")
    history = renderer.extract_version_rows(source.read_text(encoding="utf-8"))
    rows = [r"\noindent", r"\begin{tabularx}{\linewidth}{|p{1.0cm}|p{2.1cm}|p{3.5cm}|X|}", r"\hline",
            r"\textbf{版本} & \textbf{提交日期} & \textbf{主要编制人/审核人} & \textbf{版本说明} \\", r"\hline"]
    for row in history:
        rows.extend([" & ".join(renderer.inline(cell) for cell in row) + r" \\", r"\hline"])
    rows.append(r"\end{tabularx}")
    tex = tex[:history_start] + "\n".join(rows) + tex[history_end:]
    output = source.with_suffix(".tex")
    output.write_text(tex, encoding="utf-8", newline="\n")
    print(f"[OK] {output.relative_to(ROOT).as_posix()}")


if __name__ == "__main__":
    build_document(SOURCE, "逻辑架构图详细说明")
