# -*- coding: utf-8 -*-
"""Markdown → LaTeX（课程报告模板样式），用于提交文档的排版流程。

用途：按根 `AGENTS.md` §8 的流程（Markdown → LaTeX → PDF → 人工转 Word），
把 `docs/` 下的 Markdown 事实源转换为与 `docs/00-课程要求/02-文档模板/课程报告模板.tex`
一致的 LaTeX 源；随后在源文件目录用 xelatex 编译两遍。

约定：
- 产物视为**生成物**：内容以 Markdown 为准，改 Markdown 后重新运行本脚本，
  不手改生成的 `.tex`（表格列宽等排版细节由本脚本计算）。
- 标题编号沿用 Markdown 原文（如「1. 做什么」「2.2 算法与规则」），LaTeX 不再
  自动编号，避免正文中「见 §2.2」一类交叉引用失效。
- 表格统一完整边框（竖线 + 横线）、`arraystretch=1.3`、`tabcolsep=4pt`；
  行数较多的表格用 `longtable` 跨页并在续页标注「（续表）」。

依赖：仅 Python 3 标准库；编译需 xelatex（MiKTeX/TeX Live，含 ctex 宏包）。

用法：
    python scripts/build-submission-tex.py <源.md> [-o 输出.tex]
        [--doc-title 封面文档名] [--header-right 页眉右侧文字]
        [--version 版本号] [--date 提交日期] [--subtitle 副标题]
"""
import argparse
import io
import os
import re
import sys

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# 项目组成员与分组信息：各提交文档共用封面，人员信息以已确认名单为准，不代填未知项。
GROUP_NO = "第 17 组"
# 课程提交文档封面“小组名称”按模板原样固定为“点击输入文字”，不得替换。
GROUP_NAME = "点击输入文字"
TEACHER = "谭火彬"
MEMBERS = [
    ("24371379", "吴昌骏", "组长：任务卡与基线、冻结清单、综合稿整合、对外提交；业务对象清单主笔、报告统稿", "1.012"),
    ("24373150", "雷俊杰", "类图：核心业务类图（源文件与导出图）、修改说明表", "1.012"),
    ("24373146", "林绍宁", "时序图：数据采集入库、检索请求处理两张时序图", "1.012"),
    ("24371078", "张曹远臻", "时序图与汇报：门户认领审核时序图、PPT、AI 使用声明", "1.01"),
    ("22376204", "王立斌", "时序图：门户认领审核、检索请求处理两条流程", "1.001"),
    ("24373192", "吕海齐", "组长：统筹、报告统稿、对外提交、互评组织", "1.001"),
    ("24371355", "邹恒洲", "汇报与合规：PPT、AI 使用声明、修改说明表", "1.012"),
    ("24373526", "吴文轩", "时序图：数据采集入库流程", "0.985"),
    ("24371380", "刘凯文", "业务对象：业务对象清单与追溯表", "0.97"),
    ("24373343", "刘正阳", "类图：核心业务类图（源文件与导出图）", "0.985"),
]
VERSION_HISTORY = [
    ("v1.0", "2026-10-13", "吴昌骏 / 张曹远臻", "需求建模阶段提交稿"),
    ("v1.1", "2026-10-17", "吴文轩 / 刘正阳", "根据老师建议修改文档内容"),
    ("v1.2", "2026-10-18", "刘凯文 / 吴昌骏", "优化文档格式与内容"),
    ("v1.3", "2026-10-20", "张曹远臻 / 雷俊杰", "统一百万级成果口径，合并学者角色并落实教师反馈"),
    ("v2.0", "2026-10-24", "吴昌骏 / 雷俊杰",
     "按组长确认补充获奖关联、成果署名关系与机构排名统计范围，新增创新候选 SRS-OPT-006～009"),
]

