---
id: PRM-CODEGEN-092
category: codegen
purpose: 修复成果检索页年份起止输入框中选定的 From/To 无法继续调整、只能清除或重新进入的问题
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/SearchView.vue, apps/web/src/__tests__/attack-search.spec.ts]
outputs: [年份输入范围改为仅取未带年份筛选的分面并保留完整范围, 年份筛选后继续调整起止的回归测试, 线上 web 发布]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 年份分面计数按筛选后结果集计算，带年份筛选的响应只剩当前区间；仅记录未带年份筛选响应的上下界
taskId: 检索页年份起止范围无法调整修复
group: 共同维护
stage: 代码编写第二阶段
baseline: 943dd823
---

# 检索页年份起止范围无法调整修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈截图中的年份筛选卡片「From 和 To 一旦确定就再也无法调整，只能重新进入」，要求修复 bug、合入 develop 并部署
> **下游文档**：`apps/web/src/views/SearchView.vue`、`apps/web/src/__tests__/attack-search.spec.ts`、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

成果检索页左侧年份筛选卡片通过年份输入框设置起止年份。选定年份后，后续检索请求带上 `yearFrom`/`yearTo`，年份分面按筛选后的结果集只返回区间内的年份桶；输入框的 `min`/`max` 与提交时的收束范围原本取自当前响应分面，收缩为当前已选年份，导致再次输入或步进都会被收束回原值，只能点「清除」或重新进入页面。

## 2. 提示词正文

```text
这个地方，From 和 To 一旦确定就再也无法调整，只能重新进入。修复bug，合入develop部署
```

## 3. 边界与验证

- `SearchView.vue` 抽出 `facetYearBounds` 计算可用年份上下界；`yearBounds` 改为仅在请求未带年份筛选时按响应分面更新，不随后续带年份筛选的响应收缩；尚无完整范围（如直接打开带年份条件的链接）时保持 1–9999 宽松范围，输入框与提交收束均可继续调整。
- 新增回归测试：选定年份后分面收缩仍保留完整范围并可继续改起止年份；直接打开带年份条件的链接也能调整。
- 验证：`npm run typecheck`、前端 23 文件 347 项单测、`npm run build`、`npm run check:docs`；PR 合入 develop 后由合并提交重新构建并发布线上，公网复核年份改选与起止调整。