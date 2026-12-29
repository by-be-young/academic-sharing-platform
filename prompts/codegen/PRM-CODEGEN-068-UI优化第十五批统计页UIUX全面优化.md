---
id: PRM-CODEGEN-068
category: codegen
purpose: 按“现在特别优化统计页的UIUX”对统计四子页及共用外壳做真实走查后的系统优化，执行 UI-P14
version: 1.0.2
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/layouts/StatsLayout.vue, apps/web/src/views/StatsOverviewView.vue, apps/web/src/views/StatsInstitutionsView.vue, apps/web/src/views/StatsTrendsView.vue, apps/web/src/views/StatsNetworkView.vue, apps/web/src/components/StatsPanel.vue, apps/web/src/components/TrendChart.vue, apps/web/src/components/ForecastChart.vue, apps/web/src/components/ScholarNetwork.vue, apps/web/src/styles/stats.css, apps/web/src/api/format.ts, apps/web/src/__tests__/stats-timeline.spec.ts]
outputs: [统计范围条与子页头部压缩, 刷新状态弱化与快照编号缩写, 机构空态图形化与排名数据态千分位/表格对齐/移动端行卡片化, 趋势摘要与响应式年份图, 预测数值格式治理与误差卡/折叠数据表, 网络中心度格式与比例尺及双卡等高, 移动端导航单行与摘要单位徽标收口, 更新单测, 设计文档与交接]
relatedSpec: docs/05-构件设计/ui 视觉规范、UI设计说明书、UI与交互优化计划 §11.14、页面 06-统计分析页
notes: 只改前端统计域组件、样式、格式化工具、测试与文档；不改接口与数据口径、不改首页首屏/全局顶栏/主导航/主路由；不引入依赖
taskId: UI-P14（UI 与交互优化第十五批：统计页 UI/UX 全面优化）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 71f0fbdc
---

# UI 优化第十五批：统计页 UI/UX 全面优化

> **版本** v1.0.2　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户“现在特别优化统计页的UIUX”；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.14
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`、`docs/10-过程记录/交接/UI-P14-20261227-交接.md`

> 1.0.2 公网走查修订：补充四位数千分位 Y 轴刻度按格式化字符数动态留白、学科下拉展示名与编码相同时去重、合作网络规模超限且无快照时在告警下提供缩小年份范围/更换学者指引与 `error-help` 插槽。

## 1. 使用场景

统计域四个子页（总览 / 机构 / 趋势 / 网络）沿用了 P3 的工程化排版，真实走查发现一批明显体验问题：① 每次进入先出现整条红色“快照刷新失败”，而旧快照数据实际可用，视觉上像页面故障；② 快照编号长达 60+ 字符，占满元信息行并在 375 宽折成两三行；③ 趋势页预测图与误差行直接输出 `170.3333333333334`、`13.333333333333334` 等浮点长尾，撑破图表右缘和误差卡；④ 预测数据表 10 行全部展开，趋势页桌面高 2842px、移动端 2931px；⑤ 375 宽图表用固定 594px 宽 SVG 横向裁切，首屏只看到前 4 年；⑥ 网络页度中心度输出 `0.02510460251046025` 两行折行；⑦ 范围条下方重复展示“学科方向 + 不限–不限”默认芯片，四子页顶部在 1366 宽占 219px 才进入正文；⑧ 机构排名空态是长段解释文字，图形与入口偏弱；⑨ 子页导航在 375 宽换成两行大胶囊；⑩ 机构排名有数据时条形与表格直接显示 `1200` 未分组，表格机构列被通用 `.data-table` 右边距右对齐，375 宽长机构名被挤成逐字竖排导致单行 438px；⑪ 窄屏趋势摘要的“8 年 / 181 项”徽标挤压主值，子页导航因 SubNav 作用域选择器优先级未真正四等分一行。

本批在不改视觉主题、数据口径与接口契约的前提下逐项修复，让统计页信息主次清楚、图表可读、数字干净、移动端完整展示。

不适用于：后端统计口径、快照生成任务、全局页头与主导航、首页首屏。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/layouts/StatsLayout.vue`、`apps/web/src/styles/stats.css` | 头部、子页导航、范围条、默认与已选芯片 |
| 2 | `apps/web/src/components/StatsPanel.vue` | 快照状态、元信息、刷新失败/更新中 |
| 3 | `apps/web/src/components/TrendChart.vue`、`ForecastChart.vue`、`apps/web/src/views/StatsTrendsView.vue` | 趋势摘要、响应式图表、预测数值与表格 |
| 4 | `apps/web/src/views/StatsNetworkView.vue`、`apps/web/src/components/ScholarNetwork.vue` | 度中心度格式、路径表单、网络概览 |
| 5 | `apps/web/src/views/StatsInstitutionsView.vue`、`StatsOverviewView.vue` | 机构空态、总览层级 |
| 6 | `apps/web/src/api/format.ts`、`apps/web/src/__tests__/stats-timeline.spec.ts` | 数值格式化与既有断言 |

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P14。视觉主题、首页首屏、全局顶栏、主导航、主路由与后端契约保持不变。

