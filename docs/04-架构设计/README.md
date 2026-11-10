# 架构设计阶段入口

本目录承载作业4架构调研与设计材料。当前入口为 A+B 组架构阶段合并建议：按用户授权读取两组阶段提交，核对内容、正式图源、冲突和后续整合顺序。A 组既有调研、说明书、图源与单组建议保留历史，B 组四件原始图源按原字节归档；本轮仅在原 A 组阶段分支发布建议，不执行两组实际合并或课程提交。

| 材料 | 入口与状态 |
| --- | --- |
| A组调研报告 | [Markdown](./架构调研报告.md)、[LaTeX](./架构调研报告.tex)、[PDF](./架构调研报告.pdf)，v1.2；张曹远臻授权编制与发布，非作者技术复核未进行 |
| A组系统架构设计说明书 | [Markdown](./系统架构设计说明书.md)、[LaTeX](./系统架构设计说明书.tex)、[PDF](./系统架构设计说明书.pdf)，v1.2；张曹远臻编制与授权，审核人吴昌骏；含五层、服务、一期部署、四条 ADR 与需求追溯；按阶段输入保留原文及排版历史 |
| A组逻辑架构图详细说明 | [Markdown](./逻辑架构图详细说明.md)、[LaTeX](./逻辑架构图详细说明.tex)、[PDF](./逻辑架构图详细说明.pdf)；结合调研五案例说明五层节点、服务、通信、一致性与需求追溯，保留原记录中的责任人雷俊杰、审核人吴昌骏；最新正式图源见下行 |
| A组正式逻辑图及模型 | [正式逻辑架构图](./model-source/逻辑架构图.png)、[CodeArts 完整模型包](./model-source/第一小组_master_20261109170530.zip)；来自逻辑架构分支 `ac17f0b`，本轮按原字节引入，来源导出时间为 2026-11-09 17:05:30，原先按文件引入；发布前A远端4780c81已合入该逻辑分支后续成果，本轮双组对照另见输入记录 |
| 当前 A+B 组架构阶段合并建议 | [Markdown](./A+B组架构阶段合并建议.md)、[LaTeX](./A+B组架构阶段合并建议.tex)、[PDF](./A+B组架构阶段合并建议.pdf)；锁定 A `28d5fbe`、B `3478e9b`，比较双方阶段新增内容与正式图表；作者、授权人与复核人均为张曹远臻，所有版本已复核 |
| B组架构设计合并建议（更新稿） | [建议稿](../10-过程记录/合并建议/B组-架构设计合并建议.md)、[任务卡](../10-过程记录/任务/TASK-architecture-b-001-B组架构调研与合并建议.md)；已重写 A/B 同类成果对照与取舍建议，未代表双组正式采纳 |
| A组单组来源建议 | [Markdown](./A组逻辑架构分支合并建议.md)、[LaTeX](./A组逻辑架构分支合并建议.tex)、[PDF](./A组逻辑架构分支合并建议.pdf)；按并发A远端4780c81保留同路径逻辑分支建议及PDF；初始28d5fbe阶段版从锁定提交追溯，当前双组入口为上一行 |
| B组图源对照归档 | [来源与清单](./comparison/group-b/README.md)、[逻辑图](./comparison/group-b/逻辑架构图.png)、[部署图](./comparison/group-b/部署架构拓扑图.png)、[逻辑模型包](./comparison/group-b/架构设计二组_master_20261108181227.zip)、[部署模型包](./comparison/group-b/架构设计_master_20261109215116.zip)；来自 B `3478e9b` 的原始文件，只读核查后按原字节保存，不改来源作者或原审核记录 |
| 共同架构基线 | [项目框架与架构设计](../01-项目框架与架构设计.md)，目标设计，不代表已实现 |
| 课程要求 | [架构设计研讨要求](../00-课程要求/03-分组汇报研讨要求/04-架构设计成果分组汇报研讨要求.md)；本报告覆盖调研，不代替整个阶段九项材料 |
| 当前任务 | [TASK-architecture-001](../10-过程记录/任务/TASK-architecture-001-A组架构调研.md)、[交接](../10-过程记录/交接/TASK-architecture-001-20261107-交接.md) |
| 详细说明任务 | [TASK-architecture-002](../10-过程记录/任务/TASK-architecture-002-逻辑架构图详细说明.md)、[交接](../10-过程记录/交接/TASK-architecture-002-20261107-交接.md)；责任人雷俊杰，审核人吴昌骏 |
| ADR | [四条独立记录](./adr/README.md)与[汇总Markdown](./架构决策记录ADR.md)，v1.1；并已整编至系统说明书第10章，审核人吴昌骏，用户已确认文档复核通过 |
| 部署详细说明 | [部署拓扑图详细说明](./部署拓扑图详细说明.md)，v1.3；林绍宁编制，审核人吴昌骏，用户已于2026-11-08审阅通过；节点、连线、网络与CodeArts绘图清单已整理 |
| 部署图及源文件 | [导出图](./figures/部署架构拓扑图.png)、[完整模型包](./sources/第一小组_master_20261109022747.zip)；林绍宁提供，2026-11-09归档，审核人吴昌骏 |
| 当前双组建议任务 | [TASK-architecture-006](../10-过程记录/任务/TASK-architecture-006-双组架构阶段合并建议.md)、[交接](../10-过程记录/交接/TASK-architecture-006-20261110-交接.md)、[真实输入与来源](../10-过程记录/版本对照/架构设计阶段/README.md)；原 A 分支提交推送，B 分支只读，不执行 Git 合并 |
| A组单组建议任务历史 | [TASK-architecture-005](../10-过程记录/任务/TASK-architecture-005-A组架构阶段合并建议.md)、[交接](../10-过程记录/交接/TASK-architecture-005-20261110-交接.md)；保留 `c7785c9` 输入、A 组图源及原次发布证据 |
| 实现与规范 | [现状导航](../项目现状与开发导航.md)、[SPEC索引](../../specs/README.md)、[契约入口](../../contracts/README.md) |

