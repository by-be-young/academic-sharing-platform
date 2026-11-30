# 数据库设计（构件设计阶段）

> 本目录当前的主稿是**过渡阶段基线 v2.3（36 表）**，见下节。项目组 v1.0（29 表）与 历史版本 v0.2（24 表）作为阶段成果保留，用于追溯与对照，不再作为提交或迁移基线。
>
> **提交口径（2026-11-29）**：课程提交包使用本目录的 `schema.sql`（DDL）、`schema.dbml`（物理模型）、`MySQL字段字典.md`（字段字典）与 [数据库设计说明书](../../05-构件设计/提交材料/数据库设计说明书/数据库设计说明书.md)；`infra/db/migration/V1__baseline.sql` 是同一事实源的迁移脚本。`model/`、`sql/`、`字段字典.md` 属 历史版本对照稿，保留并标注已被取代。

## 版本变更历史

当前主稿为过渡阶段基线 v2.3（36 表）。

过渡阶段按 [分工安排 §T-02](../../00-课程要求/04-代码编写/01-过渡阶段分工安排.md) 把表数从 29 补齐到 36，并与 `contracts/openapi/` v1.0 逐字段对齐。

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v2.0 | 2026-11-26 | 刘正阳 / 吴昌骏 | 补 6 表字段与 `col_source` 登记字段，新增 7 表到 36 表；生成 `infra/db/migration/V1__baseline.sql`，在 MySQL 8.0.45 实跑 0 错误；同步 DBML、字段字典、验证记录、契约字段映射矩阵与说明书 |
| v2.1 | 2026-11-27 | 林绍宁、刘正阳 / 吴昌骏 | 表基线不变；登记 D7/D12/D24～D27 与 M1～M5 结论，说明书与 ES 映射说明同版更新；提交包 PDF 与 docx 同步为 39 页 36 表版 |
| v2.2 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 表基线保持 36 表；补申请快照、可见性持久化与缺项登记约束，同步 DDL、字段字典、契约映射、说明书与提交版 PDF |
| v2.3 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 补记 ES 模板在 Elasticsearch 8.15.3 + IK/Pinyin 环境的实跑验证；说明书、TeX 与提交版 PDF 同版更新 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-29 | 邹恒洲 | 提交版同步 v2.2；补申请快照、可见性持久化与缺项登记约束 |
| 2026-11-30 | 刘凯文 | 按 T-07 动作 6 统一为模板四列表头并补审核人吴昌骏（2026-11-30）、新增修订记录；同步当前基线为 v2.2 |
| 2026-11-30 | 吴昌骏 | 审核通过；确认 36 表、267 列、30 CHECK 与迁移脚本和契约一致 |
| 2026-11-30 | 吴昌骏 | 补记 ES 模板实跑验证；当前基线升至 v2.3，提交版 PDF 同步重编 |

新增 7 表：`out_source_record`（来源级记录与指纹）、`out_correction`（纠错受理）、`gov_governance_item` / `gov_governance_action`（治理项与治理动作，含预览、幂等键、前后值）、`sys_role` / `sys_user_role` / `sys_role_permission`（角色与四类权限码）；按分工要求不建 `out_update_record`。

补字段的 6 表：`out_output`（归一标题、内容指纹、归并目标、逻辑删除）、`col_task`（六态 + `result_status`、`attempt`、动作、进度时间、计数、失败原因、下游就绪状态）、`clm_claim_material`（可空归属、上传者、绑定时间、字节上限 5,000,000）、`clm_claim_review`（三项勾选与通过前置 CHECK）、`sys_audit_log`（按 `AuditEvent` 重定字段）、`sys_user`（口令散列、邮箱、状态、令牌版本、创建时间）；`clm_claim_request` 增加申诉受理类型与队列状态；`col_source` 增加注册表版本、状态、准入结论与校验依据。

### 文件

- [MySQL DDL](schema.sql) · [DBML 物理模型](schema.dbml) · [MySQL 字段字典](MySQL字段字典.md) · [契约字段映射矩阵](契约字段映射矩阵.md) · [DDL 实跑验证记录](DDL验证记录.md)
- [迁移脚本](../../../infra/db/migration/V1__baseline.sql)
- [数据库设计说明书](数据库设计说明书.md) · [提交版](../../05-构件设计/提交材料/数据库设计说明书/数据库设计说明书.md)
- [概念 E-R 图](概念ER图.png) · [LogicFlow JSON](概念ER图.logicflow.json) · [编辑页](概念ER图.html)
- [Elasticsearch 索引映射](es/index-mapping.md) · [成果索引模板](es/mappings/asp_outputs.template.json)
- 根目录 `asp_outputs.template.json` 为 A 组历史稿，不作为当前模板；当前三份模板以 `es/mappings/` 为准。

