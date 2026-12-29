# TASK-transition-002 · 数据库补齐与迁移（T-02）

> 任务卡：路径相对仓库根，Markdown 链接相对本文件。流程见[协作规范 08](../../09-协作规范/08-任务拆解与Agent交接.md)。

## 1. 范围与责任

| 字段 | 内容 |
| --- | --- |
| 任务 ID / 阶段 ID | TASK-transition-002 / 过渡阶段 T-02 |
| 小组 / 类型 | B 组 / 共同维护（数据库主稿补齐） |
| 责任人 / 复核人 | 刘正阳 / 吕海齐 |
| 状态 / 日期 | 已完成（已合并 `develop` `6013d6b`；契约差异与映射结论于 2026-11-27 由 T-03 动作 11 登记）/ 2026-11-27 |
| 分支 / 共同基线提交 | 原分支 `group-b/design/database-t02` @ `e1e9aef`；已合并 `develop`（merge `6013d6b`）；共同基线 `cb0d02b` |
| 目标与非目标 | 目标：29 表补到 36 表、补齐 6 表字段、`col_source` 修正、生成 MySQL 8.0 基线迁移、同步四份文档。非目标：业务代码、ES 索引重建；PDF/Word 已另行完成，见交接补记 |
| 允许改动目录/文件 | `docs/05-构件设计/database/`（schema.sql、schema.dbml、MySQL字段字典.md、DDL验证记录.md、README.md、es/index-mapping.md、sql/ 对照稿标注）、`docs/05-构件设计/提交材料/数据库设计说明书/`（新建）、`infra/db/migration/`、`prompts/`、`docs/10-过程记录/` |
| 上游任务/依赖 / 解除条件 | T-01 契约（`cb0d02b` 已含 54 操作 + 2 ping）、T-00 SRS v2.4；依赖已达标，无解除条件 |
| 必读 AGENTS/README、SPEC 版本/契约 | 根 `AGENTS.md`、`docs/AGENTS.md`、[分工安排 T-02](../../00-课程要求/04-代码编写/01-过渡阶段分工安排.md)、`contracts/openapi/` v1.0、SPEC-PORT-001/COLL-001/002/ETL-001/002/INN-001/STAT-001 |
| 对照范围与冻结时点 | 不适用（共同维护）；B 组 24 表对照稿保留并标注已被 T-02 取代 |

## 2. 验收与执行计划

| 验收 ID | 可观察结果 | 验证命令/操作 | 证据位置 |
| --- | --- | --- | --- |
| AC-1 | 36 表、无 `out_update_record` | `information_schema.tables` 计数 | DDL验证记录.md §一 |
| AC-2 | 新增 7 表齐全 | 表清单比对 | DDL验证记录.md §一 |
| AC-3 | `col_task` 六态 + `result_status`，无 `PARTIAL_SUCCESS` | ENUM 取值导出 | DDL验证记录.md §三 |
| AC-4 | `sys_audit_log` 与 `AuditEvent` 字段一致 | 字段逐项比对 | DDL验证记录.md §三 |
| AC-5 | 校验三项、材料可空/上传者/字节上限有列 | 列存在性查询 | DDL验证记录.md §二 |
| AC-6 | MySQL 8.0 迁移 0 错误 | 隔离实例执行退出码 | DDL验证记录.md §一 |
| AC-7 | 表/字段/外键/ENUM 与文档一致 | 声明口径 vs 实际口径计数 | DDL验证记录.md §一、§四 |
| AC-8 | 契约字段有表列来源，派生字段有标注 | 字段→表列矩阵 | 契约字段映射矩阵.md |

预估时长与分段：约 4 段（①留痕与差异清单 ②DDL 与迁移实跑 ③文档同步 ④交接与检查）。段末检查点：DDL 定稿后交人工逐行审查，审查通过再进入文档同步收尾。
人工检查点：已确认——`col_task.status` 存储小写 ENUM、接口层返回大写；`sys_user.status` 取 `active/disabled`；`out_correction.status` 一期取 `submitted`。三项均由吴昌骏于 2026-11-30 复核。
实际任务提示词：`PRM-CODEGEN-009`（[prompts/codegen/PRM-CODEGEN-009-数据库补齐与MySQL迁移.md](../../../prompts/codegen/PRM-CODEGEN-009-数据库补齐与MySQL迁移.md)）。

