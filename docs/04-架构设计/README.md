# 架构设计阶段入口

本目录承载作业4架构调研与设计材料。当前有 A 组调研报告、逻辑架构图详细说明、系统架构设计说明书及同版排版产物；正式 CodeArts 模型与双组阶段综合仍由后续课程流程承接。

| 材料 | 入口与状态 |
| --- | --- |
| A组调研报告 | [Markdown](./架构调研报告.md)、[LaTeX](./架构调研报告.tex)、[PDF](./架构调研报告.pdf)，v1.2；张曹远臻授权编制与发布，非作者技术复核未进行 |
| A组系统架构设计说明书 | [Markdown](./系统架构设计说明书.md)、[LaTeX](./系统架构设计说明书.tex)、[PDF](./系统架构设计说明书.pdf)，v1.2；作者、授权人、复核人均为张曹远臻，各版本已复核；含五层、服务、一期部署、四条 ADR 与需求追溯 |
| A组逻辑架构图详细说明 | [Markdown](./逻辑架构图详细说明.md)、[LaTeX](./逻辑架构图详细说明.tex)、[PDF](./逻辑架构图详细说明.pdf)；结合调研五案例说明五层节点、服务、通信、一致性与需求追溯，用户已审批，责任人雷俊杰，审核人吴昌骏；不代替正式 CodeArts 图源 |
| 共同架构基线 | [项目框架与架构设计](../01-项目框架与架构设计.md)，目标设计，不代表已实现 |
| 课程要求 | [架构设计研讨要求](../00-课程要求/03-分组汇报研讨要求/04-架构设计成果分组汇报研讨要求.md)；本报告覆盖调研，不代替整个阶段九项材料 |
| 当前任务 | [TASK-architecture-001](../10-过程记录/任务/TASK-architecture-001-A组架构调研.md)、[交接](../10-过程记录/交接/TASK-architecture-001-20261107-交接.md) |
| 详细说明任务 | [TASK-architecture-002](../10-过程记录/任务/TASK-architecture-002-逻辑架构图详细说明.md)、[交接](../10-过程记录/交接/TASK-architecture-002-20261107-交接.md)；责任人雷俊杰，审核人吴昌骏 |
| ADR | [四条独立记录](./adr/README.md)与[汇总Markdown](./架构决策记录ADR.md)，v1.1；并已整编至系统说明书第10章，审核人吴昌骏，用户已确认文档复核通过 |
| 实现与规范 | [现状导航](../项目现状与开发导航.md)、[SPEC索引](../../specs/README.md)、[契约入口](../../contracts/README.md) |

报告调研 Semantic Scholar、OpenAlex、arXiv、Crossref 与 Zenodo/InvenioRDM，区分外部事实、项目约束及研究建议。A/B 冻结、对比与真实讨论尚未完成，不登记为综合稿。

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

两张配套图是说明示意，不登记为正式 CodeArts 模型。来源分支只读整编，未合并整个分支；逻辑来源为 `c00334d`，部署来源为 `0aeab95`。本次[任务](../10-过程记录/任务/TASK-architecture-004-系统架构设计说明书.md)、[交接](../10-过程记录/交接/TASK-architecture-004-20261108-交接.md)记录实际检查和分项提交。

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
