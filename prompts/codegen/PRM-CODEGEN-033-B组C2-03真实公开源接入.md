---
id: PRM-CODEGEN-033
category: codegen
purpose: "在 C2-03 合成链路基础上接入可合规访问的公开元数据真实源（OpenAlex API），保留人工准入门禁与合成隔离"
version: "1.0.1"
model: "deepseek-flash (DeepSeek Harness)"
owner: 王立斌
created: "2026-12-18"
lastEvaluated: "2026-12-18"
effectScore: 4
inputs: ["prompts/codegen/PRM-CODEGEN-027-B组C2-03万级采集与增量更新.md", "specs/collector/SPEC-COLL-001-数据源接入与合规准入.md", "specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md", "specs/etl/SPEC-ETL-001-清洗去重与成果归并.md", "docs/01&02-需求调研&需求建模/01-需求调研/数据源调研记录表.md", "docs/01&02-需求调研&需求建模/01-需求调研/合规评估报告.md", "data-plane/collector/**", "data-plane/etl/**"]
outputs: ["data-plane/collector/sources/real.py", "data-plane/collector/sources/openalex.py", "data-plane/bulk/real_pipeline.py", "data-plane/bulk/real_report.py", "data-plane/config/c2-03-openalex.json", "tests/bulk/test_real_source.py"]
relatedSpec: "SPEC-COLL-001、SPEC-COLL-002、SPEC-ETL-001"
notes: "真实源接入必须保留 robots_allowed/license/rate_limit/attribution 与人工许可批准门禁；不得由代码或 Agent 自行把真实源标为 approved；不得采集全文或个人敏感信息；不新增真实密钥；合成源继续强制 .invalid 与 SYNTHETIC 标记且不得进入正式链路。公开元数据源（OpenAlex API）只读抓取须先检查 robots.txt、按域限速、失败关闭，并默认以离线可注入 transport 测试。2026-12-18 Agent 自评 4/5（已登记评审人吴昌骏）：实现真实源模型/登记分支、OpenAlex 白名单映射、robots 失败关闭预检、cursor 分页/免费公开 API 增量（from_publication_date）/重抓与正式 merge/报告；离线测试 11 项通过，数据面相关套件 178 passed；按指令在 build/ 临时批准副本完成有限只读在线烟测（首次 from_updated_date 返回 403 付费 daily sync 限制，修正为 from_publication_date 后退出 0；有效成果 3、重抓幂等 true、10 项验收通过）；仓库配置保持 permission_status=pending、publish_real=false，未使用 API key，真实 MySQL/ES 未联调。"
taskId: "C2-03"
group: "B"
stage: "代码编写第二阶段"
baseline: "8608a7a"
---

# B 组 C2-03 真实公开源接入

> **版本** v1.0.1　|　**日期** 2026-12-18　|　**负责人** 王立斌　|　**评审状态** 已提交评审
> **上游依据**：`prompts/codegen/PRM-CODEGEN-027-B组C2-03万级采集与增量更新.md`、COLL-001/002、ETL-001、数据源调研记录表与合规评估报告
> **下游文档**：`prompts/README.md` 资产清单、真实源接入交接与运行说明

## 1. 使用场景

用于在 C2-03 合成链路已跑通后，接入合规可用的公开元数据真实来源（优先 OpenAlex REST API），验证真实来源登记、游标分页、增量更新、重复抓取幂等、失败重试、正式清洗归并和索引投影。不用于人工批准许可、不用于绕过登录/验证码/robots、不用于采集论文或专利全文、不用于抓取收费数据库或未批准的站点。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `AGENTS.md`、`data-plane/AGENTS.md`、`docs/09-协作规范/07-AI-Agent使用规范.md` | 协作、留痕、边界与路径约束 |
| 2 | `specs/collector/SPEC-COLL-001-数据源接入与合规准入.md`、`SPEC-COLL-002` | 来源准入、red lines、限速与重试契约 |
| 3 | `specs/etl/SPEC-ETL-001-清洗去重与成果归并.md` | 唯一写入口、公开字段与隐私过滤 |
| 4 | `docs/01&02-需求调研&需求建模/01-需求调研/数据源调研记录表.md`、`合规评估报告.md`、`领域分类方案.md` | 真实源许可、robots 结论、增量字段与领域映射口径 |
| 5 | `data-plane/collector/sources/**`、`data-plane/collector/scheduler/**`、`data-plane/etl/merge/**`、`data-plane/bulk/**` | 现有合成实现与需保留的隔离边界 |

## 3. 提示词正文

