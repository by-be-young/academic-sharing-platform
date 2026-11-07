# 架构设计阶段入口

本目录承载作业4架构调研与设计材料。当前有A组调研报告及四条独立ADR；ADR本次以Markdown交付，系统设计说明书、CodeArts Modeling逻辑/部署图源和阶段综合评审仍为后续交付。

| 材料 | 入口与状态 |
| --- | --- |
| A组调研报告 | [Markdown](./架构调研报告.md)、[LaTeX](./架构调研报告.tex)、[PDF](./架构调研报告.pdf)，v1.2；张曹远臻授权编制与发布，非作者技术复核未进行 |
| 共同架构基线 | [项目框架与架构设计](../01-项目框架与架构设计.md)，目标设计，不代表已实现 |
| 课程要求 | [架构设计研讨要求](../00-课程要求/03-分组汇报研讨要求/04-架构设计成果分组汇报研讨要求.md)；本报告覆盖调研，不代替整个阶段九项材料 |
| 当前任务 | [TASK-architecture-001](../10-过程记录/任务/TASK-architecture-001-A组架构调研.md)、[交接](../10-过程记录/交接/TASK-architecture-001-20261107-交接.md) |
| ADR | [四条独立记录](./adr/README.md)、[汇总Markdown](./架构决策记录ADR.md)，v1.1；林绍宁编制，审核人吴昌骏，用户已确认文档复核通过 |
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
