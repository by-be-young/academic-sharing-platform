# tests/ — 跨服务测试

> C1-03 已建立 `unit/collector/` 单元测试和 `collector/` 离线采集闭环测试；C1-04 已建立 `unit/etl/`、`etl/`、`events/` 清洗/归并/Outbox 与重放测试；下表其他门禁仍为规划。
> 已实现的文档门禁测试位于 scripts/check-docs.test.mjs，用 npm run test:docs 执行。

单服务内的单元测试与集成测试通常就近存放（`services/*/src/test`、`apps/*/tests`）；采集任务按冻结 SPEC 约定存放在本目录 `unit/collector/` 与 `collector/`。

采集测试从仓库根先运行 `python -m pip install -e "./data-plane[test]"`，再运行 `python -m pytest tests/unit/collector tests/collector`。样本、配置、覆盖率和回放说明见 [Python 数据面](../data-plane/README.md)。测试只读取本地合成来源，包含同域跨进程配额与 AsyncAPI 校验；生产中间件集成由后续任务验证。

A 组 C1-06 已有 [门户与成果 HTTP 验收](./e2e/test_c1_06_reads.py)。它从网关验证门户到四类成果的只读路径，从隔离服务验证对象权限与撤权，使用冻结 OpenAPI YAML 校验返回。测试库、索引、快照及调用命令见 [C1-06 交接](../docs/10-过程记录/交接/C1-06-20261206-交接.md)。

| 目录 | 类型 | 工具 | 覆盖内容 | 门禁 |
| --- | --- | --- | --- | --- |
| `e2e/` | 端到端 | Playwright | 采集→入库→检索→统计全链路演示脚本；检索过滤分页；认领提交与审核 | 冒烟用例全绿 |
| `contract/` | 契约测试 | schemathesis / AsyncAPI validator | 后端实现 ↔ OpenAPI 一致；事件 Schema ↔ 消费者一致 | 不一致即失败 |
| `performance/` | 性能测试 | k6 / JMeter | 检索 P95 < 500ms、分面聚合 < 800ms、深分页 | 达阈值 |

## 覆盖率要求（任务书硬指标）

C1-04 从仓库根执行 `python -m pytest tests/unit/etl tests/etl tests/events`。可选原生数据库测试需要 PyMySQL、PATH 中的 `mysqld` 和 `ASP_ETL_NATIVE_MYSQL=1`；它使用自己的临时实例，不连接共享库。真实结果与覆盖率见 [覆盖率报告](../docs/06-测试/覆盖率报告.md)和[C1-04 交接](../docs/10-过程记录/交接/C1-04-20261204-交接.md)。

清洗规则、消歧算法、检索排序、统计计算四类核心模块中，**至少 3 个行覆盖率 ≥ 80%**。覆盖率报告产出到 `docs/06-测试/`，并由 CI 门禁阻塞。

## 约定

- 测试数据优先取 `data/samples/`（小样本夹具）与 `data/seeds/`（种子数据），不依赖线上环境；
- 需要外部依赖的集成测试统一使用 Testcontainers（Java）或 Compose 临时环境（Python）；
- E2E 用例必须可在**全新环境一条命令跑通**（答辩演示前置自检）。
