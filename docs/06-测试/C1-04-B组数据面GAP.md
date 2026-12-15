# C1-04 B 组数据面差异登记

> 审核人：吕海齐（待复核）。

| 日期 | 负责人 | 小组 | 状态 |
| --- | --- | --- | --- |
| 2026-12-04 | 王立斌 | B 组 | GAP-C1-04-01 待人工决策；GAP-C1-04-02 已确认并实现 |

## GAP-C1-04-01：SPEC 字段与数据库基线不一致

`SPEC-ETL-001` §2.2 R11、§2.3 要求保留卷期、页码、专利类型和成果状态；`infra/db/migration/V1__baseline.sql` 的论文、专利和项目扩展表没有对应的 `volume/issue/pages/patent_type/output_status` 列。SQLite 测试 schema 另有这些列，并额外包含 `out_source_record.fingerprint_version`、`etl_shard_idempotency`、`etl_merge_history`；这些字段/表不在 V1 基线中。

`evt_outbox.aggregate_id` **存在于 V1 基线**；`evt_consumed.aggregate_id/aggregate_type` 不存在。消费端版本守卫已改为通过 `evt_consumed.event_id` 关联 `evt_outbox` 读取对象 ID，SQLite 的 `evt_consumed` 也已按基线字段收敛。

**影响**：SQLite 写入测试不能证明现有 V1 基线可承载 C1-04 全部持久化字段、分片幂等和回滚历史；当前不应用于 MySQL 生产写入。

**需人工选择**：

1. 保持 V1 DDL 不变，调整持久化映射与可追溯/回滚存储；或
2. 按 SPEC 补齐 DDL 增量及迁移，并逐行评审后再接入。

在选择前不新增生产列/表，也不提交迁移草稿；SQLite 差异仅作为测试替身保留并显式标注。

## GAP-C1-04-02：专利成果日期回退优先级（已确认）

`SPEC-ETL-001` R1 要求日期无法解析时按来源自带字段回退。实现前的缺口是缺少专利 `grant_date` 与 `application_date` 的优先级。

**用户确认（2026-12-04，王立斌）**：`publish_date`、`year` 无有效值时优先使用 `grant_date`，其次 `application_date`。SPEC-ETL-001 v0.6 与清洗实现已同步。

## 验证状态

| 项目 | 状态 |
| --- | --- |
| `"many"` 引用量与负引用量 | 已验证：异常文本与负数均清空字段并记录 DQ 警告；单条模型校验失败在批处理中记拒绝并继续 |
| Pydantic v2 数据契约模型 | 已将 `commons/models.py` 模型改为 Pydantic v2；相关用例通过 |
| 消费端版本守卫与基线 | 已按 V1 `evt_outbox.aggregate_id` 关联；事件用例通过 |
| SQLite 与生产 DDL 的其他差异 | 已登记 GAP-C1-04-01，待人工决策 |
| 专利日期回退 | 优先授权日、其次申请日；已同步 SPEC v0.6，专利日期回退用例通过 |
