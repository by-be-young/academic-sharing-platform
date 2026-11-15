# 架构设计阶段入口

本目录承载作业 4 架构调研与设计材料。当前状态：A/B 两组架构成果已按[差异对照表](../10-过程记录/差异对照/20261112-架构设计-差异对照表.md)完成综合，正文为[系统架构设计说明书](./系统架构设计说明书.md)、[架构调研报告](./架构调研报告.md)、[统一 ADR](./adr/README.md) 与既有逻辑/部署说明；正式图采用 A 组 CodeArts 模型，B 组原件按来源归档对照。课程提交稿见[提交材料](./提交材料/README.md)。

## 当前综合材料

| 材料 | 入口与状态 |
| --- | --- |
| 系统架构设计说明书 | [Markdown](./系统架构设计说明书.md)、[LaTeX](./系统架构设计说明书.tex)、[PDF](./系统架构设计说明书.pdf)，v1.3；含五层职责、§3.4 逻辑职责到部署单元映射、服务划分、三条运行链路、一致性、一期部署、四条 ADR 摘要与需求追溯；编制人吕海齐，审核人吴昌骏 |
| 软件架构调研分析报告 | [Markdown](./架构调研报告.md)、[LaTeX](./架构调研报告.tex)、[PDF](./架构调研报告.pdf)，v1.2 + 本轮补充；五平台案例与 Netflix/Brooklin 启示，19 维对照；原 A 组署名与授权记录保留 |
| 逻辑架构图详细说明 | [Markdown](./逻辑架构图详细说明.md)、[LaTeX](./逻辑架构图详细说明.tex)、[PDF](./逻辑架构图详细说明.pdf)；A 组正文，责任人雷俊杰、审核人吴昌骏 |
| 部署拓扑图详细说明 | [部署拓扑图详细说明](./部署拓扑图详细说明.md)，v1.3 + 本轮 §8.2；含节点、连线、三条主流程、网络边界、发布观测与容量边界 |
| 架构决策记录 ADR | [四条独立记录](./adr/README.md)与[汇总 Markdown](./架构决策记录ADR.md)；已整编入说明书第 10 章 |
| 正式逻辑图及模型 | [逻辑架构图](./model-source/逻辑架构图.png)、[CodeArts 原生包](./model-source/第一小组_master_20261109170530.zip)；导出时间 2026-11-09 17:05:30 |
| 正式部署图及模型 | [部署架构拓扑图](./figures/部署架构拓扑图.png)、[CodeArts 原生包](./sources/第一小组_master_20261109022747.zip)；导出时间 2026-11-09 02:27:47 |
| 课程提交稿 | [提交材料目录](./提交材料/README.md)：调研报告、系统说明书、ADR、组内过程记录、修改说明、AI 使用声明的 Word 稿与自查清单 |
| 来源与对照 | [A 冻结清单](../10-过程记录/版本对照/架构设计阶段/A/README.md)、[B 冻结清单](../10-过程记录/版本对照/架构设计阶段/B/README.md)、[双组真实输入与来源](../10-过程记录/版本对照/架构设计阶段/README.md) |
| 阶段过程记录 | [A/B 合并记录](../10-过程记录/合并记录/架构设计阶段-合并记录.md)、[差异对照表](../10-过程记录/差异对照/20261112-架构设计-差异对照表.md)、[合并记录台账](../10-过程记录/合并记录.md) |
| 阶段任务与交接 | [TASK-architecture-007](../10-过程记录/任务/TASK-architecture-007-双组架构阶段整合.md)、[交接](../10-过程记录/交接/TASK-architecture-007-20261111-交接.md) |
| 课程要求 | [架构设计成果分组汇报研讨要求](../00-课程要求/03-分组汇报研讨要求/04-架构设计成果分组汇报研讨要求.md) |
| 共同架构基线 | [项目框架与架构设计](../01-项目框架与架构设计.md)，目标设计，不代表已实现 |
| 实现与规范 | [现状导航](../项目现状与开发导航.md)、[SPEC 索引](../../specs/README.md)、[契约入口](../../contracts/README.md) |

## B 组来源归档（只读对照）

B 组架构正文、四条 ADR 与图源按原字节保留，链接已固定到锁定提交，正文未改写。