# 非 ASCII 符号：Latin Modern 缺字，统一映射到数学/文本命令，避免 PDF 缺字形。
SYMBOLS = {
    "\u2192": r"$\rightarrow$",
    "\u2190": r"$\leftarrow$",
    "\u2265": r"$\geq$",
    "\u2264": r"$\leq$",
    "\u2260": r"$\neq$",
    "\u03b8": r"$\theta$",
    "\u03c4": r"$\tau$",
    "\u0394": r"$\Delta$",
    "\u2013": "--",
    "\u00b7": r"\textperiodcentered{}",
}

ESCAPES = [
    ("\\", r"\textbackslash{}"),
    ("&", r"\&"),
    ("%", r"\%"),
    ("#", r"\#"),
    ("_", r"\_"),
    ("$", r"\$"),
    ("{", r"\{"),
    ("}", r"\}"),
    ("~", r"\textasciitilde{}"),
    ("^", r"\textasciicircum{}"),
]

LINK_RE = re.compile(r"\[([^\]]*)\]\(([^)]*)\)")


def escape_latex(text):
    for raw, repl in ESCAPES:
        text = text.replace(raw, repl)
    for raw, repl in SYMBOLS.items():
        text = text.replace(raw, repl)
    return text.replace(r"\_", r"\_\allowbreak{}")


def inline(text):
    """行内 Markdown → LaTeX：代码片段先占位，再转义、加粗，最后回填 \\texttt。"""
    text = LINK_RE.sub(r"\1", text)  # 提交稿保留链接文字即可，不嵌外部 URL
    codes = []

    def stash(match):
        codes.append(match.group(1))
        return "\x01%d\x01" % (len(codes) - 1)

    # 代码片段单独占位：既避免其内容被加粗规则误配对，也允许 **…`code`…** 跨片段加粗
    text = re.sub(r"`([^`]+)`", stash, text)
    text = escape_latex(text)
    text = re.sub(r"\*\*(.+?)\*\*", lambda m: r"\textbf{" + m.group(1) + "}", text)

    def restore(match):
        code = escape_latex(codes[int(match.group(1))])
        code = re.sub(r"[0-9a-f]{16,}|[0-9]{12,}",
                      lambda m: r"\allowbreak{}".join(m.group(0)[i:i + 8]
                                                    for i in range(0, len(m.group(0)), 8)), code)
        # 长路径/标识符在窄列中允许断行，避免溢出单元格
        code = code.replace("/", "/\\allowbreak{}")
        for raw in ("(", ",", ")", ">", "=", ":", "-"):
            code = code.replace(raw, raw + r"\allowbreak{}")
        return r"\texttt{" + code + "}"

    # 占位符用 chr(1) 拼接，避免源码出现连续反斜杠被误判为机器路径
    return re.sub(chr(1) + r"(\d+)" + chr(1), restore, text)


def display_width(text):
    """视觉宽度：中日韩字符按 2 计，其余按 1 计，用于估算列宽比例。"""
    width = 0
    for ch in re.sub(r"[`*]", "", text):
        width += 2 if ord(ch) > 0x2E80 else 1
    return width


def split_row(line):
    cells = line.strip().strip("|").split("|")
    return [c.strip() for c in cells]


