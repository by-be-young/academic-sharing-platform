---
id: PRM-CODEGEN-067
category: codegen
purpose: 按用户截图与“卡片高度过矮导致右侧滑出的信息条显示不全、过长变长内容可能撑高容器或溢出”执行 UI-P13
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/components/SummaryList.vue, apps/web/src/styles/archive.css, apps/web/src/views/SearchView.vue, apps/web/src/views/HomeView.vue, apps/web/src/styles/home.css, apps/web/src/views/ScholarView.vue, apps/web/src/views/OutputView.vue, apps/web/src/__tests__/search-view.spec.ts, apps/web/src/__tests__/routes.smoke.spec.ts]
outputs: [档案行悬停速览条完整显示, 学科筛选限高滚动与计数, 首页学科前八收口, 首页/学者/关键词变长约束, 更新单测, 设计文档与交接]
relatedSpec: docs/05-构件设计/ui 视觉规范与页面 00/01 需同步；UI与交互优化计划 §11.13
notes: 只改前端组件、视图、样式、测试与文档；不改数据、接口、路由、首屏与导航；不引入依赖
taskId: UI-P13（UI 与交互优化第十四批：档案页速览条裁切与变长内容约束）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 9e3c9bff
---

# UI 优化第十四批：档案页速览条裁切与变长内容约束

> **版本** v1.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户附图（档案行右侧速览条裁切与学科方向 8 项竖排）及“卡片高度过矮导致右侧滑出的信息条都显示不全，一定要注意变长内容过长会不会导致容器溢出或不协调”；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.12
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

P12 将成果档案行统一为 92px 后，行内右侧速览条仍被限制在 92px 高度：速览标题在 grid 自动行分配中被压成 0 高，头部上移 4.7px、底部“查看详情”超出并裁切。学科方向筛选块未设最大高度，桌面 8 项已占 365px；若分面返回更多学科或研究领域、关键词、首页学科卡继续增加，容器会被无限撑高或长名称溢出。

本批修复：行高统一为 120px，速览条改为“方章 + 编号 + 查看详情提示”首行、两行定高标题、四列定高指标的 120px 内完整布局；学科方向列表限高 152px 内滚动并显示总数与滚动方向提示；首页只展示前 8 个学科并收口长名称；学者门户研究领域与成果详情关键词限高滚动；所有长文本单行省略或两行截断，不撑破容器、不产生横向溢出。

不适用于：后端契约、数据口径、卡片视图 196px 网格、首屏与顶栏导航。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/components/SummaryList.vue` | 行悬停速览条 DOM、行标题与四列指标结构 |
| 2 | `apps/web/src/styles/archive.css` 行与筛选栏段、响应式段 | 行高、速览条网格、学科芯片限高滚动、长文本省略 |
| 3 | `apps/web/src/views/SearchView.vue` | 学科芯片列表、总数徽标与滚动提示状态 |
| 4 | `apps/web/src/views/HomeView.vue`、`apps/web/src/styles/home.css` | 首页学科分面条、学科卡片与长名称 |
| 5 | `apps/web/src/views/ScholarView.vue`、`apps/web/src/views/OutputView.vue` | 研究领域、关键词与缺失字段芯片 |
| 6 | `apps/web/src/__tests__/search-view.spec.ts`、`routes.smoke.spec.ts` | 新增断言与既有基线 |

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P13。视觉主题、首页首屏、全局顶栏、主导航、主路由与后端契约保持不变。

【目标】
1. 悬停速览条完整显示：成果档案行统一最小高度 120px；`.arc-peek` 采用“26px 首行（类型方章 + 编号可省略 + 查看详情）+ 两行定高标题 + 四列指标”的定高网格，所有内容位于 120px 行内，标题不再被压成 0 高，底部不再裁切；行标题加原生 title。
2. 学科方向限高：左侧学科筛选块最大高度 152px（4 行芯片 146px + 余量），超出块内纵向滚动并限制滚动链；标题右侧显示学科总数徽标，确有隐藏内容时徽标附方向箭头、未滚到底时底部渐隐提示可滚动，滚到底箭头翻转；学科再多也不撑高侧栏。
3. 首页学科收口：首页概览字段刻度条与学科卡片只展示前 8 个分面，概览总数仍显示真实学科数；长机构名、长学科名单行省略；修复字段条内部负 margin 导致的 7px 横向溢出。
4. 全站长内容边界：学者门户研究领域芯片、成果详情关键词、缺失字段芯片设最大高度与块内滚动；芯片设 max-width 100%，长文本单行省略且图标不收缩；补充原生 title。
5. 更新 `search-view.spec.ts` 与 `routes.smoke.spec.ts`：覆盖 12 个学科全部渲染在可滚动分组、总数徽标与速览条三段结构；首页 12 个分面只展示前 8 个且概览仍显示 12。
6. 更新视觉规范、UI 设计说明书、优化计划、页面 00/01、AI 使用日志与 UI-P13 交接单；登记本提示词与 README。验证后按协作流程提交 PR、合入 develop、构建并部署 web 单服务、公网核对。

【检查点】
档案行在 1366/375 下高度集合均为唯一值 120px；悬停速览条 scrollHeight 等于 clientHeight、标题高度 40.5px、所有子块位于行内；注入 40 个学科后筛选块仍为 219px 且可滚动、页面无横向溢出；注入超长标题/编号后速览条不裁切、编号省略；首页与移动端无横向溢出。
```

## 4. 输出摘要

用于 P13 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P13 交接单。