# -*- coding: utf-8 -*-
"""核心业务类图渲染脚本（版式定稿，2026-10-29）。

语义来源：docs/03-需求分析/A组-业务对象清单.md、03-需求分析报告.md §3。
本脚本只负责确定性版式：类框位置、属性行、关系走线与多重性，
不生成新的业务规则；改类或改属性时同步修改 CLASSES/RELATIONS。

审计记录、统计快照对业务对象的引用按报告 §3.2 用虚线依赖表达，箭头指向被记录/被统计对象。

用法：python render_class_diagram.py <输出.png>
"""
import sys

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import Polygon, Rectangle
from matplotlib.lines import Line2D

W, H = 17.0, 11.8
BOX_W = 2.30
TITLE_H = 0.30
LINE_H = 0.165
SEP_H = 0.08
PAD = 0.06

plt.rcParams["font.sans-serif"] = ["Microsoft YaHei", "SimHei", "DejaVu Sans"]
plt.rcParams["axes.unicode_minus"] = False

# name: (x_left, y_top, attrs, methods)
CLASSES = {
    "审计记录": (0.30, 0.70, ["审计标识", "操作类型", "操作对象", "操作时间", "操作结果", "追踪标识"], ["查询操作轨迹()"]),
    "处理批次": (0.30, 3.60, ["批次标识", "批次状态", "输入记录数", "成功记录数", "拒绝记录数", "待治理记录数", "变更记录数", "开始时间", "结束时间"], ["执行清洗去重消歧()", "生成处理结果()"]),
    "统计快照": (0.30, 7.05, ["快照标识", "统计范围", "口径版本", "统计时间点", "刷新状态", "指标结果"], ["生成快照()", "查询快照()"]),
    "认领审核记录": (3.00, 0.70, ["审核标识", "审核决定", "审核理由", "审核时间", "审核依据清单"], ["通过申请()", "驳回申请()"]),
    "认领申请": (3.00, 2.95, ["申请标识", "申请状态", "提交时间", "需等标识", "前序申请标识", "申请人账号"], ["提交申请()", "补充申请条件()", "查看审核结果()"]),
    "机构": (3.00, 6.35, ["机构标识", "名称", "名称别名"], ["维护别名()"]),
    "学者": (5.55, 0.95, ["学者标识", "姓名", "姓名形式", "简介", "研究领域", "可用外部标识", "认领资格状态"], ["更新档案()", "查看门户()"]),
    "署名关系": (5.55, 4.10, ["作者顺序", "作者角色"], ["关联学者与成果()", "调整作者顺序()"]),
    "学术领域": (5.55, 6.35, ["领域标识", "名称", "层级", "版本", "主标签标记"], ["查询子领域()"]),
    "学术成果": (8.55, 0.95, ["成果标识", "标题", "摘要", "成果类型", "发表或授予时间", "成果状态"], ["更新公共信息()", "查看来源追溯()"]),
    "数据治理项": (8.55, 3.60, ["治理项标识", "问题类型", "处理状态", "判定依据", "处理结果"], ["查看处理依据()", "记录处理结果()"]),
    "更新记录": (8.55, 6.35, ["更新标识", "更新时间", "变更对象", "变更摘要"], ["记录变更()"]),
    "获奖": (11.35, 0.55, ["奖项名称", "奖项等级", "授奖组织", "获奖年份"], ["更新获奖信息()"]),
    "科研项目": (11.35, 2.45, ["项目编号", "项目类别", "负责人", "依托机构", "开始日期", "结束日期"], ["更新项目信息()"]),
    "专利": (11.35, 4.55, ["专利号", "专利类型", "发明人", "申请人", "申请日期", "授权日期", "法律状态"], ["更新专利信息()"]),
    "论文": (11.35, 6.95, ["数字对象标识", "期刊或会议", "卷期", "页码", "摘要", "关键词", "可用引用指标"], ["更新论文信息()"]),
    "数据源": (14.15, 0.55, ["来源标识", "名称", "域名", "允许爬取标记", "许可信息", "请求速率限制"], ["检查准入条件()"]),
    "采集任务": (14.15, 2.85, ["任务标识", "任务状态", "开始时间", "结束时间", "处理结果摘要"], ["启动()", "停止()", "重试()"]),
    "采集分片": (14.15, 5.25, ["分片标识", "游标", "分片状态", "重试次数", "成功数量", "失败数量"], ["保存断点()", "记录失败()"]),
    "来源引用": (14.15, 7.65, ["引用标识", "来源名称", "外部记录标识", "引用地址", "引用时间"], ["追溯来源()"]),
}