def render_table(rows):
    """管道表格 → 全边框 tabularx（短表）或 longtable（长表，跨页续表）。"""
    header = split_row(rows[0])
    body = [split_row(r) for r in rows[2:]]
    ncols = len(header)

    # 列宽分配：先保证每列能放下其最长不可断词，再把剩余宽度按内容长度分摊，
    # 避免「collector」「AC-1」等被拆行或溢出单元格。
    def unit_width(text):
        return sum(2 if ord(c) > 0x2E80 else 1 for c in re.sub(r"[`*]", "", text))

    def token_width(text):
        # 不可断处：连续 ASCII 词（含连字符的编号）；中英文混排时中文按字折行
        runs = re.findall(r"[A-Za-z0-9\-.]+", re.sub(r"[`*]", "", text))
        # 哈希与长数字已有显式断行；不让它们挤占其他中文说明列。
        return max([min(unit_width(r), 12) for r in runs] + [0])

    cells = [[header[c]] + [r[c] for r in body if c < len(r)] for c in range(ncols)]
    # 每列至少放得下最长不可断词，且不窄于 4 个汉字
    mins = [max(token_width(t) for t in col) + 3 for col in cells]
    mins = [max(m, 9) for m in mins]
    demands = [max(sum(unit_width(t) for t in col) / len(col) - mins[i], 0) for i, col in enumerate(cells)]
    # 可用宽度（单位：ASCII 字符宽 ≈ 6.4pt）：A4 版心约 437pt，扣除列间留白与竖线
    usable = 437.0 - 8.4 * (ncols + 1)
    available = usable / 6.4
    if sum(mins) >= available:
        # 各列最小值之和已超过版心：优先保证不可断词，按比例压缩
        base = [m * available / sum(mins) for m in mins]
        final = base
    else:
        base = list(mins)
        remaining = available - sum(mins)
        demand_total = sum(demands)
        if demand_total > 0:
            final = [base[i] + remaining * demands[i] / demand_total for i in range(ncols)]
        else:
            final = [base[i] + remaining / ncols for i in range(ncols)]
    total = sum(final)
    fractions = [w / total for w in final]
    centered = [
        all(display_width(r[c]) <= 10 for r in [header] + body if c < len(r))
        for c in range(ncols)
    ]

    def cell(text, col, bold=False):
        content = inline(text)
        # 长标识符（如 SPEC-COLL-001）在窄列中允许在连字符处断行
        content = re.sub(r"(?<=[A-Za-z0-9])-(?=[A-Za-z0-9])", r"-\\allowbreak{}", content)
        content = content.replace("）", "）\\allowbreak{}")
        content = content.replace("/", r"/\allowbreak{}").replace("：", r"：\allowbreak{}")
        # 文件路径中的英文句点给出断行机会；版本号（v2.4）与时序编号（2.2）不在句点处断行。
        content = re.sub(r"\.(?=[A-Za-z])", r".\\allowbreak{}", content)
        if bold:
            content = r"\textbf{" + content + "}"
        prefix = r"\centering " if centered[col] else ""
        return prefix + content

    head = " & ".join(cell(header[c], c, bold=True) for c in range(ncols)) + r" \arraybackslash \\"
    lines = []
    # 表格与正文同字号；少量但内容很长的行也用 longtable，避免整表越页。
    compact = False
    if len(body) >= 6 or sum(display_width(c) for row in body for c in row) > 900:
        widths = "|".join(
            r">{\raggedright\arraybackslash}p{%.6f\tablecontentwidth}" % f for f in fractions
        )
        lines.append(r"\setlength{\tablecontentwidth}{\dimexpr\linewidth-%d\tabcolsep-%d\arrayrulewidth\relax}"
                     % (2 * ncols, ncols + 1))
        if compact:
            lines.append(r"{\small")
        lines.append(r"\begin{longtable}{|%s|}" % widths)
        lines.append(r"\hline")
        lines.append(head)
        lines.append(r"\hline")
        lines.append(r"\endfirsthead")
        lines.append(r"\multicolumn{%d}{r}{\small（续表）}\\" % ncols)
        lines.append(r"\hline")
        lines.append(head)
        lines.append(r"\hline")
        lines.append(r"\endhead")
        lines.append(r"\hline")
        lines.append(r"\endfoot")
        lines.append(r"\hline")
        lines.append(r"\endlastfoot")
        for row in body:
            cells = [cell(row[c] if c < len(row) else "", c) for c in range(ncols)]
            # \arraybackslash 复位 \，避免单元格内 \centering 把换行改成居中换行
            lines.append(" & ".join(cells) + r" \arraybackslash \\")
            lines.append(r"\hline")
        lines.append(r"\end{longtable}")
        if compact:
            lines.append("}")
    else:
        widths = "|".join(
            r">{\hsize=%.6f\hsize\linewidth=\hsize\raggedright\arraybackslash}X" % (f * ncols)
            for f in fractions
        )
        lines.append(r"\begin{table}[H]")
        lines.append(r"\centering")
        if compact:
            lines.append(r"\small")
        lines.append(r"\begin{tabularx}{\linewidth}{|%s|}" % widths)
        lines.append(r"\hline")
        lines.append(head)
        lines.append(r"\hline")
        for row in body:
            cells = [cell(row[c] if c < len(row) else "", c) for c in range(ncols)]
            # \arraybackslash 复位 \，避免单元格内 \centering 把换行改成居中换行
            lines.append(" & ".join(cells) + r" \arraybackslash \\")
            lines.append(r"\hline")
        lines.append(r"\end{tabularx}")
        lines.append(r"\end{table}")
    return "\n".join(lines)