```text
角色：B 组数据面工程师，在 feature/code/c2-03-b 上为 C2-03 接入真实公开元数据源。

任务：在不破坏既有合成链路与门禁的前提下，实现真实公开来源（OpenAlex REST API）的
来源模型/登记、游标分页与增量、robots 检查、限速重试、公开元数据映射、正式清洗
（formal=True）与唯一入口 merge、索引投影与质量报告，并补齐离线可重复测试。

约束：
1. 真实源配置的 permission_status=approved 属于数据负责人/合规责任人人工结论；
   代码与 Agent 不得冒充批准；离线测试可使用明确标注为测试夹具的批准值。
2. 合成源隔离不可削弱：synthetic=true 必须继续绑定 .invalid 域名、SYNTHETIC 标题；
   Source/登记校验按 synthetic 分支；formal 链路拒绝任何合成记录。
3. 不新增第三方依赖；只采公开元数据字段，不采全文、不存原始大响应；
   隐私字段过滤与清洗规则不弱化；不读取/输出真实密钥，凭证仅来自 ASP_* 环境变量。
4. 真实源必须声明并校验 robots_allowed/license/rate_limit/attribution；
   运行前检查 robots.txt 失败关闭；域名必须与注册域一致；单域 ≤1 req/s、
   并发 ≤2、间隔 max(Crawl-delay, 默认 10s, 硬下限 2s)。
5. 只走 data-plane/etl/merge 写事实；ES/本地投影只读派生；不修改 MySQL 基线 DDL、
   OpenAPI 契约或既有 SPEC；未经授权不 commit/push/merge/切分支。
6. 真实源正式公开投影必须显式策略开关并拒绝合成记录；报告不得把离线投影写成真实 ES 验收。
7. 新增提示词与留痕先落盘登记并标已提交评审；所有 Python 代码带类型标注与中文注释。

输出：
- 真实源模型/登记校验（保留红线与合成隔离）；
- OpenAlex 真实 HTTP 适配器（robots、限速、cursor 分页、免费公开 API 的
  from_publication_date 增量、重试、仅公开元数据、快照 synthetic=false 标记）；
- 正式链路编排与真实源报告（数据量、重复/未变、完整率、来源与许可分布、游标/重试）；
- 配置模板、离线 mock HTTP 测试与最少量的真实只读验证说明（受人工许可门禁约束）。
```

## 4. 输出格式要求

实现落在 `data-plane/collector/sources`、`data-plane/collector/scheduler`、`data-plane/etl/merge`、`data-plane/etl/index`、`data-plane/bulk`、`data-plane/config` 与 `tests/bulk`；运行产物写入已被忽略的 `build/` 相对路径。新增留痕写入 `docs/10-过程记录/交接/`、AI 使用日志、提示词评估与 `data-plane/README.md`，均标已提交评审。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 真实源 `permission_status=approved` 与许可使用 | 由数据负责人/合规责任人人工复核并批准；代码只校验配置，不代替审批 |
| 正式真实事实是否公开投影（`is_public`） | 需显式策略开关与人工复核公开范围，不允许默默公开或把合成数据公开为真实 |
| 在线抓取规模与 API 预算 | 仅在批准后执行有限分页只读烟测；遵守 robots、限速与匿名预算，不申请密钥 |
| 涉及修改基线 DDL/契约/SPEC | 输出 STOP 等待人工复核 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 把真实源注册成合成或反之 | 绕过合成隔离或误拦真实源 | 按 `synthetic` 显式分支校验；合成保持 `.invalid`/SYNTHETIC，真实要求公网域名与 http_json |
| 直接抓取站点网页绕过 API 规则 | robots 禁止查询路径、触发封禁 | 固定 API base_url 且 host 必须等于注册 domain；运行前 robots.txt 校验失败关闭 |
| 用响应原始对象整包落快照 | 可能存入全文/隐私/大响应 | 只映射白名单公开元数据字段，摘要由倒排索引重建并截断 |
| 把正式真实事实默认隐藏或冒充已公开 | 索引为空或越过人工公开门禁 | 显式 `publish_real` 开关，仅正式非合成记录可公开，并在报告标注人工复核状态 |
| 离线 mock 测试冒充在线验证 | 证据不实 | 报告区分 mock transport 与真实在线烟测，未在线运行项明确标注 |
| 误用付费 daily sync 增量过滤 | 免费公开 API 对 `from_updated_date`/`from_created_date` 返回 HTTP 403“Plan upgrade required” | 固定使用免费公开 API 支持的 `from_publication_date`，模型校验拒绝其他增量过滤；不申请/保存密钥或绕过付费限制 |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 2026-12-18 | B 组 C2-03 真实公开源（OpenAlex API）接入与正式链路 | 已登记评审人吴昌骏（本轮无人工内容修订；Agent 自测自修不计入） | 4/5（Agent自评，已登记评审人吴昌骏） | 离线全链路与人工准入门禁可用；未在线烟测，真实 MySQL/ES 未联调，已登记评审人吴昌骏与许可批准后在线复验 |
| 2026-12-18（补充） | 同任务在线有限只读烟测（PRM 修订为 v1.0.1） | 已登记评审人吴昌骏（用户仅指示执行在线测试并继续；Agent 自测自修不计入） | 4/5（Agent自评，已登记评审人吴昌骏） | `build/` 临时批准副本最小分页烟测：首次 `from_updated_date` 403（付费 daily sync）后改为 `from_publication_date`，重跑 3 任务 SUCCESS、robots 3/3、有效成果 3、完整率 96.6667%、重抓幂等、10 项验收全过；仅本地投影、未联调真实 MySQL/ES、仓库配置仍 pending |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。
