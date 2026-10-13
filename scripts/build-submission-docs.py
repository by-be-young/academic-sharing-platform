# -*- coding: utf-8 -*-
"""生成提交用 Word 文档（封面 + 版本变更历史 + 目录 + 正文）。

用途：把 `docs/` 下的 Markdown 事实源整理为作业1/作业2 的 Word 提交稿，样式套用学校参考模板。
产物一律视为**生成物**：内容以 Markdown 为准，改 Markdown 后重新运行本脚本。

依赖：pandoc（需在 PATH 中）。脚本从自身位置计算仓库根，不硬编码机器路径。

用法：python scripts/build-submission-docs.py [repo_root]
"""
import io
import os
import subprocess
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.dirname(SCRIPT_DIR)
REF_DOCX = os.path.join(REPO, "docs", "00-任务书", "软件系统分析与设计-文档参考模板.docx")
PANDOC = "pandoc"

# 分页符与 TOC 域以 raw OpenXML 块注入。注意必须用支持 raw_attribute 的 Markdown 方言
# （gfm 不含该扩展，会把下面这段 XML 当普通文本写进 docx）。
PAGEBREAK = '\n```{=openxml}\n<w:p><w:r><w:br w:type="page"/></w:r></w:p>\n```\n'
TOC = ('\n```{=openxml}\n<w:p><w:r><w:fldChar w:fldCharType="begin"/></w:r>'
       '<w:r><w:instrText xml:space="preserve"> TOC \\o "1-3" \\h \\z \\u </w:instrText></w:r>'
       '<w:r><w:fldChar w:fldCharType="separate"/></w:r>'
       '<w:r><w:t>（目录：在 Word 中右键“更新域”）</w:t></w:r>'
       '<w:r><w:fldChar w:fldCharType="end"/></w:r></w:p>\n```\n')


def cover(work_name):
    """封面：系统名称、作业名称、成员信息表与版本变更历史。人员信息一律留空占位，不代填。"""
    rows = [
        "# 软件系统分析与设计作业",
        "",
        "**系统名称**：格物志 SCHOLARIS（学术成果分享平台）",
        "",
        "**作业名称**：%s" % work_name,
        "",
        "**项目组成员信息**",
        "",
        "| 项目 | 内容 |",
        "| --- | --- |",
        "| 小组编号 | <组长填写> |",
        "| 小组名称 | <组长填写> |",
        "| 小组联系人 | <组长填写> |",
        "",
        "| 学号 | 姓名 | 联系电话 | 本次实践中主要承担的工作内容 | 本次作业占比（95%-105%） |",
        "| --- | --- | --- | --- | --- |",
    ]
    rows.extend(["|  |  |  |  |  |"] * 10)
    rows.extend([
        "",
        "**2026 年**",
        "",
        "**版本变更历史**",
        "",
        "| 版本 | 提交日期 | 主要编制人 | 审核人 | 版本说明 |",
        "| --- | --- | --- | --- | --- |",
        "| v1.0 | 2026-10-13 | <组长填写> | <组长填写> | 需求调研与需求建模阶段提交稿 |",
        "",
    ])
    return "\n".join(rows)


def read_doc(path, drop_first_h1=True):
    """读取 Markdown 事实源；默认丢掉首个一级标题，由调用方统一补章节标题。"""
    with io.open(path, encoding="utf-8") as f:
        lines = f.read().splitlines()
    if drop_first_h1 and lines and lines[0].startswith("# "):
        lines = lines[1:]
    return "\n".join(lines).strip()


def build(md_body, out_docx, work_dir):
    """合并稿写到 work_dir（保证相对图片/链接可解析），生成 docx 后删除中间稿。"""
    src = os.path.join(work_dir, "_build_tmp.md")
    with io.open(src, "w", encoding="utf-8", newline="\n") as f:
        f.write(md_body)
    try:
        # pandoc 默认资源路径是当前工作目录，需显式加上中间稿目录，否则相对图片不会被嵌入
        proc = subprocess.run(
            [PANDOC, "-f", "gfm+raw_attribute", "-t", "docx",
             "--reference-doc", REF_DOCX,
             "--resource-path", work_dir + os.pathsep + REPO,
             src, "-o", out_docx],
            capture_output=True, text=True, encoding="utf-8")
        ok = os.path.exists(out_docx)
    finally:
        if os.path.exists(src):
            os.remove(src)
    rel = os.path.relpath(out_docx, REPO).replace("\\", "/")
    print(("[OK]  " if ok else "[FAIL] ") + rel +
          ("" if ok else "  stderr=" + (proc.stderr or "")[:400]))
    return ok