【目标】
1. 统计头部与范围条压缩：桌面把面包屑与四子页导航并为一行；375 宽子页导航均匀四等分一行显示；默认范围不再渲染“学科方向 + 不限–不限”重复芯片，仅在有年份/机构/学者/类型条件时展示已应用芯片与清除入口。
2. 快照状态弱化：有可用快照时不再出现整条红色“快照刷新失败”告警，改为元信息行内中性胶囊“沿用上次快照”；刷新中与重新查询统一在面板页头显示“更新中”；快照编号超过 12 字符时显示首尾缩写并用 title 保留完整值。
3. 数值格式治理：新增 formatMetric（最多 1 位小数、千分位）与 formatDegree（4 位有效精度）；预测柱标签、误差、数据表、无障碍文本与网络度中心度全部走格式化，禁止浮点长尾撑破容器。
4. 趋势页：新增 4 项摘要块（年份跨度/区间累计/峰值年份/最新同比）；TrendChart 与 ForecastChart 按容器真实宽高绘制 viewBox，文本保持真实像素字号，375 宽完整显示全部年份不横向裁切；趋势明细行在移动端保持单行；预测区展示预测重点值，误差改为双卡对比，完整数据表折叠为 details。
5. 网络页：度中心度 4 位精度并配 0–1 比例刻度条；概览条去掉与卡片重复的计算范围项；路径结果与节点列保持等高与可读。
6. 机构排名空态：用图形化空态（空柱阵 + 建筑符号）替换纯图标与长段文字，文案收为一句核心原因并保留总览/趋势入口。
7. 更新前后端无关单测（stats-timeline.spec.ts 等）：覆盖默认不渲染重复芯片、刷新失败沿用旧快照提示、长快照编号缩写、预测数值格式化、度中心度 4 位、移动端/空态文案、机构排名数值千分位与移动端行标签；验证 typecheck、test、build、check:docs 与 git diff --check。
8. 走查补强：移动端子页导航压过 SubNav 作用域样式四等分一行；375 两列摘要块隐藏单位徽标避免主值截断；机构工具栏五个类型芯片紧凑单行、切换与表格行卡片化；机构排名数值统一千分位，表格机构列左对齐，窄屏表格改为行卡片并对长机构名换行；网络中心度与路径双卡等高。
9. 同步视觉规范、UI 设计说明书、优化计划 §11.14、页面 06、AI 使用日志与 UI-P14 交接单；登记本提示词与 README；提交 PR 合入 develop 后构建部署 web 单服务并做公网 1366/375 走查。

【检查点】
1366/375 下统计四子页无横向溢出；趋势页 375 宽可看到完整 2018–2026 柱与标签；预测标签/误差不出现超过 1 位小数；机构排名空态简洁有图形；有数据机构榜（mock）与暗色主题无溢出；页面高度趋势桌面由 2842px 明显下降；快照刷新状态不再以整条红色告警出现。
```

## 4. 输出摘要

用于 P14 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P14 交接单。