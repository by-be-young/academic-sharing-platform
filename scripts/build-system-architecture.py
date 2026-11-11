"""生成系统架构说明书的课程模板 LaTeX 及两张正文说明示意图。"""

from __future__ import annotations

import argparse
from importlib.util import module_from_spec, spec_from_file_location
from math import atan2, cos, sin
import os
from pathlib import Path
import re
import shutil
import subprocess


ROOT = Path(__file__).resolve().parents[1]
DIRECTORY = ROOT / "docs/04-架构设计"
SOURCE = DIRECTORY / "系统架构设计说明书.md"
DIAGRAMS = DIRECTORY / "diagrams"
OWNER = "张曹远臻"


def build_tex() -> None:
    """复用公共课程模板，仅替换本稿成员、日期、署名，不继承历史贡献。"""
    spec = spec_from_file_location("submission_tex", ROOT / "scripts/build-submission-tex.py")
    if spec is None or spec.loader is None:
        raise RuntimeError("无法加载课程报告转换器")
    renderer = module_from_spec(spec)
    spec.loader.exec_module(renderer)
    text = SOURCE.read_text(encoding="utf-8")
    history = renderer.extract_version_rows(text)
    if [row[0] for row in history] != ["v1.0", "v1.1", "v1.2"]:
        raise ValueError("说明书须含四列版本表，按 v1.0、v1.1、v1.2 顺序登记")
    renderer.MEMBERS = [
        ("24371379", "吴昌骏", "A组前端与PR协调（既有岗位）", "本稿不核算"),
        ("24373150", "雷俊杰", "A组采集（既有岗位）", "本稿不核算"),
        ("24373146", "林绍宁", "A组测试（既有岗位）", "本稿不核算"),
        ("24371078", OWNER, "A组后端；原A稿作者，综合修订见记录", "本稿不核算"),
    ]
    tex = renderer.build_tex(
        str(SOURCE), "系统架构设计说明书", "系统架构设计说明书", None, None, None,
        history_owner=f"{OWNER} / {OWNER}",
    )
    tex = tex.replace("二〇二六年十月", "二〇二六年十一月")
    tex = tex.replace("提交日期： &", "编制日期： &")
    tex = tex.replace(r"\usepackage[hidelinks]{hyperref}",
                      r"\usepackage[hidelinks]{hyperref}" + "\n"
                      + r"\hypersetup{pdfauthor={张曹远臻},pdftitle={系统架构设计说明书}}")
    member_start = tex.index("% ========== 项目组成员 ==========")
    history_start = tex.index("% ========== 版本变更历史 ==========")
    member_part = tex[member_start:history_start]
    member_part = re.sub(
        re.escape(r"\begin{tabularx}{\linewidth}{") + r"[^\n]+\n",
        lambda _: r"\begin{tabularx}{\linewidth}{|p{2cm}|p{1.8cm}|X|p{2.6cm}|}" + "\n",
        member_part, count=1,
    )
    member_part += (
        r"\noindent 原A稿作者张曹远臻，审核人吴昌骏；本轮综合修订待人工评审。" + "\n\n"
        + r"\noindent 成员表沿用原A稿岗位；B组来源和本轮修改见正文，不核算个人贡献。" + "\n\n"
    )
    tex = tex[:member_start] + member_part + tex[history_start:]
    history_start = tex.index("% ========== 版本变更历史 ==========")
    history_end = tex.index(r"\newpage", history_start)
    rows = "\n".join(
        " & ".join(renderer.inline(cell) for cell in row) + r" \\" + "\n" + r"\hline"
        for row in history
    )
    short_history = "\n".join([
        "% ========== 版本变更历史 ==========",
        r"\section*{版本变更历史}",
        r"\addcontentsline{toc}{section}{版本变更历史}",
        r"\noindent\begin{tabularx}{\linewidth}{|p{0.9cm}|p{2.2cm}|p{4cm}|X|}",
        r"\hline",
        r"\textbf{版本} & \textbf{提交日期} & \textbf{主要编制人/审核人} & \textbf{版本说明} \\",
        r"\hline", rows, r"\end{tabularx}", "", "",
    ])
    tex = tex[:history_start] + short_history + tex[history_end:]
    # 插图固定在对应说明处，避免部署图漂移到安全治理章节之后。
    tex = tex.replace(r"\begin{figure}[htbp]", r"\begin{figure}[H]")
    for caption in ("系统逻辑架构", "一期华为云部署"):
        tex = tex.replace(r"\caption*{" + caption + "}" + "\n", "")
    # 长表前仅在剩余空间不足时换页，兼顾标题连排与页面利用率。
    reserve = (
        r"\par\begingroup\dimen0=\pagegoal\advance\dimen0 by-\pagetotal"
        r"\ifdim\dimen0<14\baselineskip\newpage\fi\endgroup" + "\n"
    )
    for heading in ("4. 服务划分与通信设计", "9. 容错、备份与恢复",
                    "11. 需求分析到架构的追溯", "12. 验证方案与交付状态"):
        tex = tex.replace(r"\section*{" + heading + "}", reserve + r"\section*{" + heading + "}")
    # 公共模板原有版本历史后的另页命令保留，修订记录由 Markdown 正文生成。
    output = SOURCE.with_suffix(".tex")
    output.write_text(tex, encoding="utf-8", newline="\n")
    print(f"[OK] {output.relative_to(ROOT).as_posix()}")


