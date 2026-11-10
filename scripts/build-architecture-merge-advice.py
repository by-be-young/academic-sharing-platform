"""将 A 组架构阶段合并建议派生为课程模板 LaTeX，原图单页横向排版。"""

from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import re
from urllib.parse import quote


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs/04-架构设计/A组逻辑架构分支合并建议.md"


def build_document(source: Path = SOURCE, title: str = "A组架构阶段合并建议", both_groups: bool = False) -> None:
    """复用课程转换器，保留成员表与三行版本表，并直接引用正式原图。"""
    spec = spec_from_file_location("submission_tex", ROOT / "scripts/build-submission-tex.py")
    if spec is None or spec.loader is None:
        raise RuntimeError("无法加载课程报告转换器")
    renderer = module_from_spec(spec)
    spec.loader.exec_module(renderer)
    renderer.MEMBERS = [
        ("24371379", "吴昌骏", "A组前端与PR协调（既有岗位）", "未单独核算"),
        ("24373150", "雷俊杰", "A组采集（既有岗位）", "未单独核算"),
        ("24373146", "林绍宁", "A组测试（既有岗位）", "未单独核算"),
        ("24371078", "张曹远臻", "A组后端；本建议作者、授权人、复核人", "未单独核算"),
    ]
    if both_groups:
        # 十名成员及学号仅沿用课程模板；本稿署名与原图作者记录分开。
        template = (ROOT / "docs/00-课程要求/02-文档模板/课程报告模板.tex").read_text(encoding="utf-8")
        members = re.findall(r"^(\d+) & ([^&]+) &", template, re.MULTILINE)
        renderer.MEMBERS = [(number, name.strip(), "既有A/B组岗位；本稿不重分配", "未单独核算") for number, name in members]
        if len(renderer.MEMBERS) != 10:
            raise ValueError("课程模板成员应为十人，请核对名单")
    if both_groups:
        base_inline = renderer.inline

        def linked_inline(text: str) -> str:
            """双组来源链接锁定提交，PDF中保留可点击的原稿入口。"""
            pieces = []
            cursor = 0
            for match in renderer.LINK_RE.finditer(text):
                pieces.append(base_inline(text[cursor:match.start()]))
                label, target = match.groups()
                if target.startswith(("https://", "http://")):
                    uri = quote(target, safe="/:#?=&%+@")
                    pieces.append(r"\href{\detokenize{" + uri + "}}{" + base_inline(label) + "}")
                else:
                    pieces.append(base_inline(label))
                cursor = match.end()
            pieces.append(base_inline(text[cursor:]))
            return "".join(pieces)

        renderer.inline = linked_inline
    # 原图保留比例独立排版，B组纵向逻辑图使用竖向页。

    def render_image(alt: str, path: str) -> str:
        portrait = "comparison/group-b/逻辑架构图.png" in path
        return "\n".join([
            r"\clearpage" if portrait else r"\clearpage\begin{landscape}",
            r"\begin{figure}[H]\centering",
            r"\includegraphics[width=0.98\linewidth,height=0.83\textheight,keepaspectratio]{" + path + "}",
            r"\caption*{" + renderer.inline(alt) + "}",
            r"\end{figure}",
            r"\clearpage" if portrait else r"\end{landscape}\clearpage",
        ])

    renderer.render_image = render_image
    tex = renderer.build_tex(
        str(source), title, title, None, None, None,
        history_owner="张曹远臻 / 张曹远臻",
    )
    tex = tex.replace("二〇二六年十月", "二〇二六年十一月").replace("提交日期： &", "编制日期： &")
    tex = tex.replace(r"\usepackage{graphicx}", r"\usepackage{graphicx}" + "\n" + r"\usepackage{pdflscape}")
    tex = tex.replace(r"\usepackage[hidelinks]{hyperref}", r"\usepackage[hidelinks]{hyperref}" + "\n"
                      + r"\hypersetup{pdfauthor={张曹远臻},pdftitle={" + title + "}}")
    member_start = tex.index("% ========== 项目组成员 ==========")
    history_start = tex.index("% ========== 版本变更历史 ==========")
    member_part = tex[member_start:history_start]
    member_part = re.sub(
        re.escape(r"\begin{tabularx}{\linewidth}{") + r"[^\n]+\n",
        lambda _: r"\begin{tabularx}{\linewidth}{|p{2cm}|p{1.8cm}|X|p{2.3cm}|}" + "\n", member_part, count=1,
    )
    member_part += (r"\noindent 作者、授权人、复核人均为张曹远臻，所有版本均已复核；"
                    r"依据2026年11月10日用户明确确认登记。成员表沿用既有岗位，不推定个人贡献比例。" + "\n\n")
    tex = tex[:member_start] + member_part + tex[history_start:]
    history_start = tex.index(r"\begin{longtable}", tex.index("% ========== 版本变更历史 =========="))
    history_end = tex.index(r"\end{longtable}", history_start) + len(r"\end{longtable}")
    history = renderer.extract_version_rows(source.read_text(encoding="utf-8"))
    rows = [r"\noindent\begin{tabularx}{\linewidth}{|p{0.9cm}|p{2.2cm}|p{3.6cm}|X|}", r"\hline",
            r"\textbf{版本} & \textbf{提交日期} & \textbf{主要编制人/审核人} & \textbf{版本说明} \\", r"\hline"]
    for row in history:
        rows.extend([" & ".join(renderer.inline(cell) for cell in row) + r" \\", r"\hline"])
    rows.append(r"\end{tabularx}")
    tex = tex[:history_start] + "\n".join(rows) + tex[history_end:]
    output = source.with_suffix(".tex")
    output.write_text(tex, encoding="utf-8", newline="\n")
    print(f"[OK] {output.relative_to(ROOT).as_posix()}")


if __name__ == "__main__":
    build_document()
