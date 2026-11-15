"""按课程模板将架构调研 Markdown 转为 LaTeX，沿用公共转换器。"""

from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs/04-架构设计/架构调研报告.md"


def main() -> None:
    """仅调整本报告的成员说明、日期与外部链接，不改公共模板及历史材料。"""
    spec = spec_from_file_location("submission_tex", ROOT / "scripts/build-submission-tex.py")
    if spec is None or spec.loader is None:
        raise RuntimeError("无法加载课程报告转换器")
    renderer = module_from_spec(spec)
    spec.loader.exec_module(renderer)
    renderer.MEMBERS = [
        ("24371379", "吴昌骏", "A组前端与PR协调（既有岗位）", "未单独核算"),
        ("24373150", "雷俊杰", "A组采集（既有岗位）", "未单独核算"),
        ("24373146", "林绍宁", "A组测试（既有岗位）", "未单独核算"),
        ("24371078", "张曹远臻", "A组后端；本轮编制与分支发布授权人", "未单独核算"),
    ]
    base_inline = renderer.inline

    def linked_inline(text: str) -> str:
        """保留参考资料的可点击URL；本地入口在PDF中显示其标题。"""
        pieces: list[str] = []
        cursor = 0
        for match in renderer.LINK_RE.finditer(text):
            pieces.append(base_inline(text[cursor:match.start()]))
            label, target = match.groups()
            if target.startswith(("https://", "http://")):
                pieces.append(r"\href{\detokenize{" + target + "}}{" + base_inline(label) + "}")
            else:
                pieces.append(base_inline(label))
            cursor = match.end()
        pieces.append(base_inline(text[cursor:]))
        return "".join(pieces)

    renderer.inline = linked_inline
    tex = renderer.build_tex(
        str(SOURCE), "软件架构调研分析报告", "架构调研分析报告", None, None, None
    )
    # 保留模板封面、项目组成员及四列版本表结构；不沿用其他阶段的工作占比。
    tex = tex.replace("二〇二六年十月", "二〇二六年十一月")
    tex = tex.replace("提交日期： &", "编制日期： &")
    member_start = tex.index("% ========== 项目组成员 ========== ".rstrip())
    history_start = tex.index("% ========== 版本变更历史 ==========")
    member_part = tex[member_start:history_start]
    member_part = re.sub(
        re.escape(r"\begin{tabularx}{\linewidth}{") + r"[^\n]+\n",
        lambda _: r"\begin{tabularx}{\linewidth}{|p{2cm}|p{1.7cm}|X|p{2.1cm}|}" + "\n",
        member_part,
        count=1,
    )
    member_part = member_part.replace(
        r"\end{table}",
        r"\end{table}" + "\n" + r"\noindent 本表保留A组既有岗位，非本次实际贡献证明；原A稿独立调研记录保留；本轮综合修订吸收B组案例，状态见正文。",
    )
    tex = tex[:member_start] + member_part + tex[history_start:]
    # 参考条目保持段落完整，防止链接末字被拆到下一页。
    reference_heading = r"\section*{11. 参考资料与复核入口}"
    tex = tex.replace(reference_heading, reference_heading + "\n" + r"\interlinepenalty=10000")
    output = SOURCE.with_suffix(".tex")
    with open(output, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(tex)
    print(f"[OK] {output.relative_to(ROOT).as_posix()}")


if __name__ == "__main__":
    main()
