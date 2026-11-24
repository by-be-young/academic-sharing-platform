# 构件设计提交材料（作业 5）

> 课程作业 5 提交包索引。按《构件设计成果分组汇报研讨要求》表 2 的 9 类材料组织，包内文件按“序号-文件名-团队名”命名。团队名为“格物志”，组号 **17**。本阶段总结 PPT 见 10-构件设计总结与展示-格物志.pptx，仅作内部展示，不属于课程表 2 的 9 类材料，不放入提交包；本包只放 PDF；Word 版由成员按需从 PDF 转换。

## 1. 提交包结构

压缩包命名：`17-格物志-构件设计成果.zip`

| 序号 | 包内文件名 | 仓库源文件 | 状态 |
| --- | --- | --- | --- |
| 01 | `01-数据库设计说明书-格物志.pdf` | `docs/05-构件设计/database/数据库设计说明书.md`（同目录 tex/pdf/docx） | md/tex/pdf/docx 已就绪；PDF 为提交包正式版 |
| 02 | `02-数据库设计模型文件-格物志/` | `database/schema.dbml`（29 表）、`database/schema.sql`（DDL）、`database/概念ER图.logicflow.json` | 已就绪；目录内只放这三项 |
| 03 | `03-E-R图-格物志.png` | `database/概念ER图.png`（源：`概念ER图.logicflow.json`、`概念ER图.html`） | 已就绪 |
| 04 | `04-UI设计说明书-格物志.pdf` | `docs/05-构件设计/ui/UI设计说明书.md`（同目录 tex/pdf/docx） | md/tex/pdf/docx 已就绪；PDF 为提交包正式版 |
| 05 | `05-UI原型文件-格物志/` | `apps/web`（Vue 原型工程）、`ui/prototype.html`、`ui/UI原型浏览.html`、`ui/figures/prototypes/` | 已就绪 |
| 06 | `06-接口设计说明书-格物志.pdf` | `docs/05-构件设计/api/接口设计说明书.md`（同目录 tex/pdf/docx） | md/tex/pdf/docx 已就绪；PDF 为提交包正式版 |
| 07 | `07-OpenAPI文档-格物志.yaml` | `docs/05-构件设计/提交材料/07-OpenAPI文档-格物志.yaml`（源：`contracts/openapi/scholaris.openapi.yaml`） | 已就绪，导入校验通过 |
| 08 | `08-组内过程记录-格物志.pdf` | `docs/05-构件设计/提交材料/08-组内过程记录-构件设计.md` | md/tex/pdf 已就绪；PDF 为提交包正式版 |
| 09 | `09-AI使用声明-格物志.pdf` | `docs/05-构件设计/提交材料/09-AI使用声明-构件设计.md` | md/tex/pdf 已就绪；PDF 为提交包正式版 |

## 2. 一致性支撑材料

| 材料 | 路径 | 用途 |
| --- | --- | --- |
| 表—接口—页面追溯 | `docs/05-构件设计/一致性追溯-表接口页面对应.md` | 支撑“与需求、架构一致，表—接口—页面一一对应”评分点 |
| 数据库字段字典 | `database/MySQL字段字典.md`、`database/字段字典.md` | 字段、类型、约束与索引核对 |
| ES 索引映射 | `database/es/index-mapping.md`、`database/es/mappings/` | 字段映射、分词、分面聚合 |
| 缓存设计 | `数据库设计说明书.md` §5 | 分类树、排行榜等热点缓存 |
| DDL 验证 | `数据库设计说明书.md` §6、`database/DDL验证记录.md` | 建表与反例结果（A 29 表；B 24 表对照） |
| OpenAPI 校验 | 见 `contracts/openapi/README.md` 的“合并与校验” | 单文件导入校验 |
| 视觉规范 | `ui/视觉规范.md` v2.2 | 配色、字体、组件风格 |
| 页面文档 | `ui/pages/01…10-*.md` | 六类页面布局、导航与交互 |
| 差异对照与合并 | `docs/10-过程记录/差异对照/20261117-构件设计阶段-AB差异对照与合并建议.md`、`docs/10-过程记录/合并记录/构件设计阶段-合并记录.md` | 组内迭代与取舍证据 |
| B 组原稿归档 | `docs/10-过程记录/差异对照/group-b/` | 保留两组独立版本 |

## 3. 打包步骤

1. 按上表建立 `构件设计成果/` 目录与 01–09 子项，本包使用 PDF，不再放 Word。
2. 02 模型文件目录只放 `schema.dbml`、`schema.sql`、`概念ER图.logicflow.json`；`概念ER图.png` 单独作为 03 E-R 图提交，不重复放入 02。
3. 05 原型目录放入 `apps/web` 的可运行版本（剔除 `node_modules`、`dist` 缓存）与 `ui/prototype.html`、`ui/UI原型浏览.html`、原型截图。
4. 07 直接使用本目录 `07-OpenAPI文档-格物志.yaml`；如源文件更新，重新复制并运行校验。
5. 压缩为 `17-格物志-构件设计成果.zip`，在平台确认 PDF 与源文件齐全、文档可打开、模型与说明书一致。

## 4. 本轮范围说明

- 总结 PPT 见 10-构件设计总结与展示-格物志.pptx，不放入提交包。
- Word 版由 `python scripts/build-component-submission-docx.py` 从 Markdown 生成；封面、成员表、版本历史与目录域由脚本统一，首次打开需按 F9 更新目录。
- 未发生的会议、评审与签字不补记；待人工拍板事项见 `08-组内过程记录-构件设计.md` §8。

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-24 | 吴昌骏 | 统一 PDF 提交口径；02 只放建模源与 DDL；明确总结 PPT 不放入提交包 |
