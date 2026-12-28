---
id: PRM-CODEGEN-074
category: codegen
purpose: 依据《性能测试报告-20261228》优化检索吞吐与分面延迟，并在 100 万条生产索引上完成压测复测
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [性能测试报告-20261228.md, services/search-service, services/gateway, infra/deploy, apps/web/src/views/SearchView.vue, AGENTS.md]
outputs: [检索与分面缓存及连接池优化, 前端移除未展示机构分面, 100 万条索引服务端 100 并发压测复测, search-service 19 项与前端 325 项测试通过]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 公网 100 并发受 ECS 出口带宽与未压缩响应限制，服务端回环压测 100 VU 检索 P95 80.3 ms、分面 P95 86.9 ms，均低于 500/800 ms 门槛；需按报告口径在隔离环境补做公网/服务端分段正式验收。
taskId: 检索性能优化与压测复测
group: 共同维护
stage: 性能优化
baseline: 9ae4c3c3
---

# 检索性能优化与 100 万条压测复测

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户提供《性能测试报告-20261228.md》并要求“性能严重不达标，尽全力优化”
> **下游文档**：`docs/10-过程记录/性能优化复测记录-20261229.md`、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于优化格物志成果检索服务在高并发下的检索与分面性能，修复前端请求未展示的高基数机构分面问题，并在数据冻结后的百万级索引上验证真实并发表现。

## 2. 提示词正文

```text
依据《性能测试报告-20261228.md》对格物志检索链路做端到端性能优化：
1. 前端检索页只请求实际展示的 type/field/year 分面，移除未使用的 institutionId 高基数分面。
2. 检索服务避免每请求打开 PIT 与 composite 多页聚合：每次查询用轻量 stats 读取别名与 refresh 代次，同一代次内复用 PIT、分面和首页结果，单飞防击穿，写入 refresh 或别名切换后自动失效；分面改用 terms 聚合，裁剪 _source，空查询省略 _score 排序；保留认领状态实时查询。
3. 优化网关与 Elasticsearch 长连接复用、Nginx upstream keepalive、Compose 内存与 Redis 配置。
4. 补充单元测试并在生产百万条索引上以 100 并发复测检索与三项分面，记录 P95、RPS、错误率及公网传输边界。
```

## 3. 边界与验证

- 行为契约保持不变：同一索引 refresh 后新查询可见、别名切换后查询切到新索引、旧游标跨切换仍可续页、认领状态实时。
- 仅调整检索、网关、部署配置与检索页分面请求；未改数据库、业务数据与视觉主题。
- search-service 单元测试 19 项通过；前端测试 19 文件 325 项通过；`npm run typecheck`、`npm run build`、search-service 与 gateway Maven 打包通过。
- 生产 ECS 部署相关容器后，服务端回环 100 VU 15 秒复测：检索 RPS 2,102.6、P95 80.3 ms、P99 102.5 ms、0 错误；三项分面 RPS 1,969.3、P95 86.9 ms、P99 110.4 ms、0 错误（1,000,000 条成果，ES 1 GB heap）。
- 公网客户端闭环受 ECS 出口带宽限制，10 VU 未压缩响应约 66 RPS；复测需按报告口径拆分公网传输与服务端耗时。