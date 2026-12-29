---
id: PRM-CODEGEN-032
category: codegen
purpose: "在代码第二阶段实现 B 组 C2-03 万级合成数据采集、增量游标、来源登记、四类成果入库与可复现质量报告"
version: "1.0.0"
model: "deepseek-flash (DeepSeek Harness)"
owner: 王立斌
created: "2026-12-17"
lastEvaluated: "2026-12-18"
effectScore: 4
inputs: ["docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md C2-03", "data-plane/collector/**", "data-plane/etl/**", "specs/collector/SPEC-COLL-001-数据源接入与合规准入.md", "specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md", "specs/etl/SPEC-ETL-001-清洗去重与成果归并.md", "docs/05-构件设计/algorithms/其他构件设计说明书.md §5.5", "contracts/openapi/output.openapi.yaml", "infra/db/migration/V1__baseline.sql"]
outputs: ["data-plane/collector/sources/catalog.py", "data-plane/collector/sources/cursor.py", "data-plane/etl/merge/registration.py", "data-plane/etl/index/local.py", "data-plane/bulk/**", "tests/bulk/**", "data-plane/README.md", "docs/06-测试/C2-03-B组万级合成数据采集质量报告.md", "docs/10-过程记录/交接/C2-03-20261217-B组交接.md"]
relatedSpec: "SPEC-COLL-001、SPEC-COLL-002、SPEC-ETL-001、SRS §7.3.4"
notes: "合成数据必须保留 SYNTHETIC 标题、.invalid 域名、synthetic=true 与 is_simulated；不编造真实来源或许可；写业务事实只经 etl/merge；质量报告固定分母并可由脚本复算；没有真实 ES 时使用明确标注的离线投影适配器，不冒充真实 ES 验收。2026-12-18 Agent 自评 4/5（已登记评审人吴昌骏）：实测发现并修正共前缀标题触发 Jaro-Winkler 误报、缺年份重复目标触发 missing_year 治理、重复抓取旧版本覆盖冲突、归并审计/来源关联全表扫描与本地投影逐文档重开连接等失效模式；真实 MySQL/ES 仍未联调。"
taskId: "C2-03"
group: "B"
stage: "代码编写第二阶段"
baseline: "8608a7a"
---

# B 组 C2-03 万级采集与增量更新

> **版本** v1.0　|　**日期** 2026-12-17　|　**负责人** 王立斌　|　**评审状态** 已提交评审
> **上游依据**：`docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md` C2-03、COLL-001/002、ETL-001、SRS §7.3.4
> **下游文档**：`prompts/README.md` 资产清单、[C2-03 交接](../../docs/10-过程记录/交接/C2-03-20261217-B组交接.md)

## 1. 使用场景

用于在代码第二阶段 B 组分支上完成 C2-03：在明确标识的合成数据上完成不少于 10,000 条四类成果入库，打通分页/游标、增量更新、重复抓取幂等、失败重试、来源登记与索引投影，并输出脚本可复算的数据量与质量报告。不用于真实来源采集、真实许可判断或扩大事实写入入口。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `AGENTS.md`、`data-plane/AGENTS.md`、`docs/09-协作规范/07-AI-Agent使用规范.md` | 协作、留痕、边界与路径约束 |
| 2 | `docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md` C2-03 | 目标、交付物、完成标志与边界 |
| 3 | `specs/collector/SPEC-COLL-001-数据源接入与合规准入.md`、`SPEC-COLL-002` | 来源登记项、限速与重试状态机 |
| 4 | `specs/etl/SPEC-ETL-001-清洗去重与成果归并.md`、`contracts/openapi/output.openapi.yaml` | 唯一写入口、字段与类型约束 |
| 5 | `docs/05-构件设计/algorithms/其他构件设计说明书.md` §5.5、SRS §7.3.4 | 重复率与完整率口径 |
| 6 | `data-plane/collector/**`、`data-plane/etl/**`、`infra/db/migration/V1__baseline.sql` | 现有采集、归并、索引实现与基线列 |

## 3. 提示词正文

