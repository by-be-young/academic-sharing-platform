---
id: PRM-TEST-006
category: test
purpose: A 组前置集成与 C2-10 回归
version: 1.0.0
model: Codex GPT-6
owner: 林绍宁
reviewer: 吴昌骏
reviewStatus: 已通过
created: 2026-12-20
lastEvaluated: 2026-12-20
effectScore: 4
relatedSpec: specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md
notes: 合成数据基线与权限样本已复验，旧认证脚本不兼容，改用隔离 Compose 与当前 JAR 验证。覆盖缺口见回归报告。
inputs: [第二阶段分工, SPEC-STAT-001, A组交接记录]
outputs: [前置复验, 回归记录]
---
先复验并合入 A 组前置任务。保留发布卷查询和网络分析能力，核对原测试。
按 C2-10 执行八条链路、万条性能基线、权限与边界检查，记录失败及复测，独立审查留痕。