原 A 组报告调研 Semantic Scholar、OpenAlex、arXiv、Crossref 与 Zenodo/InvenioRDM，区分外部事实、项目约束及研究建议。本轮双组读取与比较已有用户明确授权，输入锁定用于本次建议，不登记为双方正式冻结；建议文档复核不代替真实会议、最终综合设计或实际 Git 合并。

在仓库根生成 LaTeX：

```bash
python scripts/build-architecture-research.py
```

在 `docs/04-架构设计` 编译两遍，生成同名 PDF：

```bash
xelatex -interaction=nonstopmode -halt-on-error 架构调研报告.tex
xelatex -interaction=nonstopmode -halt-on-error 架构调研报告.tex
```

运行文档检查并渲染 PDF 逐页检查；中间编译文件不提交。PDF 转 Word 按课程流程由人工完成，未生成 Word 不写课程提交完成。编译脚本复用公共课程模板转换器，仅为本报告调整 A 组成员说明、十一月日期和外部资料链接。

## ADR交付范围

本次提交四份独立ADR及汇总Markdown。LaTeX、PDF与生成脚本保留在编制人的本地工作区。后续修订先更新独立文件，再同步汇总正文。

本轮任务及验证见[ADR任务卡](../10-过程记录/任务/TASK-architecture-002-A组ADR整理.md)。

## 修订记录

| 日期 | 修改人 / 审核人 | 说明 |
| --- | --- | --- |
| 2026-11-07 | 林绍宁 / 吴昌骏 | 增加四条独立ADR、课程汇总及构建入口，修正旧的“独立ADR未编制”状态 |

| 2026-11-07 | 林绍宁 / 吴昌骏 | 根据用户确认登记ADR复核通过，清理复核占位并精简重复限定 |

| 2026-11-07 | 林绍宁 / 吴昌骏 | 按用户要求仅发布Markdown，入口不链接未提交的排版文件及脚本 |

## 系统架构设计说明书构建

在仓库根运行 `python scripts/build-system-architecture.py`（图形需 ReportLab、pdftoppm），或在已归档图存在时使用 `--tex-only`。在本目录执行两遍 `xelatex -interaction=nonstopmode -halt-on-error 系统架构设计说明书.tex`。

`diagrams/system-*.png` 两张配套图保留为系统说明书原有示意，不作为最新正式图。系统说明书初次只读整编的逻辑来源为 `c00334d`，部署来源为 `0aeab95`；历史[任务](../10-过程记录/任务/TASK-architecture-004-系统架构设计说明书.md)、[交接](../10-过程记录/交接/TASK-architecture-004-20261108-交接.md)记录原次检查和分项提交。当前正式图以本页材料表中的逻辑图、部署图及各自 CodeArts 原生包为准，阶段整合建议引用这两套正式材料。

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-08 | 张曹远臻 | 新增系统架构设计说明书、构建与来源入口；本说明书全部版本已复核，保留其他历史成果的原始记录 |

逻辑架构图详细说明使用同一课程模板，在仓库根派生 LaTeX：

```bash
python scripts/build-logical-architecture.py
```

在 `docs/04-架构设计` 执行两遍：

```bash
xelatex -interaction=nonstopmode -halt-on-error 逻辑架构图详细说明.tex
xelatex -interaction=nonstopmode -halt-on-error 逻辑架构图详细说明.tex
```

说明中的审核人已按本次授权补齐为吴昌骏；任务元数据所有权及认领事件名等其他事项仍不通过排版或门禁自动认定通过。
| 2026-11-08 | 林绍宁 / 吴昌骏 | 增加一期ECS部署拓扑详细说明及最新课程PDF要求映射 |

| 2026-11-08 | 林绍宁 / 吴昌骏 | 主图突出采集入库、认领审核和成果检索；辅助职责保留说明，异常合并为一条注释 |

| 2026-11-08 | 林绍宁 / 吴昌骏 | 登记部署说明用户审阅通过及个人分支发布授权 |

| 2026-11-09 | 林绍宁 | 归档用户提供的部署图与CodeArts源工程，登记图名、尺寸及哈希 |

## 历史 A 组单组建议构建

在仓库根执行 `python scripts/build-architecture-merge-advice.py`，再在本目录执行两遍 `xelatex -interaction=nonstopmode -halt-on-error A组逻辑架构分支合并建议.tex`。此命令只再生成历史 A 组单组建议，不作为当前双组稿入口；旧稿实际验证与发布见 TASK-architecture-005 交接。

## 当前 A+B 组建议构建

在仓库根执行 `python scripts/build-ab-architecture-merge-advice.py`，以双组新 Markdown 生成同名 LaTeX；随后在本目录执行两遍 `xelatex -interaction=nonstopmode -halt-on-error A+B组架构阶段合并建议.tex`。旧 A 组单组稿及其 PDF 保留历史；新稿最终编译、渲染、文档门禁和发布结果见 TASK-architecture-006 交接。
