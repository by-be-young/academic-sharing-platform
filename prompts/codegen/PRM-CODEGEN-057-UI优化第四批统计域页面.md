---
id: PRM-CODEGEN-057
category: codegen
purpose: 按 UI 与交互优化计划执行第四批（P3 统计域），在视觉主题与统计口径不变的前提下拆分统计四个子页，补齐范围条、条形榜、趋势与预测图表、合作网络图形与动效，保留快照固定、独立降级与可访问等价文本
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-25
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/pages/06-统计分析页.md, apps/web/src/views/StatsView.vue, apps/web/src/components/StatsPanel.vue, apps/web/src/components/ScholarNetwork.vue, apps/web/src/components/PlotFrame.vue, apps/web/src/api/statistics.ts, apps/web/src/api/usePanel.ts, apps/web/src/router/index.ts, apps/web/src/__tests__/stats-timeline.spec.ts, tools/ui/check-atlas.cjs]
outputs: [StatsLayout.vue, useStatsScope.ts, StatsOverviewView.vue, StatsInstitutionsView.vue, StatsTrendsView.vue, StatsNetworkView.vue, TrendChart.vue, ForecastChart.vue, ScholarNetwork.vue 升级, StatsPanel.vue 升级, stats.css, router/index.ts 统计子页与重定向, stats-timeline.spec.ts 与 routes.smoke.spec.ts 同步, check-atlas.cjs 统计路径与选择器同步, 视觉规范 v3.5 与页面 06 同步, UI 设计说明书 v1.9, 优化计划 v0.4, AI 使用日志 v1.34, UI-P3 交接单]
relatedSpec: docs/05-构件设计/ui/pages/06-统计分析页.md
notes: 只改前端统计域视图、组件、样式、路由与文档；不改契约字段、接口路径、统计口径、快照固定与降级语义；工作台域与门户维护留待 P4，首页留待 P5
taskId: UI-P3（UI 与交互优化第四批：统计域）
group: 共同维护
stage: 测试与修复第一阶段
baseline: 56274e41
---

# UI 优化第四批：统计域

> **版本** v1.0　|　**日期** 2026-12-25　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：`docs/05-构件设计/ui/UI与交互优化计划.md` §4.1、§5.3 统计分析行、§8 P3、`docs/05-构件设计/ui/视觉规范.md` v3.4
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于 UI 与交互优化计划的第四批（P3）：在不改视觉主题、接口契约与统计口径的前提下，把统计页拆成总览、机构、趋势、网络四个子页，范围条件写入 URL 并跨子页保持，用图形表达指标、构成、排名、趋势、预测与网络，补齐图表动效与零跳变。

不适用于：工作台域与门户维护（P4）、首页与收口（P5）、视觉主题更换、后端与契约改动、统计口径重算。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/05-构件设计/ui/UI与交互优化计划.md` §4.1、§5.3、§8 P3 | 确认统计子页划分、逐页方案与阶段边界 |
| 2 | `docs/05-构件设计/ui/视觉规范.md` §5、§6、§8 | 确认组件形态、页面范式、动效分级与零跳变规则 |
| 3 | `docs/05-构件设计/ui/pages/06-统计分析页.md` | 确认查询参数、快照固定、独立降级与预测门槛 |
| 4 | `apps/web/src/views/StatsView.vue`、`components/{StatsPanel,ScholarNetwork,PlotFrame}.vue` | 现有调用、选择与降级语义 |
| 5 | `apps/web/src/components/{RingGauge,MeterBar,Segmented,Chip,Drawer,SkeletonBlock,EmptyArt,Icon}.vue`、`icons.ts` | 复用组件与图标名 |
| 6 | `apps/web/src/api/{statistics,usePanel,format}.ts`、`router/index.ts` | 契约类型、面板状态与路由结构 |
| 7 | `apps/web/src/__tests__/{stats-timeline,routes.smoke}.spec.ts`、`tools/ui/check-atlas.cjs` | 既有断言与走查选择器 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI 与交互优化计划的第四批（P3）：统计域。

【必读文件】
- docs/05-构件设计/ui/UI与交互优化计划.md
- docs/05-构件设计/ui/视觉规范.md
- docs/05-构件设计/ui/pages/06-统计分析页.md
- apps/web/src/views/StatsView.vue、components/StatsPanel.vue、components/ScholarNetwork.vue

【约束】
1. 视觉主题不变：不改色板、字体栈、圆角与切角语言、纹理与红线；tokens.css 只增不改；不引入新的运行时依赖。
2. 接口调用、契约字段、查询参数、错误码与降级语义保持不变：仍经 @/api/client 调用 statistics 七个操作；ranking、路径、中心度、预测继续固定同一 snapshotId；范围变化丢弃旧快照、页码与路径结果；预测仅在 ready 且快照一致时绘制预测柱。
3. 路由拆分：/stats 为父级，子页 /stats/overview、/stats/institutions、/stats/trends、/stats/network；/stats 与旧 tab 参数保留查询重定向到对应子页。
4. 图形化优先用自绘 SVG、CSS 与既有 Icon、RingGauge、MeterBar、Segmented、Chip、Drawer；每个图形给出等价文本或表格，装饰图形 aria-hidden；键盘可达。
5. 动效分级：L1 微反馈 120—160ms；L2 图表生长 200—320ms，只动 transform、opacity 与 stroke-dash；预测用斜纹柱与实心柱区分并附图例；prefers-reduced-motion 下直接切换。
6. 零跳变：骨架与内容同高；重新查询保留旧快照并标记更新中；图形固定视框；窗口宽度变化不引起横向溢出。
7. 不改 services、contracts、specs、data-plane、其他批次视图；不执行提交、推送与合并。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 未执行项与待人工复核项。

【检查点】
遇到需要改变契约字段、统计口径、snapshotId 继承规则或视觉主题的判断时，先列出选项等待人工复核。
```

## 4. 输出格式要求

产出位于 `apps/web/src/layouts/`、`apps/web/src/composables/`、`apps/web/src/views/`、`apps/web/src/components/`、`apps/web/src/styles/`、`apps/web/src/router/index.ts`、`apps/web/src/api/usePanel.ts`、`apps/web/src/__tests__/`、`tools/ui/check-atlas.cjs`、`docs/05-构件设计/ui/视觉规范.md`、`docs/05-构件设计/ui/pages/06-统计分析页.md`、`docs/05-构件设计/ui/UI设计说明书.md`、`docs/05-构件设计/ui/UI与交互优化计划.md`、`apps/web/README.md`、`apps/web/ASSETS.md`，并同步提示词登记、AI 使用日志与交接单。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 统计域没有领域列表接口，范围条的领域条件如何呈现 | 本批采用必填领域代码输入框，不做领域芯片列表；如需芯片选择另行确认 |
| 机构范围下预测依赖网络快照 | 本批在趋势子页按学者编号读取网络快照后再查预测，无学者或网络不可用时提示不可用原因，不改服务行为 |
| 路径结果是否链接到学者门户 | 本批按页面 06 §4 加门户链接，序列文本保持「起点 → 终点」可读 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 首次评估后填写 | | |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。