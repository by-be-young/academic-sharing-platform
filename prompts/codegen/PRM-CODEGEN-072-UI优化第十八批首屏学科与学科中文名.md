---
id: PRM-CODEGEN-072
category: codegen
purpose: 按“首屏学科不要写死、学科代码要有中文名”修复首页学科地形数据源并补全线上学科中文名映射，执行 UI-P17
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/components/TerrainMap.vue, apps/web/src/views/HomeView.vue, apps/web/src/api/format.ts, apps/web/src/views/SearchView.vue, apps/web/src/views/OutputView.vue, apps/web/src/views/ScholarView.vue, apps/web/src/layouts/StatsLayout.vue, apps/web/src/styles/atlas.css, apps/web/src/__tests__/routes.smoke.spec.ts, apps/web/src/__tests__/stats-timeline.spec.ts]
outputs: [首屏学科地形接入线上学科分面并展示中文名, 学科中文名映射覆盖 OpenAlex 26 个学科与 4 个大类, 检索/统计/详情/学者门户统一学科展示, 固定高度加载与失败占位, 更新单测与走查截图]
relatedSpec: docs/05-构件设计/ui 视觉规范、UI设计说明书 §3.19、UI与交互优化计划 §11.17、页面 00/01/02/04/06
notes: 只改前端展示层与映射、样式、测试；不改后端接口与契约，不改首页首屏布局骨架、全局顶栏、主导航、主路由；保持纸墨中性 + 信号黄主题；不引入依赖；不伪造 SYN 合成学科中文名
taskId: UI-P17（UI 与交互优化第十八批：首页首屏学科与学科中文名）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 93dd1b1b
---

# UI 优化第十八批：首页首屏学科与学科中文名

> **版本** v1.0.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户对首页提出的两点质疑“首屏的计算机科学与技术等三个学科是怎么被选上去的？难道是写死的？？”“学科代码没有对应的中文吗？”以及“那你就改啊”；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.17
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`、`docs/10-过程记录/交接/UI-P17-20261227-交接.md`

## 1. 使用场景

首页首屏右侧“学科地形”组件仍从 `apps/web/src/data/demo.ts` 读取静态 `fields`，始终显示“0812 计算机科学与技术 / 0701 数学 / 0805 材料科学与工程”三个演示学科，与线上数据无关；线上 `OA-*` 学科码在 `fieldLabel` 中没有中文映射，首页、检索、统计、详情与学者门户会直接暴露原始代码。当前公网学科分面已包含 `OA-F11` 至 `OA-F36`（OpenAlex 26 个学科字段）、`OA-LIFE/PHYS/HEALTH/SOC`（4 个大类）、`SYN-F01` 至 `SYN-F08` 与 `UNCLASSIFIED`。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/components/TerrainMap.vue`、`PlotFrame.vue`、`TerrainScene.vue` | 首屏学科地形结构、交互与高度约束 |
| 2 | `apps/web/src/views/HomeView.vue`、`styles/home.css`、`styles/atlas.css` | 首页分面消费、排序、学科卡与首屏样式 |
| 3 | `apps/web/src/api/format.ts` | 学科代码展示名映射 |
| 4 | `apps/web/src/views/SearchView.vue`、`OutputView.vue`、`ScholarView.vue`、`layouts/StatsLayout.vue` | 其他露出学科代码的位置 |
| 5 | `data-plane/config/c2-03-openalex.json`、`apps/web/src/__tests__/routes.smoke.spec.ts`、`stats-timeline.spec.ts` | 现有分类口径与回归断言 |

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P17。保持视觉主题（纸墨中性 + 信号黄）、首页首屏版式骨架、全局顶栏、主导航、主路由与后端契约不变。

