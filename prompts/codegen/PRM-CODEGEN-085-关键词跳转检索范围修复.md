---
id: PRM-CODEGEN-085
category: codegen
purpose: 修复成果详情点击关键词进入检索后范围仍为“全部”、结果近乎全量的问题：关键词标签跳转携带 searchIn=keyword 落到关键词/摘要范围
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/OutputView.vue, apps/web/src/__tests__/detail-views.spec.ts, docs/05-构件设计/ui/pages/04-成果详情页.md]
outputs: [apps/web/src/views/OutputView.vue, apps/web/src/__tests__/detail-views.spec.ts, docs/05-构件设计/ui/pages/04-成果详情页.md]
relatedSpec: docs/05-构件设计/ui/pages/04-成果详情页.md
notes: 仅改前端跳转参数；多词过宽命中由已合入 develop 的 PRM-CODEGEN-084（minimum_should_match=3<75% 与完整短语优先层）解决
taskId: 成果详情关键词跳转落到关键词范围
group: 共同维护
stage: 代码编写第二阶段
baseline: 32f5b3ab
---

# 成果详情关键词跳转落到关键词范围

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈“通过点击关键词进入的搜索，居然还是搜索全部”并附成果详情关键词区截图
> **下游文档**：[04-成果详情页](../../docs/05-构件设计/ui/pages/04-成果详情页.md) v1.7、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用户从成果详情页“关键词”区点击关键词标签，进入检索页按该关键词查找相关成果。此前标签链接只携带 `q`，检索范围仍默认“全部”，检索页范围选择器显示“全部”，与点击关键词的预期不符。

## 2. 提示词正文

```text
通过点击关键词进入的搜索，居然还是搜索全部
```

## 3. 边界与验证

- `OutputView.vue` 关键词标签链接改为 `{ name: 'search', query: { q: word, searchIn: 'keyword' } }`；检索页读取 `searchIn=keyword` 后范围显示“关键词/摘要”，请求携带 `searchIn=keyword`。
- `detail-views.spec.ts` 新增用例：校验关键词链接 `href` 的 `q` 与 `searchIn` 参数，点击后路由查询参数一致。
- `04-成果详情页.md` 升 v1.7 补关键词跳转范围口径。
- 多词检索命中过宽（如 `freedom of expression` 命中 68,534 项）由 develop 已有的 PRM-CODEGEN-084（`minimum_should_match=3<75%` 与完整短语优先层）处理，本次不改服务端。
- 验证：前端 `vue-tsc --noEmit`、`vitest` 全量、`vite build`、`npm run check:docs` 通过；合并 develop 后从 merge commit 构建并发布，在公网点击 `freedom of expression` 核验范围为“关键词/摘要”。