## 3. 执行与验证

| 日期 / 执行者 | 改动/检查 | 实际结果 | 未运行项/原因 |
| --- | --- | --- | --- |
| 2026-11-26 / 刘正阳（Agent 协作） | 登记 PRM-CODEGEN-009 与本任务卡 | 已登记，已评审 | 提示词与任务卡需人工评审后才可提交 |
| 2026-11-26 / 刘正阳（Agent 协作） | `schema.sql` 29→36 表、`V1__baseline.sql` 生成 | 见 DDL验证记录.md | — |
| 2026-11-26 / 刘正阳（Agent 协作） | 概念 E-R 图重绘（23 实体/27 关系）并导出 PNG；说明书 tex 更新为 v2.0，附录按 36 表重建；两遍编译 PDF | 39 页、Overfull 0、目录 A.1–A.36 一致 | — |
| 2026-11-26 / 吕海齐 | DDL 逐行审查（15 张改动表） | 审查完成，取值按 DDL 验证记录 §五口径确认 | — |
| 2026-11-26 / 刘正阳（Agent 协作） | ES 模板补三个投影字段；登记复核与取值确认 | 两份模板解析通过，三字段齐全 | ES 索引重建待目标环境 |
| 2026-11-26 / 团队确认 | PR #21 合并至 `develop` | merge `6013d6b`；PR head 的 `docs` 检查通过 | 评审中的 P1/P2 遗留转 T-03 动作 11 |
| 2026-11-27 / 吴昌骏 | 按评审补回 `previous_application_id` 自指 CHECK；新增契约字段映射矩阵；修正“闭环”表述与版本记录 | 见 `schema.sql`、`schema.dbml`、`V1__baseline.sql`、`DDL验证记录.md`、`契约字段映射矩阵.md` | 当时环境无 MySQL 8.0 实例；后续已在 T-05 完成复跑与 T19 |
| 2026-11-27 / 吴昌骏 | T-03 动作 11 登记 D7、D12、D24～D27 与 M1～M5 结论；说明书 md/tex 升至 v2.1 并两遍编译 | DDL验证记录升级 v2.1、映射矩阵 §7 改写、说明书 39 页重编 | 当时无可用 MySQL 实例；后续已完成复跑与 T19 |

不得填写按后续流程记录的“通过”；保留失败原因与修复记录，不包含个人机器绝对路径。

## 4. 交付与接续

| 项 | 内容 |
| --- | --- |
| 交付物 | `schema.sql`、`schema.dbml`、`MySQL字段字典.md`、`DDL验证记录.md`、`契约字段映射矩阵.md`、`database/README.md`、`es/index-mapping.md`、`数据库设计说明书.md`（database 与提交材料两处）、`infra/db/migration/V1__baseline.sql` |
| 已收口事项 | 提交包改用同版 PDF（仓库不保留 Word）；版本署名已统一为吴昌骏；MySQL 8.0.45 复跑与 T19、36 表/30 CHECK 已在 T-05 的 DDL 验证记录收口；存量 `result_code`/`PARTIAL_SUCCESS` 迁移结论已登记。D7、D12、D24～D27 与 M1～M5 已于 T-03 动作 11 登记结论 |
| 下一步 | 有 8.0.45 实例后复跑 DDL 并补 T19 实测；按 v2.1 PDF 替换提交包 docx；统一版本署名后复核本卡 |

## 5. 后续收口（2026-11-30）

- 三项取值已按 DDL v2.3 确认：`col_task.status` 为小写 ENUM、接口层返回大写；`sys_user.status` 为 `active/disabled`；`out_correction.status` 一期仅 `submitted`。
- MySQL 8.0.45 复跑、T19 与 36 表/30 CHECK 已在 T-05 的 DDL 验证记录收口。
- 版本署名已统一为吴昌骏；提交包 docx 仍由同版 PDF 人工转换，不阻断代码阶段。
