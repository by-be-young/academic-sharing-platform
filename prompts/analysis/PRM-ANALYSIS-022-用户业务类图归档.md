---
id: PRM-ANALYSIS-022
category: analysis
purpose: "归档用户已完成的业务类图 PNG 并更新需求建模入口"
version: 1.0.0
model: "GitHub Copilot（VS Code 内置 Agent）"
owner: "吴昌骏"
created: "2026-10-26"
lastEvaluated: "2026-10-26"
effectScore: 4
inputs: ["用户提供的业务类图 PNG", "AGENTS.md", "docs/01&02-需求调研&需求建模/02-需求建模/README.md"]
outputs: ["业务类图 PNG 归档", "需求建模入口更新", "任务与交接记录"]
relatedSpec: "无（仅归档用户绘图成果，不修改业务规则）"
notes: |
  用户提供的图片按原始字节归档；没有可编辑模型源时明确标注，不推断源图对应或业务内容已评审。
  先登记实际提示词、任务卡、AI 日志与评估，再按协作规范接受人工评审后提交。
taskId: "TASK-analysis-002"
group: "A 组"
stage: "需求分析"
baseline: "group-a/requirements-analysis"
---

# 用户业务类图归档

> **版本** v1.0 | **日期** 2026-10-26 | **负责人** 吴昌骏 | **审核人** 雷俊杰 | **评审状态** 已通过

## 提示词正文

```text
在仓库根目录工作。用户已完成业务类图并提供 PNG，请将其原样归档到
docs/01&02-需求调研&需求建模/02-需求建模/figures/业务类图.png，更新同目录 README 的图像索引，
明确 PNG 归档不代表图中业务内容已评审，也不代表存在对应的可编辑源模型。
按根 AGENTS 与协作规范登记任务卡、AI 使用日志、提示词清单/评估和交接；路径均使用仓库相对路径，人员/基线未提供时写 TODO。
仅在用户授权的分支上工作；不改图、不修改业务规则、不覆盖已有工作，不直推 develop/master。
执行 npm run check:docs、git diff --check，记录实际输出。
新增任务卡、提示词或 AI 日志必须先请人工评审，确认前不得提交或推送。
```