def build_research_report():
    """作业1：需求调研报告 + 附录 A～E 调研材料。"""
    src_dir = os.path.join(REPO, "docs", "01-需求调研")
    body = cover("作业1 需求调研报告") + PAGEBREAK + TOC + PAGEBREAK
    body += "# 《学术成果分享平台》需求调研报告\n\n" + read_doc(os.path.join(src_dir, "需求调研报告.md"))
    for title, filename in [
        ("附录 A 问卷统计结果", "问卷统计结果.md"),
        ("附录 B 数据源调研记录表", "数据源调研记录表.md"),
        ("附录 C 领域分类方案", "领域分类方案.md"),
        ("附录 D 同类平台分析报告", "同类平台分析报告.md"),
        ("附录 E 合规评估报告", "合规评估报告.md"),
    ]:
        body += PAGEBREAK + "# %s\n\n" % title + read_doc(os.path.join(src_dir, filename))
    return build(body, os.path.join(src_dir, "提交材料", "需求调研报告.docx"), src_dir)


def build_srs():
    """作业2：系统需求规格说明书（SRS）。"""
    src_dir = os.path.join(REPO, "docs", "02-需求建模")
    body = cover("作业2 系统需求规格说明书（SRS）") + PAGEBREAK + TOC + PAGEBREAK
    body += "# 系统需求规格说明书（SRS）\n\n" + read_doc(os.path.join(src_dir, "软件需求规格说明书-SRS.md"))
    return build(body, os.path.join(src_dir, "提交材料", "软件需求规格说明书（SRS）.docx"), src_dir)


def build_spec():
    """作业2：核心模块开发规范（SPEC 汇编稿，规则以 specs/ 为准）。"""
    src_dir = os.path.join(REPO, "docs", "02-需求建模", "提交材料")
    body = cover("作业2 核心模块开发规范（SPEC）") + PAGEBREAK + TOC + PAGEBREAK
    body += "# 核心模块开发规范（SPEC）\n\n" + read_doc(os.path.join(src_dir, "核心模块开发规范（SPEC）.md"))
    return build(body, os.path.join(src_dir, "核心模块开发规范（SPEC）.docx"), src_dir)


def build_common_materials():
    """作业1/作业2 通用提交材料：AI 使用声明、修改说明与版本记录表、提交材料自查清单。"""
    src_dir = os.path.join(REPO, "docs", "11-提交材料")
    results = []
    for filename, title in [
        ("AI使用声明.md", "AI 使用声明"),
        ("修改说明与版本记录表.md", "修改说明与版本记录表"),
        ("提交材料自查清单（附录D）.md", "提交材料自查清单（附录D）"),
    ]:
        body = cover("作业1、作业2 通用提交材料") + PAGEBREAK + TOC + PAGEBREAK
        body += "# %s\n\n" % title + read_doc(os.path.join(src_dir, filename))
        results.append(build(body, os.path.join(src_dir, filename[:-3] + ".docx"), src_dir))
    return results


def main():
    if not os.path.exists(REF_DOCX):
        print("[FAIL] 缺少参考模板：docs/00-任务书/软件系统分析与设计-文档参考模板.docx")
        return 1
    if subprocess.run(["pandoc", "--version"], capture_output=True).returncode != 0:
        print("[FAIL] 未找到 pandoc，请先安装并加入 PATH")
        return 1
    results = [build_research_report(), build_srs(), build_spec()] + build_common_materials()
    print("完成：%d/%d 成功" % (sum(1 for r in results if r), len(results)))
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main())
