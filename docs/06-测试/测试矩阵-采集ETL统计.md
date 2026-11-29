# 测试矩阵 · 采集 / ETL / 统计 / 事件

> **上游依据**：`specs/collector/SPEC-COLL-001`（AC-1～AC-9）、`specs/collector/SPEC-COLL-002`（AC-1～AC-12、AC-IF-01）、`specs/etl/SPEC-ETL-001`（AC-1～AC-7）、`specs/etl/SPEC-ETL-002`（AC-1～AC-10）、`specs/etl/SPEC-ETL-003`（AC-1～AC-11）、`specs/stats/SPEC-STAT-001`（AC-1～AC-10、AC-IF-01）、`contracts/events/scholaris.asyncapi.yaml` 的 16 条通道。
> **用途**：把上述验收项转成可执行用例；每条给输入、预期、边界、失败场景、证据路径。**阈值一律引用 SPEC，本文不复制数值。**

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-28 | 吴文轩 / TODO | 首版：覆盖 COLL-002、ETL-003、STAT-001 全部 AC 与 6 类事件通道；给出用例编号与证据路径 |
| v0.2 | 2026-11-29 | 邹恒洲 / TODO | 对齐 T-03 的 ETL AC-11，补吞吐验收步骤与证据要求 |
| v0.3 | 2026-11-29 | 吴文轩 / TODO | 补齐 COLL-001、ETL-001、ETL-002 相关 AC；采集侧补 AC-11、AC-12、AC-IF-01 |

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
| TC-COL-11 列表分页 | AC-11 | 创建时间倒序、同秒创建、size 超上限 | 默认 20、上限 100、超限截断并返回生效 `size`；同秒按任务标识稳定 | size 恰为 100 | `tests/integration/collector/test_task_list.py` |
| TC-COL-12 对象权限 | AC-12 | 查询与动作的有权限/无权限调用 | 非 `collection:manage` 一律 403 | 多权限叠加 | 同上 |
| TC-COL-13 契约边界 | AC-IF-01 | 直接重试/FAILED 终态、MQ 受理前后、同键动作、停止在途、旧 attempt 回执 | 契约边界检查通过；实现后集成测试全部通过 | 同键不同载荷 | `tests/contracts/test_collection_boundary.py` |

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

## 5. 数据源准入（SPEC-COLL-001）

| 用例 | 对应 AC | 输入 | 预期 | 边界 / 失败场景 | 证据路径 |
| --- | --- | --- | --- | --- | --- |
| TC-SRC-01 准入缺项 | AC-1 | `robots_allowed`/`license`/`rate_limit` 分别缺失 | 任务拒绝并返回 40001，指明缺项 | 三项同时缺失 | `tests/unit/collector/test_source_registry.py` |
| TC-SRC-02 黑名单源 | AC-2 | 收费库、需登录或验证码的数据源 | 拒绝并返回 40001 | 伪装成公开源 | 同上 |
| TC-SRC-03 默认间隔 | AC-3 | 未配置请求间隔；配置低于下限 | 取默认 10 秒并记「来源：默认值」；任何配置不低于 2 秒 | 配置恰为 2 秒 | 同上 |
| TC-SRC-04 最小必要字段 | AC-4 | 注册条目含全部最小必要字段与 JSON 扩展 | 字段完整率 100%，扩展字段以 JSON 承载 | 扩展字段为空对象 | 同上 |
| TC-SRC-05 模拟数据 | AC-5 | 模拟数据样本 | 肉眼可见、机器可辨、不可误入正式数据三项均校验 | 模拟标记缺失 | 同上 |
| TC-SRC-06 错误码 | AC-6 | 40001/40301/40401/40901/50201 五类场景 | 各返回对应错误码 | 同场景多错误叠加 | 同上 |
| TC-SRC-07 覆盖率 | AC-7 | 全量单测 | 注册表加载与准入校验核心逻辑行覆盖率 ≥ SPEC 阈值 | 排除 `__main__` | `coverage.xml` |
| TC-SRC-08 只读列表 | AC-8 | `listSourceRegistrations` 正常调用与无 `collection:manage` 调用 | 返回七项字段；越权 403 | 字段缺项 | `tests/integration/collector/test_source_api.py` |
| TC-SRC-09 准入校验 | AC-9 | `validateSourceRegistration` 逐项缺项样本 | `eligible=false` 且 `reasons` 列明；结论不入库 | 多项同时缺项 | 同上 |

