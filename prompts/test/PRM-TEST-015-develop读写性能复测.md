---
id: PRM-TEST-015
category: test
purpose: 在最新 develop 复测百万级数据的检索、分面与业务写入
version: 1.0.0
model: GPT-6
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 2026-12-29
effectScore: 4/5（Agent 自评）
inputs: [SRS §7.3.3, services, tests/performance]
outputs: [性能复测报告与证据]
relatedSpec: SPEC-SRCH-002、SPEC-PORT-001、SPEC-SEC-001
notes: 生产只读，测试写入使用隔离数据
taskId: develop读写性能复测
group: 共同维护
stage: 性能复测
baseline: 13713219
---

# develop 读写性能复测

在最新的 develop 分支下对前述指标进行测试。
