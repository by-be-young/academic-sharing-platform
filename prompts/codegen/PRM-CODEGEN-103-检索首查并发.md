---
id: PRM-CODEGEN-103
category: codegen
purpose: 验证并减少不同检索条件之间的首页缓存等待
version: 1.0.0
owner: 林绍宁
model: GPT-6
created: 2026-12-30
lastEvaluated: 2026-12-30
effectScore: 4/5（Agent评估）
notes: 本地检索适配器并发对照，不作为网关验收。
inputs: [develop-079a072e, tests/performance/develop]
outputs: [services/search-service]
relatedSpec: SPEC-SRCH-002
---
核对首查 P95、复现并发等待，保持排序、分面、游标和可见性不变，测试同键合并、异键并发和失败重试。单列本地与线上结果。