def height_of(attrs, methods):
    return TITLE_H + len(attrs) * LINE_H + SEP_H + len(methods) * LINE_H + PAD


BOXES = {}
for name, (x, y, attrs, methods) in CLASSES.items():
    BOXES[name] = dict(x=x, y=y, w=BOX_W, h=height_of(attrs, methods), attrs=attrs, methods=methods)


def X(name, side, frac=0.5):
    b = BOXES[name]
    if side in ("L", "R"):
        return b["x"] if side == "L" else b["x"] + b["w"]
    return b["x"] + frac * b["w"]


def Y(name, side, frac=0.5):
    b = BOXES[name]
    if side in ("T", "B"):
        return b["y"] if side == "T" else b["y"] + b["h"]
    return b["y"] + frac * b["h"]


def P(name, side, frac=0.5):
    return (X(name, side, frac), Y(name, side, frac))


def draw_box(ax, name):
    b = BOXES[name]
    x, y, w, h = b["x"], b["y"], b["w"], b["h"]
    ax.add_patch(Rectangle((x, y), w, h, facecolor="#FFFDF5", edgecolor="#333333", linewidth=0.9, zorder=3))
    ax.add_patch(Rectangle((x, y), w, TITLE_H, facecolor="#F2E6C9", edgecolor="#333333", linewidth=0.9, zorder=4))
    ax.text(x + w / 2, y + TITLE_H / 2, name, ha="center", va="center",
            fontsize=8.6, fontweight="bold", zorder=5)
    yy = y + TITLE_H + 0.03
    for attr in b["attrs"]:
        ax.text(x + 0.10, yy + LINE_H / 2, "+ " + attr, ha="left", va="center", fontsize=7.0, zorder=5)
        yy += LINE_H
    yy += SEP_H * 0.35
    ax.plot([x + 0.06, x + w - 0.06], [yy, yy], color="#666666", linewidth=0.6, zorder=5)
    yy += SEP_H * 0.65
    for m in b["methods"]:
        ax.text(x + 0.10, yy + LINE_H / 2, "+ " + m, ha="left", va="center", fontsize=7.0, zorder=5)
        yy += LINE_H


def polyline(ax, pts, dashed=False, color="#333333", lw=0.9):
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    ax.add_line(Line2D(xs, ys, color=color, linewidth=lw, zorder=2,
                       linestyle=(0, (4, 2.5)) if dashed else "-"))


def arrow_head(ax, p_from, p_to, kind, color="#333333"):
    (x1, y1), (x2, y2) = p_from, p_to
    dx, dy = x2 - x1, y2 - y1
    length = (dx * dx + dy * dy) ** 0.5 or 1.0
    ux, uy = dx / length, dy / length
    px, py = -uy, ux
    if kind == "open":
        size, half = 0.13, 0.055
        ax.add_line(Line2D([x2, x2 - ux * size + px * half], [y2, y2 - uy * size + py * half], color=color, linewidth=0.9, zorder=2))
        ax.add_line(Line2D([x2, x2 - ux * size - px * half], [y2, y2 - uy * size - py * half], color=color, linewidth=0.9, zorder=2))
    elif kind == "triangle":
        size, half = 0.16, 0.085
        ax.add_patch(Polygon([(x2, y2), (x2 - ux * size + px * half, y2 - uy * size + py * half),
                              (x2 - ux * size - px * half, y2 - uy * size - py * half)],
                             closed=True, facecolor="white", edgecolor=color, linewidth=0.9, zorder=2))
    elif kind == "diamond":
        size, half = 0.11, 0.07
        ax.add_patch(Polygon([(x2, y2), (x2 - ux * size + px * half, y2 - uy * size + py * half),
                              (x2 - ux * size * 1.8, y2 - uy * size * 1.8),
                              (x2 - ux * size - px * half, y2 - uy * size - py * half)],
                             closed=True, facecolor=color, edgecolor=color, linewidth=0.9, zorder=2))


def label(ax, x, y, text, size=6.8, rot=0):
    ax.text(x, y, text, ha="center", va="center", fontsize=size, rotation=rot, zorder=6,
            bbox=dict(boxstyle="round,pad=0.12", facecolor="white", edgecolor="none", alpha=0.9))


