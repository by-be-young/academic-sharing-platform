---
id: PRM-CODEGEN-065
category: codegen
purpose: 按用户“像这种进度条也要黄色。另外其他的继续优化”执行 UI-P11：所有单值轨道刻度条统一信号黄，保留多层构成与机构排名分段语义
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/components/MeterBar.vue, apps/web/src/styles/home.css, apps/web/src/styles/app.css, apps/web/src/views/HomeView.vue, apps/web/src/views/StatsOverviewView.vue, apps/web/src/components/TrendChart.vue, apps/web/src/components/ForecastChart.vue, apps/web/src/components/SummaryList.vue, apps/web/src/__tests__/ui-kit.spec.ts]
outputs: [MeterBar 单值默认信号黄, 首页学科分布条与被引条信号黄, data-bar 信号黄, 单测更新, 视觉规范与页面文档更新, AI 使用日志, UI-P11 交接单]
relatedSpec: docs/05-构件设计/ui/视觉规范.md 需同步；页面 00、01、04、06；UI与交互优化计划 §11.11
notes: 只改前端刻度填充、样式、测试与文档；不改数据、接口、布局尺寸、首屏与导航；不引入依赖
taskId: UI-P11（UI 与交互优化第十二批：单值轨道刻度条统一信号黄）
group: 共同维护
stage: 测试与修复第二阶段
baseline: c3eb1062
---

# UI 优化第十二批：单值轨道刻度条统一信号黄

> **版本** v1.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户附图（首页“学科分布”八条学科方向轨道条当前为墨色）与指令“像这种进度条也要黄色。另外其他的继续优化”；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.10
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

UI-P10 只把滚动、加载、步骤、容量、准入与采集任务标为信号黄；用户随后指出首页“学科分布”等单值轨道条仍为墨色，期望这类像进度条的刻度统一使用信号黄。本批把所有“单值填充 + 底轨”的刻度条统一为信号黄，包括首页学科分布条、首页被引条、`MeterBar` 单值刻度（统计类型占比、趋势行、预测误差、列表引用、组件样张）与 `.data-bar`。

不适用于：多层构成条（灰阶分段）、占比环、机构排名的“总量 + 已认领”双段语义；这些继续用既有墨色阶与信号黄标已认领段。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/components/MeterBar.vue` | 单值默认色调、内描边与减少动效 |
| 2 | `apps/web/src/styles/home.css`、`views/HomeView.vue` | 首页学科分布 `.hm-bar` 与被引 `.hm-cite-track` |
| 3 | `apps/web/src/styles/app.css`、`stats.css`、`archive.css` | `.data-bar` 与 `MeterBar` 容器样式、排名分段规则 |
| 4 | `apps/web/src/views/StatsOverviewView.vue`、`components/{TrendChart,ForecastChart,SummaryList}.vue` | 所有单值 `MeterBar` 使用点 |
| 5 | `apps/web/src/__tests__/ui-kit.spec.ts` | 默认 tone 断言 |

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P11。视觉主题、首页首屏、全局顶栏、主导航与主路由保持不变。

【目标】
1. 用户截图中的首页“学科分布”轨道条改为信号黄：.hm-bar i 使用 var(--asp-signal) 并加 1px 墨色内描边，保留原高度、现有 hm-bar-grow 错峰生长与减少动效降级。
2. 首页最近归档的被引条 .hm-cite-track i 与通用 .data-bar > span（含深色面板）改为信号黄并加内描边，保持原有尺寸与动画。
3. MeterBar 单值模式默认 tone 改为 signal：统计总览类型占比、趋势行、预测误差对比、检索/列表引用条、组件样张与任何其他单值 MeterBar 自动变信号黄；保留 tone='ink' 显式选项与多段构成原语义；更新 ui-kit 单测，默认断言 is-signal，显式 ink 断言 is-ink。
4. 多层构成条 .hm-type-bar、RingGauge、机构排名 .st-bar-fill（总量墨色 + 已认领信号黄）不改；机构排名已认领段的图例与语义保持不变。
5. 概览排版收口：首页“成果类型占比”图例改为 2×2 描边瓦片，“学科分布”宽屏改为两列四行，与左侧瓦片大致等高，消除概览左栏大面积留白；宽度 ≤640px 时学科分布回落单列，不产生横向溢出或标签遮挡。
6. 不改变任何数据口径、接口与无障碍文本；信号黄填充统一带 1px 墨色内描边；prefers-reduced-motion 下不新增动画。
7. 更新视觉规范、UI 设计说明书、优化计划、页面 00/01/04/06、AI 使用日志与 UI-P11 交接单；登记本提示词与 README。验证后按协作流程提交 PR、合入 develop、构建并部署 web 单服务、公网核对。

【检查点】
首页 8 条学科分布条、最近归档被引条、统计总览类型条、趋势行、预测误差条、列表引用条在真实浏览器计算背景均为 rgb(255, 214, 0)；多层构成条与机构排名双段未被改成全黄；1366 与 375 宽无布局位移与横向溢出。
```

## 4. 输出摘要

用于 P11 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P11 交接单。