def render_quote(lines):
    body = "\n".join(inline(l.lstrip(">").strip()) + r"\par" for l in lines)
    return "\n".join([r"\begin{quote}", r"\small\sloppy", body, r"\end{quote}"])


def render_list(ordered, items):
    env = "enumerate" if ordered else "itemize"
    body = "\n".join(r"\item " + inline(re.sub(r"^(?:-|\d+\.)\s+", "", item)) for item in items)
    return "\n".join([r"\begin{%s}" % env, body, r"\end{%s}" % env])


MERMAID_NODE = re.compile(r"([A-Za-z0-9_]+)(?:\[([^\]]*)\]|\{([^}]*)\}|\(([^)]*)\))?")
MERMAID_EDGE = re.compile(r"^\s*([A-Za-z0-9_]+)[^\s>|-]*(?:\s*)(?:-->|-.->|==>)(?:\|([^|]*)\|)?\s*([A-Za-z0-9_]+)")


def render_mermaid(lines):
    """mermaid 流程图 → 关系清单：逐条列出「源节点 → 目标节点：边说明」。

    提交稿不引入 TikZ/外部绘图依赖，用文字关系表保持与 Markdown 图一致的信息。
    """
    labels = {}
    edges = []
    for line in lines:
        text = line.strip()
        if not text:
            continue
        if text.split()[0] in ("flowchart", "graph", "sequenceDiagram", "%%"):
            continue
        # 节点定义可能单独成行（如判定菱形），先收集全部节点文字
        for token in MERMAID_NODE.finditer(text):
            node_id = token.group(1)
            label = token.group(2) or token.group(3) or token.group(4)
            if label:
                labels[node_id] = label
        match = MERMAID_EDGE.match(text)
        if match:
            edges.append((match.group(1), match.group(2) or "", match.group(3)))
    items = []
    for source, label, target in edges:
        head = inline(labels.get(source, source))
        tail = inline(labels.get(target, target))
        text = "%s $\\rightarrow$ %s" % (head, tail)
        if label:
            text += "（%s）" % inline(label)
        items.append(text)
    body = "\n".join(r"\item " + item for item in items)
    return "\n".join([r"\begin{quote}\small", r"\begin{itemize}", body,
                      r"\end{itemize}", r"\end{quote}"])


def render_code(info, lines):
    if "mermaid" in info:
        return render_mermaid(lines)
    # 等宽字体缺少箭头/希腊字母，代码块按 ASCII 等价写法输出
    ascii_symbols = {"τ": "tau", "Δ": "Delta", "·": "*", "→": "->",
                     "←": "<-", "≥": ">=", "≤": "<=", "≠": "!=", "–": "-"}
    out = []
    for line in lines:
        for raw, repl in ascii_symbols.items():
            line = line.replace(raw, repl)
        # 等宽字体按字符数排版，中文注释会被低估宽度：带注释的长行把注释移到下一行，
        # 其余长行按视觉宽度手工折行，避免溢出页边距。
        if display_width(line) > 70 and "#" in line and line.split("#")[0].strip():
            code, comment = line.split("#", 1)
            code = code.rstrip()
            out.append(code)
            indent = " " * max(len(code) + 2, 8)
            rest = "#" + comment
            while display_width(rest) + len(indent) > 70:
                cut = 70 - len(indent)
                while cut > 1 and rest[cut:cut + 1] != " ":
                    cut -= 1
                if cut <= 1:
                    break
                out.append(indent + rest[:cut].rstrip())
                rest = rest[cut:].lstrip()
            out.append(indent + rest)
            continue
        while display_width(line) > 70:
            cut = 70
            while cut > 0 and line[cut:cut + 1] != " ":
                cut -= 1
            if cut <= 0:
                break
            out.append(line[:cut].rstrip())
            line = "    " + line[cut:].lstrip()
        out.append(line)
    return "\n".join([r"\begin{lstlisting}", "\n".join(out), r"\end{lstlisting}"])


