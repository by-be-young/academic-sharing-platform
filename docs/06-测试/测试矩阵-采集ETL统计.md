# 测试矩阵 · 采集 / ETL / 统计 / 事件

> **上游依据**：`specs/collector/SPEC-COLL-002`（AC-1～AC-10）、`specs/etl/SPEC-ETL-003`（AC-1～AC-11）、`specs/stats/SPEC-STAT-001`（AC-1～AC-10、AC-IF-01）、`contracts/events/scholaris.asyncapi.yaml` 的 16 条通道。
> **用途**：把上述验收项转成可执行用例；每条给输入、预期、边界、失败场景、证据路径。**阈值一律引用 SPEC，本文不复制数值。**

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-28 | 吴文轩 / TODO | 首版：覆盖 COLL-002、ETL-003、STAT-001 全部 AC 与 6 类事件通道；给出用例编号与证据路径 |
| v0.2 | 2026-11-29 | 邹恒洲 / TODO | 对齐 T-03 的 ETL AC-11，补吞吐验收步骤与证据要求 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-28 | 吴文轩 | 建立测试矩阵，按 AC 逐条转用例；阈值与状态定义只引用 SPEC |
| 2026-11-29 | 邹恒洲 | 补齐吞吐用例；区分用例设计与实现后的实测证据 |

## 1. 采集任务（SPEC-COLL-002）

| 用例 | 对应 AC | 输入 | 预期 | 边界 / 失败场景 | 证据路径 |
| --- | --- | --- | --- | --- | --- |
| TC-COL-01 状态迁移 | AC-1 | 六态全迁移序列 | 合法迁移通过，非法迁移被拒；终态不接受停止 | `SUCCESS→RUNNING`、`STOPPED→RUNNING` 应拒 | `tests/collector/test_state_machine.py` |
| TC-COL-02 分片幂等 | AC-2 | 同一 `(taskId, shardId)` 重复投递 2 次 | 只产生一份成果，无重复 | 重复投递间隔 > 重试窗口 | `tests/collector/test_shard_idempotent.py` |
| TC-COL-03 退避 | AC-3 | 连续失败触发重试 | 指数退避 + 抖动，达上限进 `FAILED` | 上限恰好在第 N 次失败命中 | `tests/collector/test_backoff.py` |
| TC-COL-04 限速 | AC-4 | 同域并发 3 个任务 | 并发与间隔不越界 | 突发 10 请求 | `tests/collector/test_rate_limit.py` |
| TC-COL-05 断点续传 | AC-5 | 中途 kill 后重启 | 从游标继续，不丢不重 | 游标为空 / 游标失效 | `tests/collector/test_resume.py` |
| TC-COL-06 停止与重开 | AC-6 | 运行中停止；失败后重开 | 停止留痕（时点、已处理去向、未处理分片）；重开留痕 | 终态停止 → 409；重复重开 | `tests/collector/test_stop_reopen.py` |
| TC-COL-07 部分成功 | AC-7 | 成功 > 0 且失败 > 0 | `status=SUCCESS` + `resultStatus=partial_success`；下游等 `index.completed` | 成功 0 / 失败 0 的退化场景 | `tests/collector/test_partial_success.py` |
| TC-COL-08 进度上报 | AC-8 | 处理 10%、30 秒无变化 | 触发条件正确；`total=null` 时 `percent=null` | 上游不返回总数 | `tests/collector/test_progress.py` |
| TC-COL-09 配置化 | AC-9 | 改配置后重启 | 重试上限/超时/频率生效 | 配置缺省值 | `tests/collector/test_config.py` |
| TC-COL-10 覆盖率 | AC-10 | 全量单测 | 行覆盖率 ≥ SPEC 阈值 | 排除 `__main__` | `coverage.xml` |

## 2. ETL 增量（SPEC-ETL-003）

| 用例 | 对应 AC | 输入 | 预期 | 边界 / 失败场景 | 证据路径 |
| --- | --- | --- | --- | --- | --- |
| TC-ETL-01 未变 | AC-1 | 同输入重复处理 | `UNCHANGED`，不产生新版本、不写索引 | 指纹字段顺序变化 | `tests/etl/test_incremental.py` |
| TC-ETL-02 更新 | AC-2 | 字段修改 | `UPDATED`，`version` 递增，写 Outbox | 同时改检索字段与非检索字段 | `tests/etl/test_update.py` |
| TC-ETL-03 索引失败补偿 | AC-3 | 索引写入抛错 | 事实不回滚，事件可补偿重放、不重复计数 | 重放期间再次变更 | `tests/etl/test_compensation.py` |
| TC-ETL-04 分片重复 | AC-4 | 同分片跑 2 次 | 有效成果数不变 | 第二次运行期间有新数据 | `tests/etl/test_shard_replay.py` |
| TC-ETL-05 重复与乱序事件 | AC-5 | 同 `eventId` 投 2 次；旧 `version` 后到 | 幂等拒绝，旧版本不覆盖 | 版本相等 | `tests/etl/test_event_idempotent.py` |
| TC-ETL-06 索引切换 | AC-6 | 重建 + 别名切换 | 不触达读别名；切换前校验通过；旧索引保留 7 天 | 校验失败 | `tests/etl/test_alias_switch.py` |
| TC-ETL-07 下架判定 | AC-7 | 游标源记录缺失；差集源满足 R10 | 游标源不判 `REMOVED`；差集源可下架且可恢复 | 连续次数临界 | `tests/etl/test_removed.py` |
| TC-ETL-08 配置化 | AC-8 | 改指纹清单 / 次数 / 间隔 | 改配置即生效 | 配置非法值 | `tests/etl/test_config.py` |
| TC-ETL-09 计数自洽 | AC-9 | 一批混合输入 | 输入/成功/拒绝/待治理/变更计数自洽可追 | 全拒绝批次 | `tests/etl/test_counters.py` |
| TC-ETL-10 覆盖率 | AC-10 | 全量单测 | 行覆盖率 ≥ SPEC 阈值 | — | `coverage.xml` |
| TC-ETL-11 吞吐 | AC-11 | 按 SPEC-ETL-003 §2.5 P6 的硬件与批次规模构造可复现混合样本，按 P7 配置执行完整批次 | 从批次受理至规定链路完成计时，满足 AC-11；成功、拒绝、治理与变更计数同时满足 AC-9 | 索引失败与补偿另记耗时及结果，失败批次不得记为性能通过；保存硬件、配置、样本摘要与计时起止 | 规划：`tests/performance/test_etl_throughput.py` 与压测报告 |

