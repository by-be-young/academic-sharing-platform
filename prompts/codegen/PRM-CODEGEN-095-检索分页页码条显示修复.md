---
id: PRM-CODEGEN-095
category: codegen
purpose: 修复检索页页码条显示诡异：按首末页与当前页前后各两页展示（首三页和末三页固定展示首/末五页），移除旧 `.pagination` 样式串扰并禁用深页超窗口页码
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/SearchView.vue, apps/web/src/styles/archive.css, apps/web/src/__tests__/search-view.spec.ts, apps/web/src/__tests__/attack-search.spec.ts]
outputs: [apps/web/src/views/SearchView.vue, apps/web/src/styles/archive.css, apps/web/src/__tests__/search-view.spec.ts, apps/web/src/__tests__/attack-search.spec.ts]
relatedSpec: docs/05-构件设计/ui/pages/01-成果检索页.md
notes: 页码条复用了旧 `.pagination` 类，旧规则 `.pagination button[aria-label^='第']` 会把带“第 N 页”标签的边界页码拉宽并覆盖圆角与字体；深页原逻辑只拼出 1、直达边界页与当前页，缺少末页与当前页邻域
taskId: 检索分页页码条显示修复
group: 共同维护
stage: 代码编写第二阶段
baseline: 943dd823
---

# 检索分页页码条显示修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈“这个地方的显示还是很诡异，一般来说是显示首末两页、所在页和前后紧邻两页（首三页和末三页特殊处理）”，并附深页页码条截图
> **下游文档**：[检索页文档](../../docs/05-构件设计/ui/pages/01-成果检索页.md) v1.10、[视觉规范](../../docs/05-构件设计/ui/视觉规范.md) v3.26、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用户在成果检索页浏览深页时，页码条显示为 `1 … 999 1000 … 1009`：当前页 1009 排在末尾且缺少总末页，当前页前后邻页缺失；边界页 1000 因带有“第 1000 页…”的 `aria-label` 命中旧 `.pagination` 样式，被拉成虚线宽胶囊，与其他页码按钮尺寸不一致。

根因有两处：一是页码条 `<footer>` 同时带有 `arc-pager` 与旧 `pagination` 类，旧 `.pagination button` 规则覆盖了档案域按钮的圆角、字体和最小尺寸，`.pagination button[aria-label^='第']` 进一步把边界页拉宽；二是 `pageItems` 在深页只加入首末直达边界（1、999、1000）与当前页，未按常规页码条生成当前页邻域与总末页。

## 2. 提示词正文

```text
这个地方的显示还是很诡异，一般来说是显示首末两页、所在页和前后紧邻两页（首三页和末三页特殊处理）

修好后合并到develop再推送
```

## 3. 边界与验证

- 页码条：总页数 ≤ 7 全部列出；否则展示首末页与当前页前后各两页，当前页 ≤ 3 时固定展示 1–5 与末页，当前页 ≥ 总页数 − 2 时固定展示首页与末五页；缺口只有一页时直接补页码而不显示省略号。
- 样式：检索分页 `<footer>` 移除旧 `pagination` 类，删除 `.arc-page-btn.is-boundary` 虚线边界样式与对应 `title/aria-label`，页码按钮恢复统一尺寸。
- 深页：超过一万条直接跳转窗口的页码照常展示但置灰禁用，悬停提示通过下一页顺序翻页；当前页仍标 `is-current` 并禁用，一万条内页码可点击。
- 测试：`search-view.spec.ts` 更新深页展示断言与分页容器选择器；`attack-search.spec.ts` 扩充首三/末三、单页缺口补全、深页邻域展示与禁用态用例。
- 文档：检索页文档升 v1.10、视觉规范升 v3.26。
- 验证：`npm run typecheck`、`npm run test --workspace @asp/web`、`npm run build`、`npm run check:docs` 通过。