### 校验口径

`schema.sql`、`schema.dbml`、`MySQL字段字典.md` 三者的表数、列数、外键与 ENUM 必须一致；`DDL验证记录.md` 同时给出**声明口径**（DDL 文本）与**实际口径**（information_schema，含 MySQL 自动补建的外键索引）两套计数，避免核对时误判缺索引。`V1__baseline.sql` 由 `schema.sql` 同源生成，不单独手工修改。

## 项目组主稿（v1.0，已被 T-02 基线取代）

当前为数据库设计评审稿 v1.0，编制日期 2026-11-13。

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-13 | 林绍宁 | 首版概念 E-R 图与设计事项 |
| v0.2 | 2026-11-13 | 林绍宁 | 明确每条署名可关联零到多个机构 |
| v1.0 | 2026-11-13 | 林绍宁 | 完成字段字典、物理模型、DDL、索引与缓存设计，形成说明书评审稿 |

### 文件

- [数据库设计说明书](数据库设计说明书.md) · [LaTeX](数据库设计说明书.tex) · [PDF](数据库设计说明书.pdf)
- [概念 E-R 图](概念ER图.png) · [LogicFlow JSON](概念ER图.logicflow.json) · [编辑页](概念ER图.html)
- [MySQL 字段字典](MySQL字段字典.md) · [DBML 物理模型](schema.dbml) · [MySQL DDL](schema.sql)
- [Elasticsearch 成果索引模板](es/mappings/asp_outputs.template.json)。分面与 Redis 策略见说明书。

在浏览器打开编辑页，选择同目录的 LogicFlow JSON，修改后点击「保存 JSON」。编辑页联网加载固定版本 LogicFlow 2.2.5。物理模型可用支持 DBML v2 的编辑器打开。DDL 在空的 MySQL 8.0.16 及以上数据库中执行，数据库字符集用 utf8mb4。MySQL 生成列以 DDL 为准，DBML 在列注释中保留生成表达式。

### 自查

- [x] 概念 E-R 图、可编辑源文件与导出图。
- [x] 八类核心表与配套表的字段字典。
- [x] MySQL 物理模型、DDL 和独立数据库验证。
- [x] Elasticsearch 字段、分词、分面及 Redis 热点缓存设计。
- [x] 数据库设计说明书评审稿。
- [x] 负责人已复核 DDL，并核对同版 PDF 的字体、目录、插图和跨页表格；仓库不保留 Word。

设计依据为[业务对象清单](../../03-需求分析/业务对象清单.md)、[项目数据架构](../../01-项目框架与架构设计.md)和[构件设计提交要求](../../00-课程要求/03-分组汇报研讨要求/05-构件设计成果分组汇报研讨要求.md)。

## 历史版本对照稿（v0.2，编制人吴文轩；历史对照，已被 T-02 基线取代）

> 本稿为构件阶段独立对照成果，保留用于追溯。`model/asp-schema.dbml`、`sql/V1__init_schema.sql`、`字段字典.md`／`字段字典.txt` 均**不再作为迁移或提交基线**，当前基线见上文 T-02 小节。

> 上游依据：任务书 二·（五）1；SRS v2.5 §3.8 表 3-1；架构设计 §6.1～§6.4；已生效 SPEC；ADR-001/004。

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-15 | 吴文轩 / 评审时指派 | 建立目录与交付骨架：说明书、dbml 模型、DDL 脚本 |
| v0.2 | 2026-11-16 | 吴文轩 / 评审时指派 | E-R 图改由 CodeArts 手绘并归档 SVG；VARCHAR 统一 256；补 AI 使用记录、任务卡、字段字典 md |
| v0.2 | 2026-11-17 | 吕海齐 / 吴昌骏 | 授权阶段设计归档审核；共同规则优先，剩余实施/验证项由吕海齐跟进，详见 TASK-component-b-review-001 |

### 文件索引