| 材料 | 入口 |
| --- | --- |
| 归档说明与差异清单 | [comparison/group-b/README.md](./comparison/group-b/README.md) |
| B 系统说明书与 AI 使用记录 | [说明书](./comparison/group-b/B组-系统架构设计说明书.md)、[AI 使用记录](./comparison/group-b/B组-系统架构设计说明书-AI使用记录.md) |
| B 逻辑与部署说明 | [逻辑说明](./comparison/group-b/B组-逻辑架构图详细说明.md)、[部署说明](./comparison/group-b/B组-部署架构拓扑图说明.md) |
| B 四条 ADR | [ADR-001 入口](./comparison/group-b/adr/B组-ADR-001-主存储与检索存储分离.md)、[ADR-002](./comparison/group-b/adr/B组-ADR-002-采集与处理异步化.md)、[ADR-003](./comparison/group-b/adr/B组-ADR-003-服务边界先行与部署渐进.md)、[ADR-004](./comparison/group-b/adr/B组-ADR-004-数据双写一致性.md) |
| B 图源 | [逻辑图](./comparison/group-b/逻辑架构图.png)、[部署图](./comparison/group-b/部署架构拓扑图.png)、[逻辑模型包](./comparison/group-b/架构设计二组_master_20261108181227.zip)、[部署模型包](./comparison/group-b/架构设计_master_20261109215116.zip) |
| B 调研与合并建议 | [调研](./B组-软件架构调研分析报告.md)、[合并建议](../10-过程记录/合并建议/B组-架构设计合并建议.md) |

B 组图不进入正式正文，原因是其图面标签存在“别名读写”“只读统计源”“1 req/s”等与正文和现行 SPEC 不一致的表述，且本阶段未重绘重导出；相关差异与取舍见[差异对照表](../10-过程记录/差异对照/20261112-架构设计-差异对照表.md) §5 与[合并记录](../10-过程记录/合并记录/架构设计阶段-合并记录.md)。

## 历史材料

| 材料 | 说明 |
| --- | --- |
| [A+B 组架构阶段合并建议](./A+B组架构阶段合并建议.md)、[LaTeX](./A+B组架构阶段合并建议.tex)、[PDF](./A+B组架构阶段合并建议.pdf) | 2026-11-10 双组对照建议，锁定 A `28d5fbe`、B `3478e9b`；本轮综合的依据，保留原稿 |
| [A 组逻辑架构分支合并建议](./A组逻辑架构分支合并建议.md)、[LaTeX](./A组逻辑架构分支合并建议.tex)、[PDF](./A组逻辑架构分支合并建议.pdf) | A 组单组阶段建议，历史材料 |
| [diagrams/system-logical.png](./diagrams/system-logical.png)、[system-deployment.png](./diagrams/system-deployment.png) | 系统说明书旧版说明示意，仅排版历史，不作为正式图 |
| [TASK-architecture-001～006](../10-过程记录/任务/README.md) | 阶段内各任务卡与交接，见[任务索引](../10-过程记录/任务/README.md) |

## 构建命令

正文以 Markdown 为事实源；LaTeX 与 PDF 为同版派生物，Word 稿由脚本生成。中间编译文件不提交。

```bash
python scripts/build-architecture-research.py
python scripts/build-system-architecture.py --tex-only
python scripts/build-logical-architecture.py
python scripts/build-ab-architecture-merge-advice.py
python scripts/build-architecture-submission-docx.py
```

在 `docs/04-架构设计` 执行两遍编译（以系统说明书为例，其余同理）：

```bash
xelatex -interaction=nonstopmode -halt-on-error 系统架构设计说明书.tex
xelatex -interaction=nonstopmode -halt-on-error 系统架构设计说明书.tex
```

运行 `npm run check:docs` 与 `git diff --check`，并渲染 PDF 逐页检查。

## 修订记录

| 日期 | 修改人 / 审核人 | 说明 |
| --- | --- | --- |
| 2026-11-07 | 林绍宁 / 吴昌骏 | 增加四条独立 ADR、课程汇总及构建入口，修正“独立 ADR 未编制”状态 |
| 2026-11-07 | 林绍宁 / 吴昌骏 | 登记 ADR 复核通过，清理复核占位并精简重复限定 |
| 2026-11-08 | 张曹远臻 | 新增系统架构设计说明书、构建与来源入口 |
| 2026-11-08 | 林绍宁 / 吴昌骏 | 增加一期 ECS 部署拓扑详细说明及课程要求映射，主图突出三条业务主线 |
| 2026-11-08 | 林绍宁 / 吴昌骏 | 登记部署说明用户审阅通过与分支发布授权 |
| 2026-11-09 | 林绍宁 | 归档部署图与 CodeArts 源工程，登记图名、尺寸及哈希 |
| 2026-11-10 | 张曹远臻 | 登记 A 组单组建议与双组阶段建议，锁定双组输入 |
| 2026-11-11 | 吕海齐 / 吴昌骏 | 按 D01～D08、C01～C08 回写综合正文，归档 B 组正文与 ADR，建立阶段合并记录 |
| 2026-11-12 | 吕海齐 / 吴昌骏 | 重整本入口：清除重复修订记录与滞后表述；正式图定为 A 组 CodeArts 模型；新增冻结清单、差异对照表与课程提交材料入口 |
