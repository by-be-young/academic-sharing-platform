# 架构设计阶段入口

本目录承载作业4架构调研与设计材料。当前有 A 组调研报告及同版排版产物；系统设计说明书、CodeArts Modeling 逻辑/部署图源、独立 ADR 和阶段综合评审仍为后续交付。

| 材料 | 入口与状态 |
| --- | --- |
| A组调研报告 | [Markdown](./架构调研报告.md)、[LaTeX](./架构调研报告.tex)、[PDF](./架构调研报告.pdf)，v1.2；张曹远臻授权编制与发布，非作者技术复核未进行 |
| 共同架构基线 | [项目框架与架构设计](../01-项目框架与架构设计.md)，目标设计，不代表已实现 |
| 课程要求 | [架构设计研讨要求](../00-课程要求/03-分组汇报研讨要求/04-架构设计成果分组汇报研讨要求.md)；本报告覆盖调研，不代替整个阶段九项材料 |
| 当前任务 | [TASK-architecture-001](../10-过程记录/任务/TASK-architecture-001-A组架构调研.md)、[交接](../10-过程记录/交接/TASK-architecture-001-20261107-交接.md) |
| ADR | 现有七条正文在共同架构基线 §11；`adr/` 尚未拆分成独立交付文件 |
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
