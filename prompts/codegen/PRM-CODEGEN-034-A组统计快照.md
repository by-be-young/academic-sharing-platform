---
id: PRM-CODEGEN-034
category: codegen
purpose: A 组 C2-01 统计快照、总览与机构排名
version: "1.0.0"
model: Codex（GPT-6）
owner: 林绍宁
reviewer: 吴昌骏
reviewStatus: 已通过
created: "2026-12-16"
lastEvaluated: "2026-12-16"
effectScore: 4
inputs: ["第二阶段分工 C2-01", "stats.openapi.yaml", "C1-05、C1-06 交接"]
outputs: ["stats-service", "数据面统计快照", "测试和交接"]
relatedSpec: SPEC-STAT-001
notes: 4/5。隔离事实库与打包服务验证通过，未联调真实 MySQL。
taskId: C2-01
group: A
stage: 代码编写第二阶段
baseline: b104407ff10e1f0ad350d3492b61066a657ba9ba
---

# A 组统计快照

## 实际任务提示词

> 先拉取最新修改。我是a组的林绍宁，a组第一个任务C2-01是我的任务。

先验收前置依赖，按仓库分工实现总览、排名、趋势和刷新状态，交付一至两项证据。任务审核人留给统一审核，AI 记录与提示词交独立子 Agent 审查。