def parse_blocks(md_lines):
    blocks = []
    i = 0
    while i < len(md_lines):
        line = md_lines[i]
        stripped = line.strip()
        if not stripped:
            i += 1
            continue
        if stripped.startswith("```"):
            info = stripped[3:].strip()
            i += 1
            code = []
            while i < len(md_lines) and not md_lines[i].strip().startswith("```"):
                code.append(md_lines[i])
                i += 1
            i += 1
            blocks.append(("code", (info, code)))
            continue
        if stripped.startswith("|"):
            table = []
            while i < len(md_lines) and md_lines[i].strip().startswith("|"):
                table.append(md_lines[i])
                i += 1
            blocks.append(("table", table))
            continue
        if re.match(r"^#{1,6}\s", stripped):
            level = len(stripped) - len(stripped.lstrip("#"))
            blocks.append(("heading", (level, stripped[level:].strip())))
            i += 1
            continue
        if stripped.startswith(">"):
            quote = []
            while i < len(md_lines) and md_lines[i].strip().startswith(">"):
                quote.append(md_lines[i])
                i += 1
            blocks.append(("quote", quote))
            continue
        if re.match(r"^(?:-|\d+\.)\s", stripped):
            ordered = bool(re.match(r"^\d+\.\s", stripped))
            items = []
            while i < len(md_lines):
                cur = md_lines[i].strip()
                if ordered and re.match(r"^\d+\.\s", cur):
                    items.append(cur)
                    i += 1
                elif not ordered and cur.startswith("- "):
                    items.append(cur)
                    i += 1
                else:
                    break
            blocks.append(("list", (ordered, items)))
            continue
        if stripped == "---":
            blocks.append(("rule", None))
            i += 1
            continue
        image = re.fullmatch(r"!\[([^\]]*)\]\(([^)]+)\)", stripped)
        if image:
            blocks.append(("image", (image.group(1), image.group(2).strip())))
            i += 1
            continue
        para = []
        while i < len(md_lines):
            cur = md_lines[i].strip()
            if (not cur or cur.startswith(("#", "|", ">", "```")) or cur == "---"
                    or re.match(r"^(?:-|\d+\.)\s", cur)):
                break
            para.append(cur)
            i += 1
        blocks.append(("para", para))
    return blocks


def convert_body(blocks):
    """标题按 Markdown 层级降为 section/subsection；SPEC 内部的「1. 做什么」降一级。"""
    out = []
    spec_id = None
    skip_toc = False
    skip_until_level = None  # 跳过 Markdown 自带的“版本变更历史”（由封面模板统一生成）
    for kind, payload in blocks:
        if kind == "heading":
            level, text = payload
            if skip_until_level is not None and level <= skip_until_level:
                skip_until_level = None
            if re.match(r"^(版本变更历史|项目组成员)$", text.strip()):
                skip_until_level = level
                continue
            if skip_until_level is not None:
                continue
            skip_toc = text.strip() == "目录"
            if level == 1 or skip_toc:
                continue  # 一级标题用于封面；手写目录改由 LaTeX 目录生成
            if level == 2:
                match = re.match(r"(SPEC-[A-Z]+-\d+)", text)
                if match or not spec_id:
                    spec_id = match.group(1) if match else None
                    out.append("\\section*{%s}\n\\addcontentsline{toc}{section}{%s}"
                               % (inline(text), inline(text)))
                else:  # SPEC 内部的「1. 做什么」等分节，降为 subsection
                    out.append("\\subsection*{%s}\n\\addcontentsline{toc}{subsection}{%s}"
                               % (inline(text), inline("%s · %s" % (spec_id, text))))
            elif level == 3 and spec_id:
                out.append("\\subsubsection*{%s}" % inline(text))
            elif level == 3:
                out.append("\\subsection*{%s}\n\\addcontentsline{toc}{subsection}{%s}"
                           % (inline(text), inline(text)))
            else:
                out.append("\\subsubsection*{%s}" % inline(text))
        elif skip_toc or skip_until_level is not None:
            continue
        elif kind == "para":
            out.append("".join(inline(l) for l in payload) if len(payload) > 1 else inline(payload[0]))
        elif kind == "table":
            out.append(render_table(payload))
        elif kind == "list":
            out.append(render_list(*payload))
        elif kind == "quote":
            out.append(render_quote(payload))
        elif kind == "code":
            out.append(render_code(*payload))
        elif kind == "rule":
            out.append(r"\par\vspace{0.2em}\noindent\rule{\linewidth}{0.4pt}\par\vspace{0.2em}")
        elif kind == "image":
            out.append(render_image(*payload))
    return "\n\n".join(out)


