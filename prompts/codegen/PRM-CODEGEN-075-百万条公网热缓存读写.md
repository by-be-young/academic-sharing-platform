---
id: PRM-CODEGEN-075
category: codegen
purpose: 优化百万条成果部署下的公网热缓存读写并复测 100 并发
version: 1.0.0
model: GPT-6
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 2026-12-29
effectScore: 4/5（Agent评估）
inputs: [docs/10-过程记录/性能优化复测记录-20261229.md, services/search-service, services/scholar-service, infra/deploy]
outputs: [tests/performance, 公网性能复测与服务优化记录]
relatedSpec: SPEC-SRCH-002、SPEC-PORT-001、SRS §7.3.3
notes: 公网端到端与网关服务耗时分报，保留业务校验和会话安全约束
taskId: 百万条公网热缓存读写
group: 共同维护
stage: 性能优化
baseline: ee5c91b
---

# 百万条公网热缓存读写

对线上读写性能进行优化，公网部署、100 并发、热缓存、100 万数据。重点测成果写入，使用隔离数据，线上百万条总数不变。
