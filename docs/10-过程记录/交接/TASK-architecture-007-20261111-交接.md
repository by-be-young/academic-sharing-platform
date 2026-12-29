# TASK-architecture-007 · 2026-11-11交接

> 状态：本轮逐项复核修订已复核；原合并记录中用户补写的吕海齐已评审信息保留，不扩张到本轮新改动。

本次按D01～D08/C01～C08逐项复核，结果与文件必要性见[合并记录](../合并记录/架构设计阶段-合并记录.md)。D01、D02正文及D04～D08文本已回写既有调研/系统/部署说明和统一ADR；D03/D04正式源模型修订、C01～C05相关图标注按计划推进，不报告全项符合。

删除重复B图源四件和副本README、B原PDF副本、部署运维旧入口，撤掉额外第14章。B八份独立正文集中既有comparison/group-b目录作为来源；正式正文只保留一套，统一ADR按原编号吸收增量。未另建核查报告或复核任务。

本轮验证：check:docs 329文本/57提示词/0问题；两份PDF各顺序两遍XeLaTeX成功，系统说明书22页、调研19页，渲染逐页复核未见裁切/重叠；四件B图源与3478e9b相同，内外ZIP CRC通过；A正式源包和图未改。业务、性能、恢复及CodeArts导入验收按后续流程记录。

工作分支integration/architecture-ab-20261111仍在merge --no-commit状态；未提交、推送或进入develop。原B工作区及其不明来源未跟踪目录不改动。

清理预览与编译临时文件后最终门禁：329文本/57提示词/0问题，空白检查通过，40个候选变更文件；未提交、推送或合并。原有不明来源Nodejs目录未纳入候选改动。

团队已在最终核查说明后授权提交/合并，本轮授权范围为当前40文件，正式模型事项仍保留。GitHub插件无仓库访问权限，浏览器服务不可用，本机备用因URL识别安全检查终止；先通过Git CLI提交并推送integration，PR合并按计划推进，不直推develop。

实际发布补记：合并提交`0394265dc6e87d5e7e0bbcdf3368fd76fe01ef4e`已推送`origin/integration/architecture-ab-20261111`，远端核验一致，A/B阶段均为祖先。develop仍为91e066e，PR当前未创建或合并；浏览器/连接器访问阻塞保留。

最新同步：用户另行明确要求“推送到develop”；已普通快进91e066e→b4f712583a0bf16fe432eb8778b8e23da11adfcb，远端核验一致。此次直接推送采用用户本次明确授权，非PR合并，未强推或改变保护设置。文档整合Git同步完成，正式模型事项继续保留。

## 5. 第二轮收敛结果（2026-11-12）

修改人吕海齐，审核人吴昌骏。在当前 `develop` 基线上把剩余问题收口，用户随后授权直接提交并推送 `develop`。

| 项目 | 结果 |
| --- | --- |
| 正式图口径 | 正式图 1、图 2 采用 A 组 CodeArts 模型；B 组图与原生包归档作只读对照，不重绘（用户 2026-11-12 决定） |
| 说明书 | v1.2 → v1.3；删除“图件待修订/后续完善”表述；新增 §13.3 本轮来源与责任；图注与图题去重 |
| 证据链 | 新增 A/B 冻结清单（blob + 字节数 + 复现命令）、19 维差异对照表（含 7 个同路径冲突与编号映射）、合并记录台账 v1.5 与架构阶段合并行 |
| 结构修复 | 重写 `docs/04-架构设计/README.md`；导航版本表去重（原有两个 v1.10）并补 v1.14；过程入口与导航状态同步；`prompts/README.md` 044～048 归位到主表 |
| 提交材料 | [提交材料目录](../../04-架构设计/提交材料/README.md)：01 调研、02 说明书、05 ADR、07 组内过程记录、08 修改说明、09 AI 声明、10 自查清单（均为 docx），附打包与打开步骤 |
| 生成脚本 | `scripts/build-architecture-submission-docx.py`（Markdown → docx，支持 `--only` 与 `--package`） |
| 验证 | `npm run check:docs` 0 问题（339 文件/58 提示词）；`git diff --check` 通过；说明书两遍 XeLaTeX 通过、21 页、无 Overfull/Missing/错误；PDF 逐页渲染检查；Word 稿逐份回读（表格数吻合、02 号 2 张图、无 Markdown 残留） |
| 后续完善 | 汇报 PPT（团队决定不做）；课堂点评与互评（研讨课 2026-11-18 后）；CodeArts 平台重新导入；综合模型重绘；业务/性能/恢复测试；课程平台提交；Word 目录页码需在 Word/WPS 全选后按 F9 更新域 |

复现命令（仓库根）：

```bash
npm run check:docs
git diff --check
python scripts/build-system-architecture.py --tex-only
python scripts/build-architecture-submission-docx.py
python scripts/build-architecture-submission-docx.py --package build/架构设计成果.zip
```