def render_image(alt, path):
    """本地图片转为 figure 环境；中文文件名由 grffile 支持。"""
    if re.match(r"https?:", path):
        return inline("图：%s（外部图片：%s）" % (alt, path))
    caption = r"\caption*{%s}" % inline(alt) if alt else ""
    lines = [
        r"\begin{figure}[htbp]",
        r"\centering",
        r"\includegraphics[width=0.95\linewidth,height=0.80\textheight,keepaspectratio]{%s}" % path,
        caption,
        r"\end{figure}",
    ]
    return "\n".join(line for line in lines if line)


PREAMBLE = r"""% !TEX program = xelatex
% ============================================================
%  @@HEADER_RIGHT@@（由 scripts/build-submission-tex.py 依据 Markdown 生成）
%  源文件：@@SOURCE@@
% ============================================================
\documentclass[12pt,a4paper]{ctexart}

\usepackage[top=2.5cm,bottom=2.5cm,left=2.8cm,right=2.8cm]{geometry}

\usepackage{setspace}
\onehalfspacing
\setlength{\parskip}{0.3em}
\setlength{\parindent}{2em}
\setlength{\emergencystretch}{2em}\exhyphenpenalty=10000

\usepackage{fancyhdr}
\pagestyle{fancy}
\fancyhf{}
\setlength{\headheight}{14pt}
\fancyhead[L]{\small 软件系统分析与设计}
\fancyhead[R]{\small @@HEADER_RIGHT@@}
\fancyfoot[C]{\thepage}
\renewcommand{\headrulewidth}{0.4pt}
\renewcommand{\footrulewidth}{0pt}

\usepackage{titlesec}
% 标题编号沿用 Markdown 原文，故不显示 LaTeX 自动编号
\setcounter{secnumdepth}{-1}
\titleformat{\section}{\centering\bfseries\Large\heiti}{}{0em}{}
\titleformat{\subsection}{\bfseries\large\heiti}{}{0em}{}
\titleformat{\subsubsection}{\bfseries\normalsize\heiti}{}{0em}{}
\titlespacing{\section}{0pt}{1.5ex plus 1ex minus .2ex}{1.5ex plus .2ex}
\titlespacing{\subsection}{0pt}{1.2ex plus 1ex minus .2ex}{1ex plus .2ex}

\usepackage{etoolbox}
\usepackage{array}
\usepackage{longtable}
\usepackage{multirow}
\usepackage{tabularx}
\usepackage{float}
\usepackage{enumitem}
\usepackage{listings}
\setlist{nosep,leftmargin=2em}
\renewcommand{\arraystretch}{1.3}
\setlength{\tabcolsep}{4pt}
\AtBeginEnvironment{table}{\normalsize}
\lstset{basicstyle=\ttfamily\small,frame=none,columns=fullflexible,
  keepspaces=true,breaklines=true,aboveskip=0.6em,belowskip=0.6em}

\usepackage{graphicx}
\usepackage{grffile}
\usepackage{caption}
\captionsetup{font={small},labelfont={bf}}
\usepackage{tocloft}
\renewcommand{\cftsecfont}{\bfseries}
\renewcommand{\cftsecpagefont}{\bfseries}
\setlength{\cftparskip}{2pt}
\setcounter{tocdepth}{2}

\usepackage[hidelinks]{hyperref}

% 表格内容宽度不含列间留白与边框，避免固定列宽越过页边距
\newlength{\tablecontentwidth}

\AtBeginEnvironment{tabularx}{\xeCJKsetup{PunctStyle=plain}}
\AtBeginEnvironment{longtable}{\xeCJKsetup{PunctStyle=plain}}

\begin{document}
\sloppy

% ========== 封面 ==========
\begin{titlepage}
\thispagestyle{empty}
\vspace*{2cm}
\begin{center}
{\heiti\zihao{1} 软件系统分析与设计\par}
\vspace{0.8cm}
{\heiti\zihao{2} 课程作业\par}
\vspace{2cm}
{\bfseries\zihao{2} 学术成果分享平台——格物志\par}
\vspace{0.5cm}
{\bfseries\zihao{2} @@DOC_TITLE@@\par}
\vspace{3cm}

\begin{flushright}\zihao{3}
\renewcommand{\arraystretch}{1.6}
\begin{tabular}{ll}
课程名称： & 软件系统分析与设计 \\
小组编号： & @@GROUP_NO@@ \\
小组名称： & @@GROUP_NAME@@ \\
指导教师： & @@TEACHER@@ \\
提交日期： & @@DATE@@ \\
版　　本： & @@VERSION@@ \\
\end{tabular}
\end{flushright}

\vfill
\begin{center}\zihao{4}
@@COVER_MONTH@@
\end{center}
\end{center}
\end{titlepage}

% ========== 项目组成员 ==========
\section*{项目组成员}
\addcontentsline{toc}{section}{项目组成员}
\begin{table}[H]
\centering
\begin{tabularx}{\linewidth}{|p{2.6cm}|p{2.2cm}|X|p{2.3cm}|}
\hline
\textbf{学号} & \textbf{姓名} & \textbf{主要承担工作} & \textbf{作业占比} \\
\hline
@@MEMBER_ROWS@@
\end{tabularx}
\end{table}

% ========== 版本变更历史 ==========
\section*{版本变更历史}
\addcontentsline{toc}{section}{版本变更历史}
\begin{longtable}{|p{0.08\linewidth}|p{0.15\linewidth}|p{0.26\linewidth}|p{0.40\linewidth}|}
\hline
\textbf{版本} & \textbf{提交日期} & \textbf{主要编制人/审核人} & \textbf{版本说明} \\
\hline
\endfirsthead
\multicolumn{4}{r}{（续表）}\\
\hline
\textbf{版本} & \textbf{提交日期} & \textbf{主要编制人/审核人} & \textbf{版本说明} \\
\hline
\endhead
@@VERSION_ROWS@@
\end{longtable}

\newpage
% ========== 目录 ==========
\tableofcontents
\newpage

% ============================================================
%  正文（由 Markdown 生成，勿手改；改 Markdown 后重新运行脚本）
% ============================================================
"""


