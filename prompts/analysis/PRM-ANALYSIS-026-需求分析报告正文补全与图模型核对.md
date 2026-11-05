---
id: PRM-ANALYSIS-026
category: analysis
purpose: "合并 A 组新提交的图件与源包后，补全需求分析报告正文与一致性清单，清除阶段文档中残留的状态以 SPEC 索引为准占位"
version: 1.0.0
model: "GitHub Copilot（VS Code 内置 Agent，精确模型标识未提供）"
owner: "吴昌骏"
created: "2026-10-27"
lastEvaluated: "2026-10-27"
effectScore: 4
inputs: ["AGENTS.md", "docs/00-课程要求/03-分组汇报研讨要求/需求分析成果分组汇报研讨要求.md", "docs/03-需求分析/", "docs/01&02-需求调研&需求建模/02-需求建模/提交材料/软件需求规格说明书（SRS）/软件需求规格说明书-SRS.md", "specs/collector/SPEC-COLL-001-数据源接入与合规准入.md", "specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md", "specs/portal/SPEC-PORT-001-门户认领与审核流程.md", "specs/search/SPEC-SRCH-002-检索排序与分面规则.md"]
outputs: ["需求分析报告 §1/§2/§4/§5/§7 正文", "02-一致性检查清单填写结果", "图件与源包索引状态同步", "AI 使用日志与评估记录条目"]
relatedSpec: "SPEC-COLL-001、SPEC-COLL-002、SPEC-PORT-001、SPEC-SRCH-002（仅引用已生效条款，不新增规则）"
notes: |
  只写仓库事实：PNG 可核内容、已生效 SPEC 条款、SRS 用例与状态表；不据图像推断不可见端点，不伪造可编辑源工程、教师点评或 A/B 复核。
  状态列只允许写实际核对结论；无法由仓库证据支撑的项写不通过并说明缺口，不写“待人工审核”。
taskId: "TASK-analysis-002"
group: "A 组"
stage: "需求分析"
baseline: "group-a/requirements-analysis"
---

# 需求分析报告正文补全与图模型核对

## 提示词正文

```text
在仓库根目录工作。先读取根 AGENTS.md、docs/09-协作规范/07-AI-Agent使用规范.md、
docs/00-课程要求/03-分组汇报研讨要求/需求分析成果分组汇报研讨要求.md、A 组需求分析任务卡与需求分析目录全部文档。

第一步合并：把 A 组新提交的图件与源包合入 group-a/requirements-analysis。
合并只解决文档冲突，保留双方事实；不删除任何一方成果，不推断源包内容超出其归档说明。

第二步核对：逐张打开 docs/03-需求分析/figures 的四张 PNG，与以下事实源逐项对齐：
- docs/10-过程记录/版本对照/需求分析阶段/A/原独立成果/A组-业务对象清单.md（对象、关联、多重性、创新项范围）；
- SRS §2.2 参与者、§4.1 用例、§4.3 状态表；
- 已生效 SPEC：SPEC-COLL-001/002、SPEC-PORT-001、SPEC-SRCH-002。
只写图中可见的类名、生命线、消息编号与状态名；看不清的端点标注为图像不可判定，不猜数值。

第三步补写：按核对结果填写
- 03-需求分析报告.md 的 §1、§2、§4、§5、§7 与 §8；
- 02-一致性检查清单.md 的 A/B/C/D/E 各项，状态列只写“通过”或“不通过”并给出证据位置。
不得保留占位项；确实缺少产物的项写不通过 + 缺口说明 + 责任岗位。

第四步留痕：更新图件、源包、阶段入口与提交材料清单的状态；写入 AI 使用日志与评估记录。

硬约束：
- 不修改 PNG 二进制、不补造 CodeArts 源工程、不改 SRS/SPEC/契约条款；
- 不把 A 组独立成果写成 A/B 综合结论；
- 不伪造课堂点评、互评、签字、日期或人员姓名；
- 验证只跑真实存在的命令（npm run check:docs、git diff --check），未运行项如实说明原因。
```

## 评估要点

- 事实性：报告与清单结论必须能由 PNG、清单、SRS 或已生效 SPEC 条款支撑。
- 完整性：课程要求的八项材料、附录 D 检查点、一致性清单 A～E 全部有明确结论。
- 边界：图件修改、A/B 综合、课堂材料留待责任岗位，不由本提示词越界完成。
