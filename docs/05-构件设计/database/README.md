# 数据库设计（构件设计阶段）

> **上游依据**：[任务书 二·（五）1](../../00-课程要求/01-任务书/任务书全文.md)；SRS v2.2 §3.8 表 3-1；[架构设计](../../01-项目框架与架构设计.md) §6.1～§6.4；已生效 SPEC（COLL-001/002、ETL-001/002、PORT-001、SRCH-001/002、STAT-001）；ADR-001/004。
> **下游文档**：[数据库设计说明书](./数据库设计说明书.md)、功能实现的 Flyway 迁移、[API 设计](../api/README.md)。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-15 | 吴文轩 / 评审时指派 | 建立目录与交付骨架：说明书、dbml 模型、DDL 脚本 |
| v0.2 | 2026-11-16 | 吴文轩 / 评审时指派 | E-R 图改由 CodeArts 手绘并归档 SVG；VARCHAR 统一 256；补 AI 使用记录、任务卡、字段字典 md |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-15 | 吴文轩 | 建立目录说明与文件索引；评审状态：待评审 |
| 2026-11-16 | 吴文轩 | 说明书嵌入 CodeArts 终稿图（矢量），增加横排附录 B；补 v0.2 文件索引 |
| 2026-11-17 | 吕海齐（审核人，用户指定） | 用户授权阶段设计归档审核；已确认共同规则优先，剩余实施/验证项由吕海齐跟进，详见阶段审核任务卡 TASK-component-b-review-001 |

## 目录结构

| 路径 | 内容 |
| --- | --- |
| [`数据库设计说明书.md`](./数据库设计说明书.md) / `.tex` / `.pdf` | 主交付：概念模型、逻辑模型、数据字典、索引、ES 映射、缓存、容量、一致性、迁移、追溯；PDF 由 XeLaTeX 编译，含横排附录 B |
| [`字段字典.md`](./字段字典.md) / `字段字典.txt` | 24 表逐字段说明（类型/可空/键/说明），供接口映射 |
| [`model/asp-schema.dbml`](./model/asp-schema.dbml) | **模型事实源**（dbml）：24 张表、字段、索引、关系 |
| [`model/er-diagram-final.png`](./model/er-diagram-final.png) | E-R 图（3600×2420，由 SVG 重渲染，体积已压缩） |
| [`model/er-diagram-final.pdf`](./model/er-diagram-final.pdf) | E-R 图 300dpi 封装（供 LaTeX 嵌入） |
| [`model/src/数据库ER图.svg`](./model/src/) | **可编辑源文件**（CodeArts 导出 SVG） |
| [`sql/V1__init_schema.sql`](./sql/V1__init_schema.sql) | 可执行 DDL（MySQL 8.0 / Flyway `V1`） |
| [`es/index-mapping.md`](./es/index-mapping.md) | ES 索引映射、分词、分面、别名与重建校验 |
| [`es/mappings/`](./es/mappings/) | 三份可直接 PUT 的 index template（outputs / scholars / institutions） |
| [`B组-数据库设计-AI使用记录.md`](./B组-数据库设计-AI使用记录.md) | AI 使用范围、人工修正案例、验证方式 |
| [`TASK-component-b-001-数据库设计.md`](./TASK-component-b-001-数据库设计.md) | 任务卡：责任人、交付物、验收标准、交接说明 |
| [`DDL验证记录.md`](./DDL验证记录.md) | DDL 实跑结果（表数/主键/索引/默认值/事务/唯一约束） |

## 使用方式

1. **看结构**：先读说明书 §3 概念模型与 §4 表清单；
2. **改结构**：先改 `model/asp-schema.dbml`，再同步 `sql/V1__init_schema.sql`，两者必须一致；
3. **验证**：`dbml` 可导入 dbdiagram.io 查看；DDL 在 MySQL 8.0 上执行 `V1__init_schema.sql` 应无错；
4. **引用**：字段级约束以本目录为准，`contracts/schemas/` 为接口层契约，不在此重复定义；
5. **重建 PDF**：`python tools/build_spec_tex.py`（md → tex → 注入横排附录与中文字体 → XeLaTeX 两遍）。

## 图与源文件说明

| 项 | 说明 |
| --- | --- |
| 绘制工具 | 华为云 CodeArts Modeling（人工绘制，非脚本生成） |
| 导出能力 | 该版本**仅支持导出图片**（PNG / JPEG / SVG），**不提供工程包导出** |
| 源文件 | 可编辑矢量源 `model/src/数据库ER图.svg` 已归档；逻辑模型源以 `model/asp-schema.dbml` 为准 |
| 嵌入方式 | 由 SVG 以 2 倍分辨率重渲染后嵌入 LaTeX；中文 SVG 转纯矢量 PDF 的工具链在本机不可用（详见 `DDL验证记录.md` 同目录说明） |

## 当前状态

| 项 | 状态 |
| --- | --- |
| 8 类核心表 | 已设计（学者、机构、成果、署名关系、领域、认领申请、采集任务、审计日志） |
| 扩展表 | 已设计（四类成果扩展、来源引用、更新记录、分片日志、审核决定、账号角色、统计快照、Outbox） |
| E-R 图 | **终稿已完成**（CodeArts，24 表 / 27 关系），SVG 源已归档 |
| 说明书 PDF | 已由 XeLaTeX 编译（16 页，含横排附录 B） |
| ES 映射 | 已交付（`es/index-mapping.md` + 3 份 template），待检索负责人复核字段口径 |
| DDL 实跑 | **已通过**（MySQL 9.4，24 表/0 无主键/217 字段；见 [`DDL验证记录.md`](./DDL验证记录.md)）；8.0 待复验 |
| 评审 | 吕海齐；2026-11-17用户授权阶段设计归档，实施验证另列 |
