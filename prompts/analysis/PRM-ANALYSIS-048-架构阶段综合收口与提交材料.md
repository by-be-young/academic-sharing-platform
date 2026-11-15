---
id: PRM-ANALYSIS-048
category: analysis
purpose: 架构设计阶段综合收口：补齐冻结清单与差异对照，定稿正式图源，生成课程 Word 提交材料
version: 1.0.0
model: Copilot SDK in VS Code / 精确部署版本未提供
owner: 吕海齐
created: 2026-11-12
lastEvaluated: 2026-11-12
effectScore: 4 / 5（Agent 评估；正文与提交材料已生成，课堂点评与 PPT 未涵盖）
inputs: [A 冻结提交 28d5fbe, B 冻结提交 3478e9b, docs/04-架构设计 现有多数材料, 已评审 SPEC 与 SRS v2.2, 架构设计成果分组汇报研讨要求]
outputs: [docs/10-过程记录/版本对照/架构设计阶段/A/README.md, docs/10-过程记录/版本对照/架构设计阶段/B/README.md, docs/10-过程记录/差异对照/20261112-架构设计-差异对照表.md, docs/04-架构设计/系统架构设计说明书.md v1.3, docs/04-架构设计/提交材料/, scripts/build-architecture-submission-docx.py]
relatedSpec: specs/README.md
notes: 正式图采用 A 组 CodeArts 模型，B 组图归档对照；不得把归档差异写成两组结论一致；未生成汇报 PPT。
taskId: TASK-architecture-007
---

# 架构阶段综合收口与提交材料

> 负责人吕海齐，审核人吴昌骏；2026-11-12。用于把已合并的架构综合稿补齐为可提交状态。

## 目标与边界

1. 在已进入 `develop` 的综合正文基础上，补齐协作规范要求的证据：A/B 冻结清单、差异对照表、阶段合并台账登记。
2. 定稿正式图源口径：正式图采用 A 组 CodeArts 模型，B 组图与原生包按原字节归档为只读对照，不重绘。
3. 生成课程 Word 提交稿（调研报告、系统说明书、ADR、组内过程记录、修改说明、AI 声明）与自查清单。

不新增业务规则、契约字段、采购决策与权限口径；不改两组原作者与历史审核记录；不生成汇报 PPT（本轮用户决定）。

## 执行要求

| 步骤 | 要求 |
| --- | --- |
| 输入核对 | 用 `git rev-parse`、`git cat-file` 逐项登记内容标识与字节数；归档副本仅允许改链接目标 |
| 差异对照 | 按调研、逻辑、服务、部署、ADR、口径与过程证据分维度登记一致点、差异性质、综合稿处置与依据 |
| 正文回写 | 只改与结论相关的段落；图注、章节引用与追溯表同步；删除“图件待修订”等已解决状态 |
| 排版 | Markdown → LaTeX → 两遍 XeLaTeX → 逐页渲染检查；Word 由脚本派生，不手工双维护 |
| 记录 | 提示词、AI 日志、任务卡、交接单同步登记；未执行项明确写出 |

## 质量要求

- 不得把两组“相同”当作正确性证明；一致结论也按 SPEC/SRS 复核。
- 不得以机器门禁通过替代人工评审或课程验收。
- 表格、图注与正文引用一致；相对链接可解析。
- 未完成的 PPT、课堂点评、CodeArts 重新导入必须显式登记为未完成。

## 输出检查

```bash
npm run check:docs
git diff --check
python scripts/build-system-architecture.py --tex-only
xelatex -interaction=nonstopmode -halt-on-error 系统架构设计说明书.tex
python scripts/build-architecture-submission-docx.py
```
