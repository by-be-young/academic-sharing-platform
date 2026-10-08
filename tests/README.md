# tests/ — 跨服务测试

> 当前尚无本目录业务测试用例/依赖；下表为目标规划，不能宣称覆盖率或 CI 已达标。
> 已实现的文档门禁测试位于 scripts/check-docs.test.mjs，用 npm run test:docs 执行。

单服务内的单元测试与集成测试**就近存放**在各模块中（`services/*/src/test`、`data-plane/*/tests`、`apps/*/tests`）；本目录只放**跨边界**的测试。

| 目录 | 类型 | 工具 | 覆盖内容 | 门禁 |
| --- | --- | --- | --- | --- |
| `e2e/` | 端到端 | Playwright | 采集→入库→检索→统计全链路演示脚本；检索过滤分页；认领提交与审核 | 冒烟用例全绿 |
| `contract/` | 契约测试 | schemathesis / AsyncAPI validator | 后端实现 ↔ OpenAPI 一致；事件 Schema ↔ 消费者一致 | 不一致即失败 |
| `performance/` | 性能测试 | k6 / JMeter | 检索 P95 < 500ms、分面聚合 < 800ms、深分页 | 达阈值 |

## 覆盖率要求（任务书硬指标）

清洗规则、消歧算法、检索排序、统计计算四类核心模块中，**至少 3 个行覆盖率 ≥ 80%**。覆盖率报告产出到 `docs/06-测试/`，并由 CI 门禁阻塞。

## 约定

- 测试数据优先取 `data/samples/`（小样本夹具）与 `data/seeds/`（种子数据），不依赖线上环境；
- 需要外部依赖的集成测试统一使用 Testcontainers（Java）或 Compose 临时环境（Python）；
- E2E 用例必须可在**全新环境一条命令跑通**（答辩演示前置自检）。
