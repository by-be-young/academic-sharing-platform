---
id: PRM-CODEGEN-069
category: codegen
purpose: 按“统计页我还是不会用，筛选条件不知道怎么输，需要非文字提示和更方便的筛选功能”改造统计域可视化筛选与范围入口，执行 UI-P15
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/layouts/StatsLayout.vue, apps/web/src/composables/useStatsScope.ts, apps/web/src/styles/stats.css, apps/web/src/views/StatsNetworkView.vue, apps/web/src/views/StatsTrendsView.vue, apps/web/src/components/Drawer.vue, apps/web/src/components/Chip.vue, apps/web/src/components/icons.ts, apps/web/src/api/client.ts, apps/web/src/api/statistics.ts, apps/web/src/__tests__/stats-timeline.spec.ts]
outputs: [统计范围条年份可视化入口与筛选按钮, 抽屉内学科图标选项/年份柱状图与预设/机构名称搜索列表/学者姓名搜索与最近作者快捷选择, 手动 ID 折叠兜底, 可移除已应用芯片, 更新单测, 走查截图]
relatedSpec: docs/05-构件设计/ui 视觉规范、UI设计说明书、UI与交互优化计划 §11.15、页面 06-统计分析页
notes: 只改前端统计域组件、样式、测试；不改后端接口与契约、不改首页首屏/全局顶栏/主导航/主路由；不引入依赖
taskId: UI-P15（UI 与交互优化第十六批：统计页筛选易用性）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 76f1e895
---

# UI 优化第十六批：统计页筛选易用性

> **版本** v1.0.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户“统计页我还是不会用，一点也不方便，筛选条件我都不知道怎么输。需要非文字提示以及更方便的筛选功能”；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.15
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`、`docs/10-过程记录/交接/UI-P15-20261227-交接.md`

## 1. 使用场景

统计页范围条此前只有一个学科原生下拉、两个无提示的裸数字年份输入框，以及高级条件抽屉里的“机构 ID”“学者 ID”原始文本框：访客不知道有哪些机构与学者，也不知道 ID 从哪里来，筛选几乎不可自助完成。本批用可点选、可搜索、带图标的控件替代记忆式输入，并保留手动 ID 折叠兜底，不改后端接口与数据口径。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/layouts/StatsLayout.vue`、`apps/web/src/styles/stats.css` | 范围条、抽屉表单、已应用芯片 |
| 2 | `apps/web/src/composables/useStatsScope.ts`、`apps/web/src/api/statistics.ts`、`apps/web/src/api/client.ts` | 范围模型与可用的趋势/机构榜/学者搜索接口 |
| 3 | `apps/web/src/components/Drawer.vue`、`Chip.vue`、`icons.ts` | 抽屉与芯片交互、可用图标 |
| 4 | `apps/web/src/__tests__/stats-timeline.spec.ts` | 既有范围条与统计单测 |

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P15。视觉主题、首页首屏、全局顶栏、主导航、主路由与后端契约保持不变。

【目标】
1. 范围条：年份改为带日历图标与当前范围文案的可点击入口，点击打开筛选抽屉并定位到年份区；筛选按钮带筛选图标与已选条件计数，不再是文字“高级条件”。
2. 筛选抽屉：以图标分区承载可点选控件——学科方向用带计数的图标选项网格（限高滚动）；年份用真实趋势柱状图（点击单年即选）加全部/近3年/近5年预设与起止年份下拉；机构用当前学科机构排名生成名称搜索列表（名称+成果数，不需要输入 ID）；学者用最近成果作者快捷头像与按姓名搜索的公开学者接口结果列表，显示机构名与选中态。
3. 兜底与已应用条件：机构/学者的原始 ID 输入收进“找不到？手动输入 ID”折叠区；已应用条件芯片支持主按钮打开筛选、右侧移除后立即应用；清除附加条件保留。
4. 文案同步：网络空态按钮改“选择学者”，趋势/网络关于“填写学者 ID”的提示改为“选择学者”；抽屉标题“筛选条件”，说明与占位符直接告诉用户可点选或按姓名搜索。
5. 变长防护：选项名称省略、列表区内部滚动、年份柱横向滚动，1366/375 下抽屉与范围条无横向溢出、不撑高页面；选中态同时用图标/底色而非只靠颜色。
6. 更新单测覆盖：范围条年份入口与筛选按钮计数、抽屉学科/年份下拉与预设/机构名称列表/学者搜索与最近作者选择、手动 ID 折叠兜底、已应用芯片移除与“选择学者”文案；验证 typecheck、test、build、check:docs 与 git diff --check。
```

## 4. 输出摘要

用于 P15 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P15 交接单。