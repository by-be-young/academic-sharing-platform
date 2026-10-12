---
id: PRM-ANALYSIS-008
category: analysis
purpose: 保护用户提供的华为云建模交付物，重置基线、归档并创建分支发布
version: 1.0.0
model: Codex（精确模型标识未提供）
owner: 待指派
created: 2026-10-12
lastEvaluated: 2026-10-12
effectScore: 待人工评审
inputs: [用户在根目录提供的四张PNG与华为云工程ZIP, AGENTS.md, docs/AGENTS.md, docs/09-协作规范/06-文档编写规范.md]
outputs: [docs/02-需求建模/README.md, docs/02-需求建模/figures, docs/02-需求建模/sources, 任务与交接记录, 新分支提交]
relatedSpec: 无（仅归档人工绘图成果，不修改业务规则）
notes: 图片与工程包由用户制作；归档不得改写文件内容，不把完整性检查写成人工评审或云端重导入成功。
taskId: TASK-modeling-002
group: 共同维护
stage: 需求建模成果归档
baseline: 6fc1b197c172549b883f7d7d87835cb874c2f04d
---

# 华为云需求建模成果归档与发布

> **版本** v1.0 | **日期** 2026-10-12 | **负责人** 待指派 | **评审状态** 待评审
> **上游依据**：用户授权硬重置最新 develop、整理根目录文件、新开分支并推送。
> **下游文档**：需求模型入口、任务卡、交接、AI 日志与效果评估。

## 实际请求

```text
我在华为云上把图画好了。放弃工作区内容硬重置到最新的开发分支，几张图片和源文件
我已经放到了项目根目录下，帮我整理到对应文件夹并新开分支推送。
```

## 执行边界

- 先备份四张 PNG 与工程 ZIP，获取 origin/develop 后按授权丢弃旧工作区内容。
- 新分支 codex/requirements-modeling-artifacts 从最新 develop 创建；不直推 develop/master。
- PNG 归入需求建模 figures，原生工程包原样归入 sources；核对移动前后 SHA-256。
- 检查 PNG 可读取、ZIP 与内部 ZIP 的 CRC、JSON/XML 可解析、四个模型名称与图像对应。
- 新增入口与必要的可复现交接；只记录本次归档与发布，不恢复已丢弃的旧制图/文档内容。
- 不编辑用户图元、图片与源包，不更改业务规则、不伪造双组讨论或人工评审。
- 共享文档使用相对路径，现有版本号与修订历史条目数量保持。
- 执行文档与差异检查后提交、推送此分支；不自动合并或创建 PR。