| 路径 | 内容 |
| --- | --- |
| [`字段字典.md`](./字段字典.md) / `字段字典.txt` | 24 表逐字段说明（类型/可空/键/说明），供接口映射 |
| [`model/asp-schema.dbml`](./model/asp-schema.dbml) | 模型对照源：24 张表、字段、索引、关系 |
| [`model/er-diagram-final.png`](./model/er-diagram-final.png) | E-R 图（3600×2420，由 SVG 重渲染） |
| [`model/er-diagram-final.pdf`](./model/er-diagram-final.pdf) | E-R 图 300dpi 封装（供 LaTeX 嵌入） |
| [`model/src/数据库ER图.svg`](./model/src/) | 可编辑源文件（CodeArts 导出 SVG） |
| [`sql/V1__init_schema.sql`](./sql/V1__init_schema.sql) | 可执行 DDL（MySQL 8.0 / Flyway `V1`） |
| [`es/index-mapping.md`](./es/index-mapping.md) | ES 索引映射、分词、分面、别名与重建校验 |
| [`es/mappings/`](./es/mappings/) | 三份可直接 PUT 的 index template（outputs / scholars / institutions） |
| 历史数据库设计 AI 使用记录保存在 `docs/10-过程记录/差异对照/构件设计阶段/` | AI 使用范围、人工修正案例、验证方式 |
| [`TASK-component-b-001-数据库设计.md`](../../10-过程记录/任务/TASK-component-b-001-数据库设计.md) | 任务卡：责任人、交付物、验收标准、交接说明 |
| [`DDL验证记录.md`](./DDL验证记录.md) | DDL 实跑结果（表数/主键/索引/默认值/事务/唯一约束） |

### 图与源文件说明

| 项 | 说明 |
| --- | --- |
| 绘制工具 | 华为云 CodeArts Modeling（人工绘制，非脚本生成） |
| 导出能力 | 该版本仅支持导出图片（PNG / JPEG / SVG），不提供工程包导出 |
| 源文件 | 可编辑矢量源 `model/src/数据库ER图.svg` 已归档；逻辑模型源以 `model/asp-schema.dbml` 为准 |
| 嵌入方式 | 由 SVG 以 2 倍分辨率重渲染后嵌入 LaTeX；中文 SVG 转纯矢量 PDF 的工具链在本机不可用 |

### 当前状态

| 项 | 状态 |
| --- | --- |
| 8 类核心表 | 已设计（学者、机构、成果、署名关系、领域、认领申请、采集任务、审计日志） |
| 扩展表 | 已设计（四类成果扩展、来源引用、更新记录、分片日志、审核决定、账号角色、统计快照、Outbox） |
| E-R 图 | 终稿已完成（CodeArts，24 表 / 27 关系），SVG 源已归档 |
| 说明书 PDF | 已由 XeLaTeX 编译（16 页，含横排附录 B） |
| ES 映射 | 已交付（`es/index-mapping.md` + 3 份 template），字段口径按 D27 统一 |
| DDL 实跑 | 已通过（MySQL 9.4，24 表/0 无主键/217 字段）；8.0 已复验 |
| 评审 | 吕海齐；2026-11-17 授权阶段设计归档，实施验证另列 |

## 合并状态与决策

| 项 | A 主稿 | B 对照稿 | 状态 |
| --- | --- | --- | --- |
| 表数量 | 29 表／35 外键／11 ENUM | 24 表／217 字段／0 外键／0 ENUM | 已定：以 A 为骨架补到 36 表（`schema.sql`、`schema.dbml`、`MySQL字段字典.md` 已同步） |
| DDL 验证 | MySQL 8.0.45 实跑通过（含反例） | MySQL 9.4 实跑通过 | 已定：基线在 MySQL 8.0.45 实跑 0 错误；2026-11-29 完整基线复跑通过，29 个 CHECK 与 T19 已验证，见 [DDL 验证记录](DDL验证记录.md) |
| E-R 图 | LogicFlow 可编辑源 + PNG | CodeArts SVG + PNG + PDF | 已按 36 表重绘：LogicFlow 图源 23 个实体、27 条关系，`概念ER图.png` 由同一图源导出 2600×2376；历史版本 CodeArts 图保留为历史对照 |
| 说明书 | md／tex／pdf／docx | md／tex／pdf | 提交版已落到 [提交材料/数据库设计说明书](../../05-构件设计/提交材料/数据库设计说明书/数据库设计说明书.md)；本目录版本作为内部工作稿保留 |
| ES 映射 | 1 份 outputs 模板 | 3 份模板 + 字段口径文档 | 已按 B 的三索引结构补 A 的字段，见 [es/index-mapping.md](es/index-mapping.md) |

PDF 已按 v2.3 正文重编译（40 页，附录含 36 表字段字典，Overfull 0）；仓库不保留 Word 文档，提交包使用同版 PDF；版本署名口径见 [T-03 动作 11](../../00-课程要求/04-代码编写/01-过渡阶段分工安排.md)。