```text
角色：B 组数据面工程师，在 feature/code/c2-03-b 上完成 C2-03。

任务：在带明确标识的合成数据上完成不少于 10,000 条四类成果入库，打通分页/游标、
增量更新、重复抓取幂等、失败重试与来源登记；跑通采集→清洗→去重→入库→索引全链路，
输出数据量、重复率、完整率、来源与许可分布报告，全部数字由脚本复现。

约束：
1. 只从既有唯一写入口 data-plane/etl/merge 写事实；不绕过 merge，不双写 ES。
2. 合成数据必须机器可检测：synthetic=true、SYNTHETIC 标题前缀、.invalid URL、is_simulated；
   不写成真实来源，不编造真实人员或许可。
3. 不采集个人敏感信息；清洗阶段隐私字段过滤规则不弱化。
4. 来源登记包含 robots_allowed/license/rate_limit/attribution，遵守单域 ≤1 req/s、
   并发 ≤2、Crawl-delay 与默认间隔；不引入真实密钥或机器绝对路径。
5. 不重复导入同一批记录凑数量；报告分母固定，禁止用不同分母换口径达标；
   重复率、完整率按 SRS §7.3.4 / 构件设计 §5.5 定义写明样本、种子、字段适用范围与校验。
6. 无真实 ES 时用明确标注的离线投影适配器验证同一 facts/OutputIndex 逻辑，
   不把离线投影写成真实 Elasticsearch 验收。
7. 所有 Python 代码带类型标注与中文职责注释/docstring；测试覆盖生成器确定性、
   游标恢复、重复抓取幂等、重试记录、来源登记、归并优化与报告复算。
8. 先落盘并登记实际提示词；新增留痕标注已提交评审，未经人工评审不提交。

输出：
- 可重复执行的采集/导入/报告脚本与命令行入口；
- 12 个合成来源登记记录、分页与增量游标记录、回执与失败重试日志；
- 不少于 10,000 条四类成果的隔离入库数据与索引投影；
- 数据量、重复率、完整率、来源与许可分布 JSON/Markdown 报告；
- 测试、文档与交接说明，列明已实测项与未实测项。

检查点：需要改变 DDL、契约、质量口径或真实基础设施时输出 STOP 并说明依据。
```

## 4. 输出格式要求

实现落在 `data-plane/collector`、`data-plane/etl`、`data-plane/bulk` 与 `tests/bulk`；运行产物写入相对路径 `build/c2-03/`。交接记录写入 `docs/10-过程记录/交接/C2-03-20261217-B组交接.md`，说明改动文件、命令、实测数字、限制与复现步骤。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 需要修改 MySQL 基线 DDL 或公开契约 | 暂停受影响部分，交由接口负责人/人工复核 |
| 质量指标口径变更或分母调整 | 交由项目负责人拍板，不自行改变 |
| 真实 ES、MySQL、RabbitMQ 不可用 | 保留离线验证并明确标注未实测，不冒充真实联调 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 用全库重复来源比例冒充 SRS 人工抽样残留重复率 | 口径混淆、指标虚高或虚低 | 同时列采集重复记录比例与固定种子分层抽样的残留重复率，写明合成真值来源 |
| 为达标把不适用字段计入完整率分母 | 完整率失真 | 固定每类必收字段清单与适用条件，缺失/非法值计 0，报告由数据库实际值计算 |
| 大规模归并退化为全表扫描 | 10,000 条耗时不可接受 | 候选索引/缓存优化并用小样本对照原语义 |
| 离线索引投影冒充真实 ES | 验收证据不实 | 报告与交接明确标注 `index_mode=offline-local-projection` 及真实 ES 未执行原因 |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 2026-12-18 | B 组 C2-03 万级采集与增量更新 | 已登记评审人吴昌骏（本轮无人工内容修订；Agent 自测自修不计入） | 4/5（Agent自评，已登记评审人吴昌骏） | 离线全链路与可复算报告可用；真实 MySQL/ES 未联调，已登记评审人吴昌骏与集成环境复验 |
