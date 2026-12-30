"""从 Markdown 与课程模板生成同版 LaTeX；编译由命令行 XeLaTeX 完成。"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
FOLDER = ROOT / "docs/05-构件设计/ui"
SOURCE = FOLDER / "UI设计说明书.md"
TEMPLATE = ROOT / "docs/00-课程要求/02-文档模板/课程报告模板.tex"
TITLES = [
    "项目组既有岗位与贡献确认", "用户任务与界面边界", "页面路由与主要出口",
    "视觉角色与验证重点", "成果检索区域与反馈", "学者门户区域与反馈",
    "认领步骤与校验", "认领审核区域与边界", "公共状态与下一步",
    "扩展设计需求追溯", "设备与布局适配", "课程要求与交付位置", "SRS 与界面实现映射"
]

def escape(text: str) -> str:
    substitutions = {"&": r"\&", "%": r"\%", "$": r"\$", "#": r"\#",
                     "_": r"\_", "{": r"\{", "}": r"\}", "~": r"\textasciitilde{}",
                     "^": r"\textasciicircum{}"}
    return "".join(substitutions.get(c, c) for c in text)

def inline(text: str) -> str:
    text = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", r"\1", text)
    text = text.replace("**", "").replace(chr(96), "")
    text = escape(text)
    text = text.replace("≤", r"\(\leq\)").replace("≥", r"\(\geq\)")
    return re.sub(r"([A-Za-z][A-Za-z0-9/:.\-]{12,})",
                  lambda m: m.group(1).replace("/", r"/\allowbreak{}").replace("-", r"-\allowbreak{}"),
                  text)

def cells(line: str) -> list[str]:
    return [inline(c.strip()) for c in line.strip().strip("|").split("|")]

def table(lines: list[str], title: str, index: int) -> str:
    head, rows = cells(lines[0]), [cells(s) for s in lines[2:]]
    n = len(head)
    heading = " & ".join(r"\textbf{" + c + "}" for c in head) + r" \\ \hline" + "\n"
    body = "".join(" & ".join(row) + r" \\ \hline" + "\n" for row in rows)
    pre = ""
    if len(rows) >= 9:
        weights = {2:[.25,.75], 3:[.22,.39,.39],4:[.18,.18,.34,.30]}[n]
        cols = "|"+"|".join(r"p{\dimexpr " + str(w) + r"\textwidth-2\tabcolsep-2\arrayrulewidth\relax}" for w in weights)+"|"
        return pre + r"\begin{longtable}{" + cols + "}\n" + r"\caption{" + title + r"}\\ \hline" + "\n" + heading + r"\endfirsthead" + "\n" + r"\multicolumn{" + str(n) + r"}{c}{表 \thetable\quad " + title + r"（续表）}\\ \hline" + "\n" + heading + r"\endhead" + "\n" + body + r"\end{longtable}" + "\n"
    cols = "|"+"|".join([r">{\raggedright\arraybackslash}X"]*n)+"|"
    return pre + r"\begin{table}[H]\centering\caption{" + title + "}\n" + r"\begin{tabularx}{\textwidth}{" + cols + r"}\hline" + "\n" + heading + body + r"\end{tabularx}\end{table}" + "\n"

def build() -> None:
    markdown = SOURCE.read_text(encoding="utf-8")
    lines = markdown[markdown.index("## 1. "):].splitlines()
    out, idx, i = [], 0, 0
    while i < len(lines):
        line = lines[i].strip()
        if not line:
            out.append("\n"); i += 1; continue
        if line.startswith("|") and i+1 < len(lines) and re.match(r"^\|[ :|\-]+$", lines[i+1]):
            start = i
            while i < len(lines) and lines[i].strip().startswith("|"): i += 1
            idx += 1
            out.append(table(lines[start:i], TITLES[idx-1], idx)); continue
        image = re.match(r"!\[图\s*\d+\s*(.*?)\]\((.*?)\)", line)
        if image:
            title, path = image.groups()
            out.append(r"\begin{figure}[H]\centering\includegraphics[width=\textwidth,height=.62\textheight,keepaspectratio]{" + path + r"}\caption{" + inline(title) + r"}\end{figure}" + "\n"); i += 1; continue
        if line.startswith("### "):
            title = re.sub(r"^\d+\.\d+\s+", "", line[4:])
            out.append(r"\subsection{" + inline(title) + "}\n"); i += 1; continue
        if line.startswith("## "):
            title = line[3:]
            if title.startswith("附录"):
                out.append(r"\appendix\titleformat{\section}{\centering\bfseries\Large\heiti}{附录\thesection}{0.5em}{}" + "\n")
                title = re.sub(r"^附录\s*[A-Z]\s*", "", title)
            else: title = re.sub(r"^\d+\.\s*", "", title)
            out.append(r"\section{" + inline(title) + "}\n"); i += 1; continue
        if line.startswith("- "):
            out.append(r"\begin{itemize}" + "\n")
            while i < len(lines) and lines[i].strip().startswith("- "):
                out.append(r"\item " + inline(lines[i].strip()[2:]) + "\n"); i += 1
            out.append(r"\end{itemize}" + "\n"); continue
        out.append(inline(line) + "\n"); i += 1

    template = TEMPLATE.read_text(encoding="utf-8-sig")
    preamble = template[:template.index(r"\begin{document}")]
    preamble = preamble.replace(r"\fancyhead[R]{\small 文档标题}", r"\fancyhead[R]{\small UI 设计说明书}")
    preamble += "\n" + r"\usepackage{enumitem}\setlist[itemize]{nosep,leftmargin=2em}" + "\n"
    cover_start = template.index(r"\begin{document}")
    member_start = template.index("% ========== 项目组成员 ==========")
    cover = template[cover_start:member_start].replace("文档标题", "UI 设计说明书")
    cover = cover.replace("提交日期： & xxx 年 xx 月 xx 日", "编制日期： & 2026 年 11 月 16 日")
    cover = cover.replace("xxx", "v1.3").replace("二〇二六年十月", "二〇二六年十一月")
    member_end = template.index("% ========== 版本变更历史 ==========")
    members = template[member_start:member_end]
    # 按学号匹配说明书中的成员分工和作业占比，避免依赖表格排序。
    for row in re.findall(r"^\| \d{8} \|.*$", markdown, re.MULTILINE):
        number, name, role, share = cells(row)
        key = f"{number} & {name} & "
        members = members.replace(key + "xxx & xxx", key + f"{role} & {share}")
    if "xxx" in members:
        raise ValueError("课程模板与 UI 说明书的成员信息不一致")
    history = r"""