def multi(ax, x, y, text, size=7.0):
    ax.text(x, y, text, ha="center", va="center", fontsize=size, zorder=6,
            bbox=dict(boxstyle="round,pad=0.10", facecolor="white", edgecolor="none", alpha=0.9))


def main(out_path):
    fig, ax = plt.subplots(figsize=(W, H))
    ax.set_xlim(0, W)
    ax.set_ylim(H, 0)
    ax.axis("off")

    # ---------------- 采集链路 ----------------
    polyline(ax, [P("数据源", "B", 0.5), P("采集任务", "T", 0.5)])
    label(ax, X("数据源", "B") + 0.44, (Y("数据源", "B") + Y("采集任务", "T")) / 2, "任务来源")
    multi(ax, X("数据源", "B") - 0.13, Y("数据源", "B") + 0.14, "1")
    multi(ax, X("采集任务", "T") - 0.19, Y("采集任务", "T") - 0.14, "0..*")

    polyline(ax, [P("采集任务", "B", 0.5), P("采集分片", "T", 0.5)])
    arrow_head(ax, P("采集分片", "T", 0.5), (X("采集任务", "B"), Y("采集任务", "B") + 0.24), "diamond")
    label(ax, X("采集任务", "B") + 0.42, (Y("采集任务", "B") + Y("采集分片", "T")) / 2, "拆分执行")
    multi(ax, X("采集任务", "B") - 0.13, Y("采集任务", "B") + 0.14, "1")
    multi(ax, X("采集分片", "T") - 0.19, Y("采集分片", "T") - 0.14, "1..*")

    polyline(ax, [P("采集分片", "B", 0.5), P("来源引用", "T", 0.5)])
    label(ax, X("采集分片", "B") + 0.40, (Y("采集分片", "B") + Y("来源引用", "T")) / 2, "采集得到")

    polyline(ax, [P("数据源", "L", 0.45), (13.92, Y("数据源", "L", 0.45)),
                  (13.92, Y("来源引用", "L", 0.35)), P("来源引用", "L", 0.35)])
    label(ax, 13.62, 5.0, "提供记录", rot=90)

    # ---------------- 处理与来源 ----------------
    polyline(ax, [P("处理批次", "R", 0.30), (2.80, Y("处理批次", "R", 0.30)),
                  (2.80, 5.30), (8.42, 5.30), (8.42, 4.60), P("数据治理项", "L", 0.62)])
    label(ax, 3.85, 5.30 - 0.16, "产生待处理项")
    multi(ax, 2.92, 4.95, "1")
    multi(ax, 8.30, 4.45, "0..*")

    polyline(ax, [P("处理批次", "L", 0.62), (0.18, Y("处理批次", "L", 0.62)),
                  (0.18, 10.30), (15.55, 10.30), P("来源引用", "B", 0.35)])
    label(ax, 6.4, 10.30 - 0.16, "处理输入")

    polyline(ax, [P("学术成果", "L", 0.28), (7.98, Y("学术成果", "L", 0.28)),
                  (7.98, 10.62), (14.70, 10.62), P("来源引用", "B", 0.20)])
    arrow_head(ax, (7.98, Y("学术成果", "L", 0.28)), P("学术成果", "L", 0.28), "diamond")
    label(ax, 11.4, 10.62 - 0.16, "形成来源引用")
    multi(ax, 8.40, 1.20, "1")
    multi(ax, 14.58, 10.42, "1..*")

    polyline(ax, [P("数据治理项", "R", 0.55), (10.94, Y("数据治理项", "R", 0.55)),
                  (10.94, 9.92), (14.72, 9.92), P("来源引用", "B", 0.62)])
    label(ax, 12.7, 9.92 - 0.16, "涉及来源操作")

    # ---------------- 成果与署名 ----------------
    polyline(ax, [P("学术成果", "B", 0.42), P("数据治理项", "T", 0.42)])
    label(ax, X("学术成果", "B", 0.42) + 0.42, (Y("学术成果", "B") + Y("数据治理项", "T")) / 2, "涉及成果")

    polyline(ax, [P("数据治理项", "L", 0.25), (8.24, Y("数据治理项", "L", 0.25)),
                  (8.24, Y("学者", "R", 0.60)), P("学者", "R", 0.60)])
    label(ax, 8.06, 3.2, "涉及学者", rot=90)

    polyline(ax, [P("学术成果", "L", 0.15), (8.46, Y("学术成果", "L", 0.15)),
                  (8.46, Y("署名关系", "R", 0.30)), P("署名关系", "R", 0.30)])
    label(ax, 8.30, 2.55, "包含署名", rot=90)
    multi(ax, 8.62, 1.05, "1")
    multi(ax, 8.32, 4.42, "0..*")

    polyline(ax, [P("学者", "B", 0.55), P("署名关系", "T", 0.55)])
    label(ax, X("学者", "B", 0.55) + 0.38, (Y("学者", "B") + Y("署名关系", "T")) / 2, "参与署名")
    multi(ax, X("学者", "B", 0.55) - 0.14, Y("学者", "B") + 0.13, "0..*")
    multi(ax, X("署名关系", "T", 0.55) - 0.14, Y("署名关系", "T") - 0.13, "0..*")

    polyline(ax, [P("机构", "T", 0.55), (4.15, 5.60), (6.10, 5.60), P("署名关系", "B", 0.55)])
    label(ax, 5.1, 5.60 - 0.16, "署名单位")
    multi(ax, 4.32, 5.78, "1")
    multi(ax, 6.28, 5.52, "0..*")

    polyline(ax, [P("学者", "L", 0.55), (5.38, Y("学者", "L", 0.55)),
                  (5.38, 6.05), (3.80, 6.05), P("机构", "T", 0.32)])
    label(ax, 4.55, 6.05 - 0.16, "任职关系")
    multi(ax, 5.24, 2.30, "0..*")
    multi(ax, 3.96, 6.22, "0..*")

    polyline(ax, [P("学术成果", "L", 0.62), (8.10, Y("学术成果", "L", 0.62)),
                  (8.10, 5.92), (6.75, 5.92), P("学术领域", "T", 0.52)])
    label(ax, 7.40, 5.92 - 0.16, "按领域分类")
    multi(ax, 8.26, 2.30, "0..*")

    polyline(ax, [P("学术领域", "B", 0.60), (7.10, Y("学术领域", "B") + 0.24),
                  (7.60, Y("学术领域", "B") + 0.24), P("学术领域", "B", 0.83)])
    label(ax, 7.35, Y("学术领域", "B") + 0.40, "父领域与子领域")
    multi(ax, 6.98, Y("学术领域", "B") + 0.15, "0..1")
    multi(ax, 7.72, Y("学术领域", "B") + 0.15, "0..*")

    polyline(ax, [P("学术成果", "L", 0.08), (8.04, Y("学术成果", "L", 0.08)),
                  (8.04, 6.16), (10.02, 6.16), P("更新记录", "T", 0.62)])
    label(ax, 9.4, 6.16 - 0.16, "成果变更")

    polyline(ax, [P("学者", "R", 0.25), (8.34, Y("学者", "R", 0.25)),
                  (8.34, 6.85), P("更新记录", "L", 0.40)])
    label(ax, 8.34, 5.55, "档案变更", rot=90)

    # ---------------- 认领 ----------------
    polyline(ax, [P("认领申请", "T", 0.55), P("认领审核记录", "B", 0.55)])
    arrow_head(ax, P("认领审核记录", "B", 0.55), (X("认领申请", "T", 0.55), Y("认领申请", "T") - 0.24), "diamond")
    label(ax, X("认领申请", "T", 0.55) + 0.52, (Y("认领申请", "T") + Y("认领审核记录", "B")) / 2, "审核历史")
    multi(ax, X("认领申请", "T", 0.55) - 0.14, Y("认领申请", "T") - 0.13, "1")
    multi(ax, X("认领审核记录", "B", 0.55) - 0.19, Y("认领审核记录", "B") + 0.13, "1..*")

    polyline(ax, [P("认领申请", "L", 0.25), (2.76, Y("认领申请", "L", 0.25)),
                  (2.76, Y("认领申请", "L", 0.75)), P("认领申请", "L", 0.75)])
    label(ax, 2.40, Y("认领申请", "L", 0.50), "重新申请", rot=90)
    multi(ax, 2.88, Y("认领申请", "L", 0.19), "0..1")
    multi(ax, 2.88, Y("认领申请", "L", 0.81), "0..*")

    polyline(ax, [P("认领申请", "R", 0.30), (5.48, Y("认领申请", "R", 0.30)),
                  (5.48, Y("学者", "L", 0.45)), P("学者", "L", 0.45)])
    label(ax, 5.48, 2.55, "被认领门户", rot=90)
    multi(ax, 5.14, Y("认领申请", "R", 0.30) - 0.14, "0..*")
    multi(ax, 5.43, Y("学者", "L", 0.45) - 0.15, "1")

    # ---------------- 获奖 ----------------
    polyline(ax, [P("获奖", "T", 0.20), (11.55, 0.34), (6.62, 0.34), P("学者", "T", 0.42)])
    label(ax, 8.6, 0.34 - 0.16, "获奖者")

    polyline(ax, [P("获奖", "L", 0.28), P("学术成果", "R", 0.10)])
    label(ax, 11.04, Y("获奖", "L", 0.28) - 0.16, "获奖成果")

    polyline(ax, [P("获奖", "T", 0.62), (12.55, 0.10), (2.66, 0.10), (2.66, 7.05), P("机构", "L", 0.62)])
    label(ax, 7.6, 0.10 - 0.16, "获奖机构")

    # ---------------- 审计与统计（依赖，虚线箭头指向被记录/被统计对象） ----------------
    polyline(ax, [P("审计记录", "T", 0.30), (1.10, 0.45), (15.75, 0.45), P("采集任务", "T", 0.85)], dashed=True)
    arrow_head(ax, (15.75, 0.45), P("采集任务", "T", 0.85), "open")
    label(ax, 12.2, 0.45 - 0.15, "记录采集管理操作")

    polyline(ax, [P("审计记录", "R", 0.55), (2.86, Y("审计记录", "R", 0.55)),
                  (2.86, Y("认领申请", "L", 0.40)), P("认领申请", "L", 0.40)], dashed=True)
    arrow_head(ax, (2.86, Y("认领申请", "L", 0.40)), P("认领申请", "L", 0.40), "open")
    label(ax, 2.86, 2.55, "记录认领审核操作", rot=90)

    polyline(ax, [P("审计记录", "R", 0.25), (2.94, Y("审计记录", "R", 0.25)),
                  (2.94, 5.45), (8.30, 5.45), (8.30, 4.95), P("数据治理项", "L", 0.85)], dashed=True)
    arrow_head(ax, (8.30, 4.95), P("数据治理项", "L", 0.85), "open")
    label(ax, 5.9, 5.45 - 0.15, "记录治理操作")

    polyline(ax, [P("统计快照", "T", 0.55), (1.45, 6.26), (7.90, 6.26), (7.90, 1.35), P("学术成果", "L", 0.25)], dashed=True)
    arrow_head(ax, (7.90, 1.35), P("学术成果", "L", 0.25), "open")
    label(ax, 2.9, 6.26 - 0.15, "汇总统计")

    polyline(ax, [P("统计快照", "T", 0.80), (1.80, 5.75), (5.40, 5.75), (5.40, 2.00), P("学者", "L", 0.55)], dashed=True)
    arrow_head(ax, (5.40, 2.00), P("学者", "L", 0.55), "open")
    label(ax, 3.3, 5.75 - 0.15, "汇总统计")

    polyline(ax, [P("统计快照", "R", 0.55), (6.60, Y("统计快照", "R", 0.55)), (6.60, Y("学术领域", "B"))], dashed=True)
    arrow_head(ax, (6.60, Y("学术领域", "B")), P("学术领域", "B", 0.47), "open")
    label(ax, 4.2, 7.86, "按领域统计")

    polyline(ax, [P("统计快照", "R", 0.35), (4.00, Y("统计快照", "R", 0.35)), (4.00, Y("机构", "B"))], dashed=True)
    arrow_head(ax, (4.00, Y("机构", "B")), P("机构", "B", 0.45), "open")
    label(ax, 3.2, Y("统计快照", "R", 0.35) - 0.16, "按署名关系统计")

    # ---------------- 泛化：四类成果 ----------------
    gx = 11.16
    attaches = {"获奖": 2.50, "科研项目": 2.32, "专利": 2.14, "论文": 1.96}
    for name, ay in attaches.items():
        polyline(ax, [P(name, "L", 0.50), (gx, Y(name, "L", 0.50)), (gx, ay), (10.85, ay)])
        arrow_head(ax, (gx, ay), (10.85, ay), "triangle")

    # ---------------- 注释与类框 ----------------
    for name in CLASSES:
        draw_box(ax, name)

    fig.subplots_adjust(left=0, right=1, top=1, bottom=0)
    fig.savefig(out_path, dpi=170, facecolor="white")
    print("[OK]", out_path)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "业务类图.png")