【目标】
1. 首屏学科地形接入线上学科分面：HomeView 读取 `/api/v1/search/outputs` 的 `field` 分面后，按成果数降序取前 3 个非未分类学科传给 TerrainMap；TerrainMap 不再导入 `@/data/demo` 的静态 fields，显示线上学科中文名与编码；加载中与失败态使用与地形等高的占位（含状态说明与“检索全部成果”入口），不闪现演示学科名、不造成首屏跳动；三套地形模型仍按索引循环使用，模型高度不承载业务指标。
2. 首屏与首页学科选择规则透明：首页学科分布与按学科浏览统一按成果数降序展示前 8 个；概览的“学科方向”总数仍为线上分面全部非未分类学科数；首屏前 3 与学科卡前 8 来自同一排序结果。
3. 学科中文名映射：在 `api/format.ts` 的 `fieldLabel` 中补全 OpenAlex 11–36 共 26 个学科字段的中文名（OA-F11 农业与生物科学、OA-F12 艺术与人文、OA-F13 生物化学、遗传学与分子生物学、OA-F14 商业、管理与会计、OA-F15 化学工程、OA-F16 化学、OA-F17 计算机科学、OA-F18 决策科学、OA-F19 地球与行星科学、OA-F20 经济学、计量经济学与金融、OA-F21 能源、OA-F22 工程、OA-F23 环境科学、OA-F24 免疫学与微生物学、OA-F25 材料科学、OA-F26 数学、OA-F27 医学、OA-F28 神经科学、OA-F29 护理学、OA-F30 药理学、毒理学与药剂学、OA-F31 物理学与天文学、OA-F32 心理学、OA-F33 社会科学、OA-F34 兽医学、OA-F35 口腔医学、OA-F36 健康职业），以及 4 个大类 OA-LIFE 生命科学（大类）、OA-PHYS 物理科学（大类）、OA-HEALTH 健康科学（大类）、OA-SOC / OA-SOCIAL 社会科学（大类）；保留 0812/0701/0805 旧演示兼容映射、SYN-Fxx → 学科方向 NN、UNCLASSIFIED → 未分类；未知编码仍回退原编码，不凭空编造中文名。
4. 统一展示：检索页学科芯片、统计页学科下拉与已应用条件、成果详情“领域”字段、学者门户研究领域芯片都展示 fieldLabel 中文名；学者门户链接与筛选项仍传原始编码；作品详情多个领域用顿号并列中文名。
5. 首屏地形标尺：三个标尺按钮同时显示学科中文名（主文字）与编码（次行小号等宽），长名称在按钮内单行省略并保留 title 全称；figcaption 显示当前学科完整中文名，左右箭头与键盘切换保持可用；≤640px 不横向溢出。
6. 测试与验证：更新 Home 测试断言真实首屏传给 TerrainMap 的字段与排序、TerrainMap 自身无演示学科以及加载/失败/切换；更新统计页 OA-HEALTH 中文断言；新增 fieldLabel 全量映射与未知编码回退测试；依次执行 typecheck、test、build、check:docs、git diff --check；真实浏览器 1366/375 核对首页首屏与下半区、检索、统计、成果详情、学者门户，确认无 `OA-Fxx`/`OA-*` 裸编码和无横向溢出。
7. 范围：只改 `apps/web` 展示层、样式与测试、相关文档；不改后端、契约、数据面；不改首页首屏栅格、顶栏与导航；不引入依赖。
```

## 4. 约束

- 不修改后端接口与数据面；学科中文名只在展示层维护。
- 不把 `SYN-F01..08` 映射为真实学科名。
- 首屏加载与失败占位高度与加载完成态保持一致，避免布局跳动。

## 5. 成功标准

- 首屏出现线上真实学科中文名（如“社会科学（大类）”“物理科学（大类）”），不再出现固定的 0812/0701/0805 演示学科。
- 首页、检索、统计、成果详情、学者门户不再展示 `OA-*` 裸编码。
- 原有与新增测试、构建、文档检查全部通过，1366/375 视觉走查无横向溢出。