def build_diagrams() -> None:
    """用矢量画布绘制说明示意，不伪装为 CodeArts Modeling 正式模型。"""
    from reportlab.pdfbase import pdfmetrics
    from reportlab.pdfbase.cidfonts import UnicodeCIDFont
    from reportlab.pdfbase.ttfonts import TTFont
    from reportlab.pdfgen import canvas

    # 从运行环境定位可嵌入字体；无系统字体时使用 ReportLab 的中文 CID 字体。
    windows_directory = os.environ.get("WINDIR")
    system_font = Path(windows_directory) / "Fonts/msyh.ttc" if windows_directory else None
    if system_font is not None and system_font.is_file():
        pdfmetrics.registerFont(TTFont("DiagramChinese", str(system_font)))
        font_name = "DiagramChinese"
    else:
        pdfmetrics.registerFont(UnicodeCIDFont("STSong-Light"))
        font_name = "STSong-Light"
    DIAGRAMS.mkdir(parents=True, exist_ok=True)
    ink, blue, green = "#243349", "#2C6691", "#2C776D"
    pale, border = "#F3F6FA", "#CAD3DF"

    def label(c, x: float, y: float, lines: str, size: float = 17,
              color: str = ink) -> None:
        """中文标签居中排布，避免依赖机器字体绝对路径。"""
        c.setFillColor(color)
        c.setFont(font_name, size)
        for index, line in enumerate(lines.split("\n")):
            c.drawCentredString(x, y - index * (size + 5), line)

    def box(c, x: float, y: float, w: float, h: float, text: str,
            fill: str = "#FFFFFF", size: float = 17) -> None:
        c.setFillColor(fill)
        c.setStrokeColor(border)
        c.setLineWidth(1.1)
        c.roundRect(x, y, w, h, 7, fill=1, stroke=1)
        count = len(text.split("\n"))
        label(c, x + w / 2, y + h / 2 + (count - 1) * (size + 5) / 2 - size / 3,
              text, size)

    def arrow(c, points: list[tuple[float, float]], color: str = blue,
              dashed: bool = False) -> None:
        """折线箭头以终点方向绘制三角形，数据供给使用虚线。"""
        c.setStrokeColor(color)
        c.setFillColor(color)
        c.setLineWidth(1.9)
        c.setDash(6, 4) if dashed else c.setDash()
        path = c.beginPath()
        path.moveTo(*points[0])
        for point in points[1:]:
            path.lineTo(*point)
        c.drawPath(path)
        c.setDash()
        a, b = points[-2], points[-1]
        angle = atan2(b[1] - a[1], b[0] - a[0])
        path = c.beginPath()
        path.moveTo(*b)
        for offset in (2.6, -2.6):
            path.lineTo(b[0] + 8 * cos(angle + offset), b[1] + 8 * sin(angle + offset))
        path.close()
        c.drawPath(path, fill=1, stroke=0)

    logical = DIAGRAMS / "system-logical.pdf"
    c = canvas.Canvas(str(logical), pagesize=(840, 660))
    c.setTitle("系统逻辑架构说明示意")
    c.setAuthor(OWNER)
    label(c, 420, 630, "系统逻辑架构：五层职责与两条主线", 23)
    layers = [(515, 82, "L5\n展现层"), (411, 84, "L4\n服务层"),
              (276, 115, "L3\n存储层"), (158, 94, "L2\n处理层"),
              (54, 82, "L1\n采集层")]
    for y, h, name in layers:
        box(c, 18, y, 804, h, "", pale)
        label(c, 61, y + h / 2 + 8, name, 17)
    box(c, 116, 534, 296, 46, "WEB 学术门户")
    box(c, 440, 534, 352, 46, "ADMINWEB 管理端")
    box(c, 116, 431, 135, 46, "GW 网关")
    box(c, 277, 424, 300, 60, "AUTH / SCHOLAR / OUTPUT / ADMIN\n认证、门户认领、成果、管理", size=15)
    box(c, 605, 424, 187, 60, "SEARCH / STATS\n检索与统计查询", size=16)
    arrow(c, [(264, 534), (264, 504), (184, 504), (184, 477)])
    arrow(c, [(616, 534), (616, 504), (184, 504)])
    arrow(c, [(251, 454), (277, 454)])
    arrow(c, [(237, 477), (237, 490), (699, 490), (699, 484)])
    box(c, 116, 316, 178, 53, "MySQL 业务事实\n同事务 Outbox", size=17)
    box(c, 322, 316, 97, 53, "MQ\n事件缓冲", size=17)
    box(c, 448, 316, 161, 53, "ES 派生检索\n读别名/物理写", size=17)
    box(c, 637, 316, 155, 53, "统计自有视图\n口径与时点", size=17)
    label(c, 300, 289, "OBS：原始快照", 16)
    label(c, 665, 289, "Redis：可重建缓存", 16)
    arrow(c, [(294, 342), (322, 342)])
    arrow(c, [(699, 424), (699, 396), (529, 396), (529, 369)])
    arrow(c, [(740, 424), (740, 396), (715, 396), (715, 369)])
    box(c, 116, 178, 178, 52, "CLEAN / DEDUP\n清洗、去重、消歧", size=16)
    box(c, 322, 178, 97, 52, "MERGE\n事实归并", size=16)
    box(c, 448, 178, 161, 52, "INDEX\n索引构建", size=17)
    box(c, 637, 178, 155, 52, "ANALYTICS\n离线统计分析", size=16)
    arrow(c, [(294, 204), (322, 204)])
    arrow(c, [(370, 230), (370, 265), (205, 265), (205, 316)])
    arrow(c, [(419, 329), (432, 329), (432, 204), (448, 204)])
    arrow(c, [(529, 230), (529, 316)])
    arrow(c, [(205, 316), (205, 260), (715, 260), (715, 230)], green, True)
    label(c, 628, 263, "发布供给", 14, green)
    arrow(c, [(755, 230), (755, 316)], green, True)
    box(c, 116, 73, 178, 46, "SCHED 调度/状态机", size=16)
    box(c, 322, 73, 216, 46, "四类成果来源适配器", size=17)
    box(c, 566, 68, 226, 56, "SNAPSHOT 快照保存\n写 OBS；供 ETL 读取", size=16)
    arrow(c, [(294, 96), (322, 96)])
    arrow(c, [(538, 96), (566, 96)])
    arrow(c, [(679, 124), (679, 145), (205, 145), (205, 178)])
    label(c, 420, 28, "蓝线：调用/数据生产；绿虚线：受控数据供给。说明示意，非正式建模图。", 16)
    c.showPage()
    c.save()

    deployment = DIAGRAMS / "system-deployment.pdf"
    c = canvas.Canvas(str(deployment), pagesize=(840, 620))
    c.setTitle("一期华为云部署说明示意")
    c.setAuthor(OWNER)
    label(c, 420, 590, "一期华为云：单节点 ECS 与受控存储访问", 23)
    box(c, 205, 132, 617, 421, "", pale)
    label(c, 510, 526, "华为云 VPC / 受控网络边界", 20)
    box(c, 226, 157, 303, 339, "", "#E7EFF7")
    label(c, 377, 469, "单 ECS（Linux）", 21)
    box(c, 247, 397, 261, 43, "反向代理：公网 HTTPS 443", size=16)
    box(c, 247, 323, 261, 54, "网关 + Java 业务模块\n按逻辑边界渐进拆分", size=17)
    box(c, 247, 248, 261, 54, "Python 采集/ETL/分析\n独立工作进程", size=17)
    box(c, 247, 180, 261, 44, "Redis / MQ 同机部署", size=17)
    box(c, 571, 350, 226, 95, "RDS for MySQL\n业务事实 + Outbox\n内网受控访问", size=18)
    box(c, 571, 205, 226, 95, "CSS / Elasticsearch\n派生检索与读别名\n内网受控访问", size=18)
    box(c, 18, 398, 159, 71, "用户浏览器\n唯一公网入站 443", size=17)
    arrow(c, [(177, 419), (247, 419)])
    arrow(c, [(377, 397), (377, 377)])
    # 共用连线仅表示各域授权访问，不意味着同机模块共享业务表所有权。
    arrow(c, [(508, 350), (548, 350)])
    arrow(c, [(508, 275), (548, 275)])
    c.setStrokeColor(blue)
    c.setLineWidth(1.9)
    c.line(548, 252, 548, 397)
    arrow(c, [(548, 397), (571, 397)])
    arrow(c, [(548, 252), (571, 252)])
    box(c, 18, 244, 159, 72, "准入公开来源\n限速与许可约束", size=17)
    arrow(c, [(247, 275), (177, 275)], green)
    label(c, 137, 219, "采集器主动外连", 16, green)
    box(c, 355, 24, 442, 78, "区域级 OBS（VPC 边界之外）\n原始快照、归档、授权材料；凭据与访问策略控制", size=17)
    arrow(c, [(490, 248), (516, 248), (516, 112), (540, 112), (540, 102)], green)
    label(c, 601, 115, "受控 HTTPS", 16, green)
    label(c, 420, 5, "单 ECS 不构成跨节点高可用；本图为目标部署说明示意。", 15)
    c.showPage()
    c.save()

    poppler = shutil.which("pdftoppm")
    if not poppler:
        raise RuntimeError("缺少 pdftoppm，无法从图示 PDF 生成正文 PNG")
    for pdf in (logical, deployment):
        subprocess.run([poppler, "-r", "150", "-png", "-singlefile", str(pdf),
                        str(pdf.with_suffix(""))], check=True)
        print(f"[OK] {pdf.relative_to(ROOT).as_posix()} / {pdf.with_suffix('.png').name}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--tex-only", action="store_true", help="只生成课程模板 LaTeX")
    group.add_argument("--diagrams-only", action="store_true", help="只生成两张说明示意图")
    args = parser.parse_args()
    if not args.tex_only:
        build_diagrams()
    if not args.diagrams_only:
        build_tex()


if __name__ == "__main__":
    main()
