---
id: PRM-CODEGEN-093
category: codegen
purpose: 修复学者目录检索条清空按钮无效、点击后仍被自动检索填回首位作者默认姓名的问题
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/ScholarsView.vue, apps/web/src/styles/archive.css, apps/web/src/__tests__/attack-search.spec.ts]
outputs: [清空与提交空关键词停在空态并保留速览作者, 隐藏浏览器自带搜索清除图标, 清空与恢复检索的回归测试, 线上 web 发布]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 无关键词进入目录的自动检索首位作者与用户主动清空共用同一路径，清空后又被 router.replace 写回 q；需区分首次进入与主动清空
taskId: 学者目录清空关键词未清空修复
group: 共同维护
stage: 代码编写第二阶段
baseline: fec37070
---

# 学者目录清空关键词未清空修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈截图中的学者目录检索条「X」疑似没发挥作用，「点按也是在这个已认领的默认值不断刷新 没有删掉输入的默认值」，要求完成后合并到 develop 并部署
> **下游文档**：`apps/web/src/views/ScholarsView.vue`、`apps/web/src/styles/archive.css`、`apps/web/src/__tests__/attack-search.spec.ts`、`docs/05-构件设计/ui/pages/02-学者检索页.md`、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

无 `q` 首次进入 `/archive/scholars` 时会读取最近成果作者并自动用首位作者姓名写回 `q` 检索，避免空态。检索条右侧清空按钮把关键词置空并移除 URL 的 `q` 后，页面加载逻辑把“无关键词 + 已有速览作者”一律当作回到首位作者，立即 `router.replace` 写回默认姓名并重新检索，表现为清空按钮点按无效、默认姓名不断刷新。此外 `type="search"` 输入框在部分浏览器自带清除图标，与自定义清空按钮重复。

## 2. 提示词正文

```text
这里的“X”貌似没发挥作用 点按也是在这个已认领的默认值不断刷新 没有删掉输入的默认值
完成后合并到develop并部署
```

## 3. 边界与验证

- `ScholarsView.vue` 增加用户主动清空标记：清空按钮与提交空关键词均置位并移除 `q`，加载时停在空态、清空结果与失败态，保留最近成果作者速览供点选；仅直接进入无 `q` 目录时保留自动检索首位作者。清空后静默刷新速览作者以匹配当前合成数据范围，不自动发起检索；再次提交姓名、选中联想或点选速览作者后恢复检索并清除标记。
- 空态文案区分有无速览作者：有速览作者时提示输入姓名或点选速览，不再误报“暂时没有可速览的作者”。
- `archive.css` 隐藏 `.arc-searchbar input[type='search']` 的浏览器原生清除图标，清空统一走检索条右侧按钮。
- 新增回归测试：自动检索默认作者后点清空，输入框为空、URL 无 `q`、不重发学者检索、速览条保留且可再次点选检索；提交空白关键词同样停在空态。
- 验证：`npm run typecheck`、前端全量 Vitest、`npm run build`、`npm run check:docs`；经 PR 合入 develop 后从合并提交重新构建并发布线上，公网复核清空与重新检索。