## 3. 统计（SPEC-STAT-001）

| 用例 | 对应 AC | 输入 | 预期 | 边界 / 失败场景 | 证据路径 |
| --- | --- | --- | --- | --- | --- |
| TC-STAT-01 口径一致 | AC-1 | 小数据集手算对照 | 逐项一致，0 差异 | 空集 | `tests/stats/test_metrics.py` |
| TC-STAT-02 未认领署名 | AC-2 | 含未认领作者的样本 | 计入机构口径 | 作者机构缺失 | `tests/stats/test_unclaimed.py` |
| TC-STAT-03 署名单位独立 | AC-3 | 学者变更机构后重算 | 历史成果署名单位不变 | 学者机构为空 | `tests/stats/test_affiliation.py` |
| TC-STAT-04 多机构与同分 | AC-4 | 多机构、同分、缺年份、缺值 | 逐条计数、同成果同机构去重、同分并列、自然年窗口 | 全缺值 | `tests/stats/test_ties.py` |
| TC-STAT-05 三类状态 | AC-5 | 未生成 / 刷新失败 / 零数据 | 三者可区分，不混为 0 | 刷新失败后重试成功 | `tests/stats/test_status.py` |
| TC-STAT-06 可复现 | AC-6 | 同范围同口径重复执行 | 结果完全一致 | 并发重算 | `tests/stats/test_reproducible.py` |
| TC-STAT-07 契约边界 | AC-IF-01 | 快照水位衔接、删除合并乱序、榜单并列跨页、图 500/5000 边界 | 边界行为符合契约；超限 422 不截断 | 图节点/边恰好 500/5000 | `tests/api/test_stats_contract.py` |

| TC-STAT-08 图计算 | AC-7 | 手算连通图、断开图与单节点图 | 路径与中心度绑定同一完整筛选快照，节点/边计数一致 | 无路径与单节点 | `tests/unit/innovation/test_network.py` |
| TC-STAT-09 预测 | AC-8 | 按时间划分训练/验证数据 | 三期均值与上一期基线比较，未优于基线返回 unavailable | 样本不足、MAE 等于基线 | `tests/unit/innovation/test_forecast.py` |
| TC-STAT-10 相关成果 | AC-9 | 标题关键词已知的真值样本 | TF-IDF 余弦 Top 10，排除自身、稳定同分 | 冷启动 no_related | `tests/unit/innovation/test_related_outputs.py` |
| TC-STAT-11 时间线 | AC-10 | 四类成果与四种日期精度 | 按实际精度定位，未知单列、同年稳定排序 | 同年不同精度 | `tests/unit/innovation/test_timeline.py` |

## 4. 事件（contracts/events/scholaris.asyncapi.yaml）

| 用例 | 覆盖通道 | 输入 | 预期 | 失败场景 | 证据路径 |
| --- | --- | --- | --- | --- | --- |
| TC-EVT-01 通道契约 | 16 条全部 | 契约 schema 校验 | 必填字段齐全；`eventId` 唯一 | 缺 `payload`/`version` | `tests/contracts/test_asyncapi.py` |
| TC-EVT-02 幂等 | `collection.shard.reported`、`output.ingested`、`claim.*` | 同 `eventId` 投 2 次 | 消费侧只处理一次 | 两次并发消费 | `tests/events/test_idempotent.py` |
| TC-EVT-03 乱序 | `collection.task.*`、`output.*` | 旧 `version` 后到 | 拒绝旧值覆盖 | 版本相等 | `tests/events/test_version_guard.py` |
| TC-EVT-04 重试与死信 | 全部 | 消费端持续抛错 | 达上限进 `DLQ.<通道>`，人工重放不重复计数 | 死信重放后再次失败 | `tests/events/test_dlq.py` |
| TC-EVT-05 状态映射 | `collection.task.started/finished/failed/stop*` | 驱动状态流转 | 与 §1 状态表一一对应 | 终态后仍收到 `progress` | `tests/events/test_status_mapping.py` |
| TC-EVT-06 下游可用信号 | `index.completed` | 采集成功但索引未完成 | 检索/统计不返回该成果 | 索引完成后查询可见 | `tests/events/test_index_gate.py` |

## 5. 证据与统计口径

| 项 | 约定 |
| --- | --- |
| 证据路径 | 表内测试文件、`coverage.xml` 与集成测试报告为实现交付要求；当前文档记录用例设计，执行结果由实现任务回填 |
| 通过判定 | 用例全通过；覆盖率与阈值以对应 SPEC 的验收标准为准 |
| 执行状态 | TC-ETL-11 已覆盖 P6 的验收设计；`GAP-PERF-001` 表示性能实测证据尚缺，关闭条件为实现后提交满足 AC-11 的压测报告 |
