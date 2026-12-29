---
id: PRM-CODEGEN-096
category: codegen
purpose: 修复首页概览与成果类型、学科计数同点进档案结果数量不一致的问题，统一为覆盖全部成果的合法浏览口径
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/api/browse.ts, apps/web/src/views/HomeView.vue, apps/web/src/views/SearchView.vue, apps/web/src/layouts/StatsLayout.vue, apps/web/src/views/ScholarsView.vue, apps/web/src/__tests__/search-view.spec.ts, apps/web/src/__tests__/routes.smoke.spec.ts]
outputs: [空条件浏览改用四类成果类型 OR 兜底并移除 yearFrom=1, 首页类型与学科链接透传合成数据开关, 空条件与带筛选请求口径回归测试, 页面文档同步与线上 web 发布]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 首页与空条件浏览原先以 yearFrom=1 充当合法兜底，排除 8,439 条年份未知成果；点进类型或学科后不再携带该条件，结果数与首页分面计数不一致
taskId: 首页计数与档案结果口径一致修复
group: 共同维护
stage: 代码编写第二阶段
baseline: 416ed367
---

# 首页计数与档案结果口径一致修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈截图：首页「成果类型占比」显示论文 416,472、专利 208,261、项目 208,242、获奖 208,298，点击「论文」进入 `/archive/outputs?type=paper` 后命中 418,566 项；用户要求「外部显示数量和实际点进去不符。修复完后合并到develop并部署」
> **下游文档**：`docs/05-构件设计/ui/pages/01-成果检索页.md`、`docs/05-构件设计/ui/pages/06-统计分析页.md`、`docs/05-构件设计/ui/UI设计说明书.md`、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

访客在首页查看概览指标、成果类型占比、学科分布与学科卡，再点击进入成果检索页。首页与检索页空条件浏览原先都以 `yearFrom=1` 作为满足「关键词与过滤条件至少一项」契约的合法兜底，年份区间过滤会排除年份未知的 8,439 条线上成果（全量 1,049,712 条）；点进某个类型或学科后该兜底条件不再发送，结果因此包含年份未知成果，出现首页计数与点进后数量不一致（论文 416,472 对 418,566，SYN-F04 104,701 对 105,762）。此外首页关闭「显示合成数据」后，各成果入口未携带同一开关。

## 2. 提示词正文

```text
外部显示数量和实际点进去不符。

修复完后合并到develop并部署
```

## 3. 边界与验证

- `api/browse.ts` 以 `BROWSE_TYPES`（paper、patent、project、award 四类合法类型的 OR）替换 `BROWSE_YEAR_FROM`；无任何条件时用它作为契约认可的兜底条件，覆盖全部成果（含年份未知），仅在请求中携带，不写入地址栏。线上 ES 核对：`asp_outputs` 有效文档 1,049,712 条，全部属于四类之一，其中 8,439 条缺少 `publish_year`。
- `HomeView.vue` 概览读取改为四类成果 OR，分面计数与检索页空条件浏览同口径；类型、学科、全部成果、浏览论文与失败重试入口在关闭「显示合成数据」时统一携带 `includeMock=false`。
- `SearchView.vue` 空条件浏览发送四类成果 OR、不再注入 `yearFrom`；按类型或学科筛选时保持只发自身条件；空条件结果徽标改为「全部成果」。`StatsLayout.vue`、`ScholarsView.vue` 的默认浏览请求同步改用 `BROWSE_TYPES`。
- 回归测试：首页请求携带四类 OR 且无 `yearFrom`、关闭合成数据后各入口带 `includeMock=false`；检索页空条件浏览、按类型或学科筛选不注入年份兜底的请求断言。
- 验证：`npm run typecheck`、`npm run test --workspace @asp/web`、`npm run build`、`npm run check:docs`；PR 合入 develop 后由合并提交重新构建并发布线上，公网复核首页类型与学科计数和点进后命中数一致。
