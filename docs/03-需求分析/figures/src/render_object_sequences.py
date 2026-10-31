# -*- coding: utf-8 -*-
"""把业务对象交互模型确定性导出为 PNG 与可编辑 SVG。

JSON 是模型事实源，消息的 refs 对应报告 §4 原 CodeArts 图的消息编号。
这是原工程的补充分析视图，不伪称 CodeArts 导出，也不拆改历史 ZIP。
用法：python render_object_sequences.py；输出位置由脚本位置计算。
"""
from __future__ import annotations

import html
import json
import os
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
FONT_SIZE = 22
STEP = 96
LEFT = 125
GAP = 290
TOP = 200
INK = "#243746"
BLUE = "#e8f0f7"


def load_font(size: int) -> ImageFont.FreeTypeFont:
    """优先沿用项目中文字体，字体路径在运行时确定。"""
    windows_dir = os.environ.get("WINDIR")
    if windows_dir:
        for name in ("msyh.ttc", "simhei.ttf"):
            path = Path(windows_dir) / "Fonts" / name
            if path.exists():
                return ImageFont.truetype(str(path), size)
    return ImageFont.truetype("DejaVuSans.ttf", size)


def wrap(text: str, width: int, font: ImageFont.FreeTypeFont) -> list[str]:
    """按实际字宽换行，不截断业务状态或对象名称。"""
    lines: list[str] = []
    for paragraph in text.split("\n"):
        current = ""
        for char in paragraph:
            if current and font.getlength(current + char) > width:
                lines.append(current)
                current = char
            else:
                current += char
        lines.append(current)
    return lines


def validate(model: dict[str, Any]) -> None:
    """拒绝悬空生命线、遗漏追溯与没有对象职责的消息。"""
    lanes = [lane["id"] for lane in model["lanes"]]
    if len(lanes) != len(set(lanes)):
        raise ValueError("生命线标识重复")
    for event in model["events"]:
        if event["kind"] == "message":
            if event["from"] not in lanes or event["to"] not in lanes:
                raise ValueError(f"悬空生命线：{event}")
            if not event.get("refs") or not event.get("text"):
                raise ValueError("消息缺少原图追溯或业务语义")


def render(model: dict[str, Any]) -> None:
    """同一模型生成矢量源和位图，保持消息顺序、分支与生命线一致。"""
    validate(model)
    lanes = model["lanes"]
    width = LEFT * 2 + GAP * (len(lanes) - 1)
    height = TOP + len(model["events"]) * STEP + 140
    canvas = Image.new("RGB", (width, height), "white")
    draw = ImageDraw.Draw(canvas)
    font, heading = load_font(FONT_SIZE), load_font(30)
    svg: list[str] = [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">',
        '<rect width="100%" height="100%" fill="white"/>',
        '<g font-family="Microsoft YaHei,SimHei,sans-serif" font-size="22" fill="#243746">',
    ]

    def rect(x: float, y: float, w: float, h: float, fill: str, stroke: str = INK) -> None:
        draw.rectangle((x, y, x + w, y + h), fill=fill, outline=stroke, width=1)
        svg.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="{fill}" stroke="{stroke}"/>')

    def text(x: float, y: float, label: str, selected: ImageFont.FreeTypeFont = font) -> None:
        draw.text((x, y), label, fill=INK, font=selected)
        svg.append(f'<text x="{x}" y="{y + selected.size}" font-size="{selected.size}">{html.escape(label)}</text>')

    def line(points: list[tuple[float, float]], dashed: bool = False) -> None:
        for (x1, y1), (x2, y2) in zip(points, points[1:]):
            if dashed:
                length = max(abs(x2 - x1), abs(y2 - y1))
                for offset in range(0, int(length), 14):
                    a, b = offset / max(length, 1), min(offset + 7, length) / max(length, 1)
                    draw.line((x1 + (x2-x1)*a, y1 + (y2-y1)*a, x1 + (x2-x1)*b, y1 + (y2-y1)*b), fill=INK, width=2)
            else:
                draw.line((x1, y1, x2, y2), fill=INK, width=2)
        point_text = " ".join(f"{x},{y}" for x, y in points)
        svg.append(f'<polyline points="{point_text}" fill="none" stroke="{INK}" stroke-width="2"' + (' stroke-dasharray="7 7"' if dashed else '') + '/>')

    text(35, 20, model["title"], heading)
    text(35, 68, "业务对象补充视图 · 方括号追溯原图 · 横框为约束旁注，完整分支见原图 · 非 API/数据库调用")
    xs = {lane["id"]: LEFT + i * GAP for i, lane in enumerate(lanes)}
    for lane in lanes:
        x = xs[lane["id"]]
        line([(x, TOP - 15), (x, height - 90)], dashed=True)
        rect(x - 116, 120, 232, 72, BLUE if lane["kind"] == "object" else "#f3f4f5")
        for j, label in enumerate(lane["label"].split("\n")):
            text(x - font.getlength(label)/2, 130 + j*27, label)

    for index, event in enumerate(model["events"]):
        y = TOP + index * STEP
        if event["kind"] in ("note", "branch"):
            fill = "#edf4e7" if event["kind"] == "branch" else "#fff8e7"
            labels = wrap(event["text"], width - 120, font)
            if len(labels) > 2:
                raise ValueError("说明过长，请拆分事件")
            rect(35, y + 8, width - 70, 78, fill, "#a9b7bf")
            for j, label in enumerate(labels):
                text(50, y + 20 + j*28, label)
            continue
        x1, x2 = xs[event["from"]], xs[event["to"]]
        label = f'[{event["refs"]}] {event["text"]}'
        if x1 == x2:
            # 自调用采用右侧回折；最后一列则向左回折，确保图幅内可读。
            direction = -1 if x1 > width - GAP else 1
            line([(x1, y+50), (x1+direction*55, y+50), (x1+direction*55, y+76), (x1, y+76)])
            arrow_x, arrow_y, sign = x1, y+76, -direction
            label_x = max(35, min(x1+65 if direction > 0 else x1-380, width-420))
            label_width = 350
        else:
            line([(x1, y+70), (x2, y+70)], event.get("return", False))
            arrow_x, arrow_y, sign = x2, y+70, 1 if x2 > x1 else -1
            label_x = min(x1, x2) + 8
            label_width = max(240, abs(x2-x1)-16)
        labels = wrap(label, label_width, font)
        if len(labels) > 2:
            raise ValueError(f"消息标签超过两行：{label}")
        line([(arrow_x-sign*12, arrow_y-7), (arrow_x, arrow_y), (arrow_x-sign*12, arrow_y+7)])
        for j, label_part in enumerate(labels):
            label_y = y + 8 + j*27
            # 标签白底隔开生命线，保证交叉处文字清楚。
            rect(label_x-3, label_y, font.getlength(label_part)+6, 27, "white", "white")
            text(label_x, label_y, label_part)

    text(35, height-65, model["source"])
    svg.append("</g></svg>")
    base = ROOT / model["output"]
    canvas.save(base.with_suffix(".png"))
    base.with_suffix(".svg").write_text("\n".join(svg), encoding="utf-8")
    print(f"{base.name}: {width} × {height}; {len(lanes)} 条生命线; {len(model['events'])} 个步骤")


if __name__ == "__main__":
    import sys
    sys.stdout.reconfigure(encoding="utf-8")
    for model_path in sorted(Path(__file__).parent.glob("*-业务对象视图.json")):
        render(json.loads(model_path.read_text(encoding="utf-8")))
