# TASK-transition-002 · 2026-11-26 · 交接

> 任务卡：`docs/10-过程记录/任务/TASK-transition-002-数据库补齐与迁移.md`；本交接路径相对仓库根。

## 1. 当前状态

| 项 | 内容 |
| --- | --- |
| 分支 / 提交 | 原分支 `group-b/design/database-t02` @ `e1e9aef`，已合并 `develop`（merge `6013d6b`）；2026-11-27 的评审收口改动在工作区，未提交 |
| 共同基线 | `cb0d02b`（2026-11-25，含 T-00 SRS v2.4 与 T-01 契约 v1.0 的 54 操作 + 2 ping） |
| 任务状态 | 待收口（后续完善项并入 [T-03 动作 11](../../00-课程要求/04-代码编写/01-过渡阶段分工安排.md)） |
| 规范版本 | 根 `AGENTS.md`（含 2026-11-23 的 §8.1 Markdown 与 LaTeX 规范）、`docs/09-协作规范/07`、分工安排 §T-02 |
| 实际提示词 | `PRM-CODEGEN-009`（[提示词](../../../prompts/codegen/PRM-CODEGEN-009-数据库补齐与MySQL迁移.md)），已登记于 `prompts/README.md` |

## 2. 改动文件

| 文件 | 改动 |
| --- | --- |
| `docs/05-构件设计/database/schema.sql` | 29→36 表；补 6 表字段；`clm_claim_request` 加申诉受理；`col_source` 加登记字段；新增 7 表 |
| `docs/05-构件设计/database/schema.dbml` | 由 `schema.sql` 重新生成（922 行），25 个枚举、36 表、49 外键 |
| `docs/05-构件设计/database/MySQL字段字典.md` | 由 MySQL 8.0.45 实际元数据重新生成（629 行），含「派生字段（不落库）」一节 |
| `docs/05-构件设计/database/DDL验证记录.md` | 重写为 36 表基线记录（v2.0），保留 v1.0 摘要为 §八 |
| `docs/05-构件设计/database/README.md` | 主稿改为 T-02 基线，A/B 稿标注已被取代 |
| `docs/05-构件设计/database/es/index-mapping.md` | 补 `merged_into`／`is_deleted`／`content_hash` 投影与 `title_norm` 不投影说明 |
| `docs/05-构件设计/database/数据库设计说明书.md` | v2.0：表数、新增表、验证段与版本/修订记录 |
| `docs/05-构件设计/提交材料/数据库设计说明书/数据库设计说明书.md` | 新建提交版入口（正文单一来源指向工作稿） |
| `infra/db/migration/V1__baseline.sql` | 新增，由 `schema.sql` 同源生成 |
| `prompts/codegen/PRM-CODEGEN-009-数据库补齐与MySQL迁移.md`、`prompts/README.md` | 新增提示词并登记 |
| `docs/10-过程记录/任务/TASK-transition-002-数据库补齐与迁移.md`、`docs/10-过程记录/AI使用日志.md` | 任务卡与 `LOG-20261126-001` |

## 3. 实际命令与结果

| 命令/操作 | 结果 |
| --- | --- |
| 隔离实例启动（MySQL 8.0.45，独立数据目录，3307 端口） | 成功，`SELECT VERSION()` = 8.0.45 |
| 全量导入 `infra/db/migration/V1__baseline.sql` 到空库 `asp_t02` | `exit=0`，无错误输出 |
| `information_schema` 计数 | 36 表／264 列／49 外键／21 唯一键／28 CHECK／119 索引对象／25 ENUM 列／4 生成列 |
| 18 项功能用例（见 DDL 验证记录 §三） | 全部通过 |
| DBML 生成器回归 | 21 张未改动表与原稿逐字节一致，8 张改动表与 7 张新表按预期差异 |
| 字段字典生成器回归 | 21 个未改动小节与原稿一致，8 个改动小节按预期差异 |
| `npm run check:docs` | 见 §5（需放开沙箱后执行） |
| `git diff --check` | 无输出 |
| E-R 图几何自检（节点重叠/端点边框/折线穿行） | 23 实体、27 关系、问题 0 |
| `xelatex` 两遍编译（TeX Live 2026） | 0 错误、0 Overfull、39 页；目录 A.1–A.36 与正文一致 |
| LaTeX/PDF 编译 | 已完成：39 页，附录按 36 表重建，Overfull 0 |

## 4. 后续处理与收口

| 编号 | 事项 | 当前结论 | 影响范围 | 责任人 |
| --- | --- | --- | --- | --- |
| H-01 | DDL 逐行人工审查 | 已完成（复核人吕海齐，2026-11-26） | — | — |
| H-02 | 三项取值确认 | 已按 DDL 验证记录 §五 D1、D22、D23 口径确认 | — | — |
| H-03 | PDF/Word 内嵌图缩放 | Word 稿已删除；PDF 内嵌图为整图缩放，提交版以 PDF 为准，原图 `概念ER图.png` 保留在 figures | 课程提交材料可用性 | 刘正阳 |
| H-04 | 概念 E-R 图重绘 | 已完成并经核对（23 实体/27 关系，PNG 2600×2376） | — | — |
| H-05 | 提交版说明书是否维持入口式写法 | 维持「正文单一来源」的入口式写法，提交版为 PDF | 提交包结构 | 组长 |
| H-06 | B 组对照稿归档位置 | 保留在 `docs/04-架构设计/comparison/group-b/` 作为历史对照，不移动 | 目录整洁度 | 组长 |
| H-07 | ES 模板三个投影字段 | 已在 T-03 契约字段矩阵确认，随索引重建生效 | 检索侧 | 检索负责人 |

## 5. 机器检查局限

- `npm run check:docs` 在本沙箱会因 Node 子进程调 git 报 `EPERM`，需单次放开权限或由本地终端执行；**按后续流程记录的检查不能记为通过**。PR head 已由评审本地实跑 0 问题；2026-11-27 收口改动需复跑。
- 迁移验证使用的是隔离实例而非目标 RDS；MySQL 8.0.45 与本机既有实例版本一致，但未覆盖生产参数。
- DBML、字段字典与说明书附录均由脚本从 DDL/实际元数据生成，脚本未入库；后续改 DDL 时需按同一方法重跑，避免三份文件与 PDF 漂移。
- 说明书正文为手工维护（脚本的成员表口径不适用于数据库文档），改 Markdown 后须同步改 tex 并重编译，不能只改一侧。

## 6. 下一步

1. 按 [T-03 动作 11](../../00-课程要求/04-代码编写/01-过渡阶段分工安排.md) 取得 D7/D12/D24-D27 与 M1-M5 的确认结论并登记。
2. 在可用 MySQL 8.0.45 实例复跑迁移与 T19，补真实输出。
3. 统一 MD/TeX/PDF/docx/提交材料入口的版本与署名，替换提交包 docx、复制 PDF。
4. 复跑 `npm run check:docs`、`git diff --check`，确认后再提交。

## 7. 2026-11-27 补记

- PR #21 已合并 `develop`（merge `6013d6b`，父提交 `cb0d02b`、`e1e9aef`），本地 `develop` 已快进对齐。
- 按评审补回 `previous_application_id` 自指 CHECK（`schema.sql`、`schema.dbml`、`V1__baseline.sql`），新增 `契约字段映射矩阵.md`，并把“闭环”改为“登记”。
- 后续完善：CHECK 复跑与 T19（本机无 MySQL 8.0 实例）、D7/D12/D24-D27 与 M1-M5 确认、存量迁移判断、提交包 docx/PDF 替换。上述事项见 T-03 动作 11。
