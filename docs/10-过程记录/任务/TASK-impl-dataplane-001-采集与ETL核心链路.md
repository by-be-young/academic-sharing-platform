# TASK-impl-dataplane-001-采集与ETL核心链路

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 建立采集与 ETL 核心链路的实现边界、步骤与验证要求 |
| v1.1 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 精简通用说明，保留实现边界与验收条件 |

## 1. 目标与开启条件

实现来源准入、采集任务六态、清洗归一、去重消歧、增量分类、唯一事实写入口、Outbox 与索引供给。

编码入口：T-00～T-07 全部任务已合入 develop 并完成文档审核。启动时记录基线提交号。实现负责人：数据面负责人；审核人 吴昌骏（2026-11-30）。

## 2. 输入

路径均相对仓库根，读取具体条款后实现，不复制契约或 DDL 正文。

- `specs/collector/SPEC-COLL-001-数据源接入与合规准入.md`
- `specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md`
- `specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md`
- `specs/etl/SPEC-ETL-002-去重与学者消歧算法.md`
- `specs/etl/SPEC-ETL-003-增量更新与变更检测.md`
- `specs/search/SPEC-SRCH-001-ES索引映射与分词策略.md`
- `contracts/events/scholaris.asyncapi.yaml`
- `contracts/openapi/admin.openapi.yaml`
- `docs/05-构件设计/database/schema.sql`
- `docs/05-构件设计/ui/pages/07-管理后台-采集任务管理.md`

页面输入按 `docs/05-构件设计/ui/pages/00～10` 的对应链路读取；数据库字段以 `schema.sql` 与 `契约字段映射矩阵.md` 为准，页面不直连存储。共同规则 D-01～D-06 与各 SPEC AC 同时适用。

## 3. 允许与禁止修改路径

允许：`data-plane/**`、`tests/unit/collector/**`、`tests/unit/etl/**`、`tests/collector/**`、`tests/etl/**`、`tests/events/**`、`tests/performance/test_etl_throughput.py`；仅本任务维护自己的任务卡状态。

禁止：`contracts/**`、`specs/**`、SRS、`docs/05-构件设计/**`、`infra/db/migration/**`、课程要求及其他卡负责的业务子域。若发现定义不足，登记 GAP 并回到文档修订流程，禁止在实现中另造字段、状态、权限或算法阈值。公共构建文件只做上述必要注册，先读取另一卡变更再合并。

## 4. 实现步骤

1. 创建 `data-plane/pyproject.toml`、Python 包与可安装测试依赖，明确 Python 版本和配置入口；以合成来源固定采集输入、游标和失败序列。
2. 实现注册版本校验、域名共享限速、六态转换、停止确认及重开；记录 attempt、分片 seq、结果完整性和下游可用性。
3. 按 ETL-001/002 的唯一规则实现四类成果归一、日期精度、指纹去重与学者消歧，低置信度进入治理队列。
4. `data-plane/etl/merge` 事务写事实及 Outbox；重复事件去重、旧版本拒绝覆盖，索引写物理索引并通过读别名查询。
5. 形成有分区水位、计数和校验和的数据快照，支持统计侧加载快照后回放增量；补偿与死信重放保留真实事件标识。
6. 按 ETL-003 P6/P7 完成吞吐用例、失败补偿对照、计数核对与覆盖率报告。

## 5. 交付物

- 可安装 Python 工程、配置样例与合成样本，环境变量只写名称及非敏感示例。
- 采集/清洗/去重/增量/索引实现、Outbox 发布器及快照清单。
- 单元测试、消息重放测试、性能驱动脚本与真实报告；对应 T-05 测试矩阵每条有结果或缺陷号。

## 6. 验证命令与证据

```powershell
# 仓库根；以下入口由本任务创建后执行
python -m pip install -e "./data-plane[test]"
python -m pytest tests/unit/collector tests/unit/etl tests/collector tests/etl tests/events --cov=data-plane --cov-report=xml:build/reports/dataplane-coverage.xml
python -m pytest tests/performance/test_etl_throughput.py -v
```

标明“创建后”的命令由本卡交付相应工程后执行。报告记录命令、退出码、环境、样本与结果，失败项修复后复测。

## 7. 依赖与协作

依赖前置契约/DDL/SPEC 收口并合入 develop；运行集成验证需要联调卡提供 MySQL、ES、MQ 和配置。可先用适配器与合成来源写单测，真实限速与事务行为在依赖服务中验证。

对接交付 operationId/channel、示例、环境入口及测试结果；通过服务接口访问其他子域。交接格式遵循[任务拆解与 Agent 交接](../../09-协作规范/08-任务拆解与Agent交接.md)。

## 8. 完成标准

- [ ] 状态转换、停止重开、幂等乱序、指纹变化、来源下架与补偿覆盖对应 AC；ETL-003 AC-11 通过；清洗、去重/消歧覆盖率各达到 SPEC 要求。
- [ ] 交付物、配置及测试入口可复现，报告对应实际代码提交。
- [ ] 对应需求、SPEC AC、契约与页面均有测试证据，错误边界已覆盖。
- [ ] 关联缺陷已修复复测；所需人工核查真实完成，审核人 吴昌骏（2026-11-30）。

## 9. 风险与退出条件

真实来源遵守许可及 robots；禁止绕过访问限制。跨服务数据通过公开契约及快照传递；失败重放不重复写事实。性能测试按指定规模和环境记录，不用小样本结果冒充达标。

前置缺失、定义冲突或依赖不可用时记录实际阻塞及受影响场景；独立可测试工作继续开展，依赖链路完成前不勾选对应验收项。结束交接包含修改路径、命令/结果、报告位置与剩余缺陷。

## 修订记录

| 日期 | 修改人/审核人 | 说明 |
| --- | --- | --- |
| 2026-11-29 | 邹恒洲 / 吴昌骏 | 编制实现范围、交付物与验收要求 |
| 2026-11-29 | 邹恒洲 / 吴昌骏 | 合并重复流程说明，协作细则引用共同规范 |
