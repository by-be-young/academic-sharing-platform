---
id: PRM-CODEGEN-012
category: codegen
purpose: C1-04 四类清洗、指纹去重、低置信度分流及 merge Outbox 最小链路
version: "1.0.0"
model: "Codex / GPT-6"
owner: 雷俊杰
reviewer: TODO
created: "2026-12-04"
lastEvaluated: "2026-12-04"
effectScore: 4
inputs: ["specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md", "specs/etl/SPEC-ETL-002-去重与学者消歧算法.md", "specs/etl/SPEC-ETL-003-增量更新与变更检测.md", "contracts/events/scholaris.asyncapi.yaml", "docs/05-构件设计/database/schema.sql"]
outputs: ["data-plane/etl", "tests/unit/etl", "tests/etl", "tests/events", "C1-04 交接与覆盖率报告"]
relatedSpec: specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md
notes: "已按 72 项 pytest 与清洗/去重/消歧 100% 覆盖率评估，分数是 Agent 评估、不表示人工通过。真实 RabbitMQ 路由、OBS、百万级候选召回和吞吐尚未验证。用户明确本次执行者为雷俊杰、审核人填 TODO，待非作者审核。"
taskId: C1-04
group: A
stage: 代码编写第一阶段
baseline: f4c4272
---

# 清洗去重与事务写入口

## 实际任务提示词

我的任务为：完成四类成果清洗归一、标题指纹去重、低置信度治理分流，以及 data-plane/etl/merge 事务写事实与 Outbox 的最小链路。
我的交付物为：清洗、指纹、去重、消歧分流实现；data-plane/etl/merge 事务与 Outbox 发布器；单元测试、事件重放测试和端到端样本；核心函数覆盖率报告。
我的完成标志为：1) pytest tests/unit/etl tests/etl tests/events 通过；2) 四类成果可归一，重复标题命中指纹，低置信度不自动合并；3) 事实与 Outbox 同事务，旧版本覆盖被拒绝，重放不重复写；4) 新增清洗、去重核心函数行覆盖率不低于 80%。
请帮我检查当前环境，并新建分支完成如上任务。

## 本次署名补充指令

```text
本次任务执行者是姓名为雷俊杰，审核人请安装仓库要求填写为TODO，并告知哪些地方需要审核
```

执行者：雷俊杰。审核人：TODO。审核状态：待非作者审核；本次按用户明确要求保留 TODO。具体审核范围见 [C1-04 交接清单](../../docs/10-过程记录/交接/C1-04-20261204-交接.md#6-待审核清单)。

## 提交与推送授权

```text
请帮我提交并推送
```

2026-12-04 用户明确授权提交并推送当前 C1-04 分支。本授权用于保存和发布工作分支，不表示非作者评审通过或授权合并；不覆盖工作区已有的人工署名改动。发布结果记入交接单。

## 合入 A 组基线授权

```text
请帮我合并该分支至a组基线
```

2026-12-04 用户明确授权将本次 C1-04 分支经 PR 合入 `group-a/stage-code`。该基线已包含 C1-03，当前基线提交 `c28ef96` 与本任务起点 `f4c4272` 的文件树一致。本次保留待非作者审核清单与 TODO，不将合并操作记为技术审核通过；不修改 develop/master，不删除源分支。

## 范围与验证

读取根和数据面 AGENTS、相关 SPEC/契约及现有采集工程。保持纯函数清洗、Pydantic 强类型、中文职责说明；阈值从配置读取。事实与 Outbox 必须同事务；持久幂等、乐观锁、失败回滚及发布确认前崩溃均需用例。样本明确标为合成，不接真实来源。仅改数据面、测试、提示词和相关状态/交接文档，不改契约与共享 DDL。检查真实 MySQL/RabbitMQ 可用性，隔离夹具结果与生产依赖验证分开记录。

STOP: 新业务规则、契约冲突或共享 DDL 修改时，先准备差异与证据，等待负责人确认受影响部分；独立可完成部分持续执行。已授权的新分支和常规实现不重复请求许可。

## 失效模式

避免只按标题合并不同作者/年份；避免把内容指纹与去重键混用；避免先记消费成功再写事实；避免发布未确认却标记成功；避免 SQLite 测试冒充 MySQL 验证。

## 本轮确认与评估

用户选择“本任务更新沿用 output.ingested，登记冲突”，应用于 ETL-003 P2 与现 AsyncAPI 事件生产者的冲突。本次不修改冻结契约。环境发现原生 MySQL 8.0.45 后，测试创建独立临时实例，实际验证 InnoDB 事务/Outbox 与重放。

72 项指定测试通过，清洗/去重/消歧各 100%，评分 4/5。已修正负责人误用数组首位和扩展行删除影响外键问题。RabbitMQ 真实路由、OBS、全量召回/吞吐仍在集成范围，评分不表示非作者代码复核。