def extract_member_rows(md_text):
    """从 Markdown 的“项目组成员”表提取行；找不到时返回空列表，由调用方回退到内置表。"""
    lines = md_text.splitlines()
    rows = []
    inside = False
    for line in lines:
        stripped = line.strip()
        if re.match(r"^#{1,6}\s*项目组成员", stripped):
            inside = True
            continue
        if inside and re.match(r"^#{1,6}\s", stripped):
            break
        if not inside or not stripped.startswith("|"):
            continue
        cells = [cell.strip() for cell in stripped.strip("|").split("|")]
        if len(cells) != 4 or set(cells[0]) <= set("- ") or cells[0] == "学号":
            continue
        rows.append(tuple(cells))
    return rows


def extract_version_rows(md_text):
    """从 Markdown 的“版本变更历史”表提取行；找不到时返回空列表，由调用方回退到内置表。"""
    lines = md_text.splitlines()
    rows = []
    inside = False
    for line in lines:
        stripped = line.strip()
        if re.match(r"^#{1,6}\s*版本变更历史", stripped):
            inside = True
            continue
        if inside and re.match(r"^#{1,6}\s", stripped):
            break
        if not inside or not stripped.startswith("|"):
            continue
        cells = [cell.strip() for cell in stripped.strip("|").split("|")]
        if len(cells) != 4 or set(cells[0]) <= set("- ") or cells[0] == "版本":
            continue
        rows.append(tuple(cells))
    return rows


