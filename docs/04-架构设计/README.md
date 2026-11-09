# 架构设计阶段入口

本目录承载作业4架构调研与设计材料。当前有 A 组调研报告、逻辑架构图详细说明、逻辑架构分支合并建议及同版排版产物；CodeArts Modeling 逻辑架构图 PNG 与原生项目导出包已归档。完整系统设计说明书、部署图源、独立 ADR 和阶段综合评审仍为后续交付。

| 材料 | 入口与状态 |
| --- | --- |
| A组调研报告 | [Markdown](./架构调研报告.md)、[LaTeX](./架构调研报告.tex)、[PDF](./架构调研报告.pdf)，v1.2；张曹远臻授权编制与发布，非作者技术复核未进行 |
| A组逻辑架构图详细说明 | [Markdown](./逻辑架构图详细说明.md)、[LaTeX](./逻辑架构图详细说明.tex)、[PDF](./逻辑架构图详细说明.pdf)；结合调研五案例说明五层节点、服务、通信、一致性与需求追溯；作者、授权人与复核人均为张曹远臻，所有版本已复核，依据为 2026-11-09 用户确认 |
| A组逻辑架构分支合并建议 | [Markdown](./A组逻辑架构分支合并建议.md)、[LaTeX](./A组逻辑架构分支合并建议.tex)、[PDF](./A组逻辑架构分支合并建议.pdf)；审查 `f553ffa..4b85a28` 分支增量，建议通过 PR 合入 `group-a/stage-architecture`；作者、授权人与复核人均为张曹远臻，所有版本已复核；本轮未执行合并 |
| A组 CodeArts 逻辑架构模型 | [逻辑架构图](./model-source/逻辑架构图.png)、[原生导出包](./model-source/第一小组_master_20261109170530.zip)、[解包文件](./model-source/第一小组_master_20261109170530/)；导出时间 2026-11-09 17:05:30，含 22 个图模型 XML；归档时由雷俊杰审核，2026-11-09 按用户确认登记张曹远臻复核通过 |
| 共同架构基线 | [项目框架与架构设计](../01-项目框架与架构设计.md)，目标设计，不代表已实现 |
| 课程要求 | [架构设计研讨要求](../00-课程要求/03-分组汇报研讨要求/04-架构设计成果分组汇报研讨要求.md)；本报告覆盖调研，不代替整个阶段九项材料 |
| 当前任务 | [TASK-architecture-001](../10-过程记录/任务/TASK-architecture-001-A组架构调研.md)、[交接](../10-过程记录/交接/TASK-architecture-001-20261107-交接.md) |
| 详细说明任务 | [TASK-architecture-002](../10-过程记录/任务/TASK-architecture-002-逻辑架构图详细说明.md)、[交接](../10-过程记录/交接/TASK-architecture-002-20261107-交接.md)；本轮署名与复核统一为张曹远臻，原分支尚未合并 |
| 合并建议任务 | [TASK-architecture-003](../10-过程记录/任务/TASK-architecture-003-A组逻辑架构合并建议.md)、[交接](../10-过程记录/交接/TASK-architecture-003-20261109-交接.md)；张曹远臻授权文档同步、逐项提交并推送原分支 |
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

逻辑架构图详细说明使用同一课程模板，在仓库根派生 LaTeX：

```bash
python scripts/build-logical-architecture.py
```

在 `docs/04-架构设计` 执行两遍：

```bash
xelatex -interaction=nonstopmode -halt-on-error 逻辑架构图详细说明.tex
xelatex -interaction=nonstopmode -halt-on-error 逻辑架构图详细说明.tex
```

本轮文档的作者、授权人和复核人均为张曹远臻，所有版本已复核的依据为用户于 2026-11-09 的明确确认。认领事件名、任务元数据所有权及业务契约仍按说明中的实施边界处理；文档复核不代替接口契约裁决、CodeArts 平台导入验证、双组综合或课程提交。
