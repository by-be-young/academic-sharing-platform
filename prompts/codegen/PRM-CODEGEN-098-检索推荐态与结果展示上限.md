---
id: PRM-CODEGEN-098
category: codegen
purpose: 成果检索页改为推荐态与检索态两段呈现：无已生效条件时只取少量推荐成果，检索结果限制展示前 100 条
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/SearchView.vue, apps/web/src/styles/archive.css, apps/web/src/__tests__/search-view.spec.ts, apps/web/src/__tests__/attack-search.spec.ts, docs/05-构件设计/ui/pages/00-通用约定.md, docs/05-构件设计/ui/pages/01-成果检索页.md, docs/05-构件设计/ui/UI设计说明书.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/UI与交互优化计划.md]
outputs: [apps/web/src/views/SearchView.vue, apps/web/src/styles/archive.css, apps/web/src/__tests__/search-view.spec.ts, apps/web/src/__tests__/attack-search.spec.ts, docs/05-构件设计/ui/pages/00-通用约定.md, docs/05-构件设计/ui/pages/01-成果检索页.md, docs/05-构件设计/ui/UI设计说明书.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/UI与交互优化计划.md]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 推荐态仍发起请求，仅取 6 条按被引量精选成果并隐藏全库总数与分页；检索态每页 10 条、最多展示前 10 页 100 条，超上限页码显示返回第一页提示且不发请求
taskId: 检索推荐态与结果展示上限
group: 共同维护
stage: 代码编写第二阶段
baseline: ea7c2134
---

# 检索推荐态与结果展示上限

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户关于全量检索性能及大型网站检索设计的讨论，随后要求“可以设计一下，并同步文档口径。搜索前还是要查，但是不查全量，只查一部分作为推荐内容。对于搜索结果，不显示那么多。你来设计。注意文档中不要出现AI穿帮。”
> **下游文档**：[通用约定](../../docs/05-构件设计/ui/pages/00-通用约定.md) v1.17、[成果检索页](../../docs/05-构件设计/ui/pages/01-成果检索页.md) v1.13、[UI 设计说明书](../../docs/05-构件设计/ui/UI设计说明书.md) v2.1、[视觉规范](../../docs/05-构件设计/ui/视觉规范.md) v3.28、[UI 与交互优化计划](../../docs/05-构件设计/ui/UI与交互优化计划.md) v0.19、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

无关键词与筛选条件进入成果检索页时，不再把百万级全库结果、全部总数与十万页分页直接铺开，而以少量按被引量精选的成果作为推荐内容，仍保留关键词、类型、学科与年份筛选入口；有关键词或筛选条件时进入检索态，结果总数与分面照常呈现，但限制最多展示前 10 页共 100 条，避免深页翻找与重复全量展示。

## 2. 提示词正文

```text
每次检索都显示全部数据会浪费性能吗？其他较大型网站对于检索功能是怎么设计的？不改代码，告诉我即可

可以设计一下，并同步文档口径。搜索前还是要查，但是不查全量，只查一部分作为推荐内容。对于搜索结果，不显示那么多。你来设计。注意文档中不要出现AI穿帮。
```

## 3. 边界与验证

- 推荐态：无已生效 `q/type/field/yearFrom/yearTo` 时仍请求 `searchOutputs`，以 `BROWSE_TYPES` 四类 OR 兜底，固定 `sort=citations`、`page=1`、`size=6`，带 `facets=['type','field','year']` 保留筛选入口；结果头显示“06 项推荐 / 按被引量精选”，页头只保留“条件 推荐”，隐藏命中数、页码、排序分段、分页与类型/学科计数徽标，年份分布保留；页尾显示“输入关键词或选择筛选条件，检索更多成果。”
- 检索态：延续每页 10 条、排序与分面计数；页码条与跳页输入上限为 10，总数超过 100 时页尾标注“仅展示前 100 条”；直接访问 `?page=101` 及更大页码且存在生效条件时不发送请求，显示“仅展示前 100 条结果 / 当前页码超出可浏览范围，请返回第一页，或细化关键词与筛选条件。”与“返回第一页”按钮。
- 状态判定：已生效关键词从 URL `q` 派生，输入框未提交文字不提前改变推荐态与条件计数；条件变化回到第 1 页。
- 不改后端接口、契约、ES 索引、统计口径与数据库；服务端分页窗口与游标能力保留。
- 验证：`npm run typecheck` 通过；`npm run test --workspace @asp/web` 23 个测试文件 360 项通过（检索页 23 项、检索页攻击性与边界用例 42 项）；`npm run build` 通过；`npm run check:docs` 通过；`git diff --check` 无空白错误。