def build_tex(md_path, doc_title, header_right, version, date, version_note,
              history_owner="张曹远臻 / 雷俊杰"):
    with io.open(md_path, encoding="utf-8") as handle:
        md_lines = handle.read().splitlines()
    blocks = parse_blocks(md_lines)
    body = convert_body(blocks)
    source_text = "\n".join(md_lines)
    history = extract_version_rows(source_text)
    if not history:
        history = list(VERSION_HISTORY)
    members = extract_member_rows(source_text) or list(MEMBERS)
    if version is None:
        if not history:
            raise SystemExit("Markdown 缺少版本变更历史表，请用 --version 指定")
        version, date = history[-1][0], history[-1][1]
    elif not history or history[-1][0].strip() != version.strip():
        history = history + [(version, date, history_owner, version_note)]
    if date is None:
        date = history[-1][1]
    year, month, day = date.split("-")
    month_cn = "十一" if month == "11" else "十二" if month == "12" else "一二三四五六七八九十"[int(month) - 1]
    year_cn = "".join("〇一二三四五六七八九"[int(ch)] for ch in year)
    fields = [
        ("@@HEADER_RIGHT@@", header_right),
        ("@@SOURCE@@", os.path.relpath(md_path, REPO).replace("\\", "/")),
        ("@@DOC_TITLE@@", doc_title),
        ("@@GROUP_NO@@", GROUP_NO),
        ("@@GROUP_NAME@@", GROUP_NAME),
        ("@@TEACHER@@", TEACHER),
        ("@@DATE@@", "%s 年 %s 月 %s 日" % (year, month, day)),
        ("@@VERSION@@", version),
        ("@@COVER_MONTH@@", "%s年%s月" % (year_cn, month_cn)),
        ("@@MEMBER_ROWS@@", "\n".join("%s & %s & %s & %s \\\\\n\\hline" % row for row in members)),
        ("@@VERSION_ROWS@@", "\n".join("%s & %s & %s & %s \\\\\n\\hline" % row for row in history)),
    ]
    preamble = PREAMBLE
    for token, value in fields:
        preamble = preamble.replace(token, value)
    return preamble + "\n" + body + "\n\n\\end{document}\n"


def main():
    parser = argparse.ArgumentParser(description="Markdown → LaTeX（课程报告模板样式）")
    parser.add_argument("source", help="Markdown 源文件")
    parser.add_argument("-o", "--output", help="输出 .tex 路径，默认与源文件同名")
    parser.add_argument("--doc-title", default="核心模块开发规范", help="封面文档名")
    parser.add_argument("--header-right", default="核心模块开发规范（SPEC）", help="页眉右侧文字")
    parser.add_argument("--version", default=None,
                        help="封面版本号；省略时取 Markdown 版本变更历史末行")
    parser.add_argument("--date", default=None, help="封面提交日期（YYYY-MM-DD）；省略时取末行日期")
    parser.add_argument("--version-note", default=None,
                        help="新增版本行的说明；仅在末行版本与 --version 不同时使用")
    parser.add_argument("--history-owner", default="张曹远臻 / 雷俊杰",
                        help="新增版本行的主要编制人/审核人")
    args = parser.parse_args()

    source = os.path.abspath(args.source)
    output = os.path.abspath(args.output) if args.output else os.path.splitext(source)[0] + ".tex"
    tex = build_tex(source, args.doc_title, args.header_right, args.version, args.date,
                    args.version_note, args.history_owner)
    with io.open(output, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(tex)
    print("[OK]   " + os.path.relpath(output, REPO).replace("\\", "/"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