\section*{版本变更历史}
\addcontentsline{toc}{section}{版本变更历史}
\begin{table}[H]\centering
\begin{tabularx}{\textwidth}{|c|c|X|X|}\hline
\textbf{版本} & \textbf{提交日期} & \textbf{主要编制人/审核人} & \textbf{版本说明}\\\hline
v1.0 & 2026-11-15 & 吴昌骏 / 张曹远臻 & 建立范围、页面信息架构与档案工业风设计\\\hline
v1.1 & 2026-11-15 & 吴昌骏 / 张曹远臻 & 补齐六类核心页面、辅助页面、线框与关键状态流程\\\hline
v1.2 & 2026-11-15 & 吴昌骏 / 张曹远臻 & 补齐响应式、可访问性、需求追溯、截图与机器验证结果\\\hline
v1.3 & 2026-11-16 & 吴昌骏 / 张曹远臻 & 同步品牌首屏、导航、纯纸色背景与当前交付状态\\\hline
\end{tabularx}\end{table}
\newpage
\tableofcontents
\newpage
"""
    final = preamble + cover + members + history + "".join(out) + "\n"+r"\end{document}"+"\n"
    (FOLDER/"UI设计说明书.tex").write_text(final, encoding="utf-8")
    print(f"Generated LaTeX: {idx} tables, 9 figures, version v1.3")

if __name__ == "__main__":
    build()