## 6. ETL 清洗（SPEC-ETL-001）

| 用例 | 对应 AC | 输入 | 预期 | 边界 / 失败场景 | 证据路径 |
| --- | --- | --- | --- | --- | --- |
| TC-CLN-01 字段归一 | AC-1 | 日期、DOI、标题、人名样本 | 按 R1/R2/R4/R5 归一 | 多格式混用、边界日期 | `tests/unit/etl/test_clean.py` |
| TC-CLN-02 隐私丢弃 | AC-2 | 含隐私字段的原始记录 | 隐私字段 100% 丢弃，0 处泄漏 | 嵌套 JSON 中的隐私字段 | 同上 |
| TC-CLN-03 未分类 | AC-3 | 领域未命中的成果 | 进入 `UNCLASSIFIED`，不丢弃 | 多领域冲突 | 同上 |
| TC-CLN-04 来源追溯 | AC-4 | 含 `source_code`/`source_url`/`fetched_at` 的记录 | 三项保留率 100% | 来源字段为空 | 同上 |
| TC-CLN-05 覆盖率 | AC-5 | 全量单测 | 清洗核心逻辑行覆盖率 ≥ SPEC 阈值 | 排除 `__main__` | `coverage.xml` |
| TC-CLN-06 缺失保留 | AC-6 | 卷期、页码、专利类型、成果状态、署名角色缺失 | 保留空值并记缺失标记，不删除、不推断 | 多字段同时缺失 | `tests/unit/etl/test_clean.py` |
| TC-CLN-07 输出字段 | AC-7 | 机构数组、领域数组、关键词、来源数组、时间精度、引用量样本 | 按 §2.6 输出；缺项置空或标缺失 | 空数组与 null 区分 | 同上 |

## 7. 去重与学者消歧（SPEC-ETL-002）

| 用例 | 对应 AC | 输入 | 预期 | 边界 / 失败场景 | 证据路径 |
| --- | --- | --- | --- | --- | --- |
| TC-DED-01 精确去重 | AC-1 | 主键相同的重复记录 | 按主键优先级命中且幂等 | 重复执行 | `tests/unit/etl/test_dedup.py` |
| TC-DED-02 模糊去重 | AC-2 | 相似度接近阈值的记录 | 达阈值合并，边界进人工队列 | 恰好等于阈值 | 同上 |
| TC-DED-03 消歧打分 | AC-3 | 学者特征加权样本 | 落入对应区间 | 特征缺失 | 同上 |
| TC-DED-04 ORCID 冲突 | AC-4 | ORCID 冲突样本 | 不自动合并，100% 进人工队列 | 一方 ORCID 为空 | 同上 |
| TC-DED-05 合并回滚 | AC-5 | 自动合并后回滚 | 可回滚且有审计记录，回滚成功率 100% | 合并后再次变更 | `tests/unit/etl/test_merge_audit.py` |
| TC-DED-06 覆盖率 | AC-6 | 全量单测 | 去重与消歧核心逻辑行覆盖率 ≥ SPEC 阈值 | 排除 `__main__` | `coverage.xml` |
| TC-DED-07 配置化 | AC-7 | 修改阈值、权重、告警阈值 | 改配置即生效，无需改代码 | 配置非法值 | 同上 |
| TC-DED-08 分歧告警 | AC-8 | 分歧率超过 `θ_diverge` | 触发告警并给出建议阈值 | 恰好等于阈值 | 同上 |
| TC-DED-09 新档案边界 | AC-9 | 最高得分 < 0.60；0.60～0.85 | <0.60 新建未认领档案并保留署名；中间区间进人工队列不新建 | 恰好 0.60 / 0.85 | 同上 |
| TC-DED-10 合并后数组 | AC-10 | 合并后机构、领域、关键词、来源数组 | 并集去重；主领域冲突进人工队列；来源完整度由 `single` 变 `multi` | 数组为空 | 同上 |

## 8. 证据与统计口径

| 项 | 约定 |
| --- | --- |
| 证据路径 | 表内测试文件、`coverage.xml` 与集成测试报告为实现交付要求；当前文档记录用例设计，执行结果由实现任务回填 |
| 通过判定 | 用例全通过；覆盖率与阈值以对应 SPEC 的验收标准为准 |
| 执行状态 | TC-ETL-11 已覆盖 P6 的验收设计；性能实测证据由实现后压测报告提供，满足 AC-11 即通过 |
