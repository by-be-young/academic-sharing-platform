---
id: PRM-CODEGEN-004
category: codegen
purpose: 为门户亮/暗主题切换加入「从页面中心扩大圆圈」的揭示动画，并尊重系统减少动效设置
version: 1.0.0
model: 强代码模型（Claude Sonnet 4 / GPT-5 级）
owner: 待指派
created: 2026-09-30
lastEvaluated: 2026-09-30
effectScore: 4
inputs: [apps/web/src/composables/useTheme.ts, apps/web/src/styles/app.css, apps/packages/ui-tokens/tokens.css（动效令牌）]
outputs: [useTheme.ts 的 apply() 改造, app.css 的 ::view-transition-* 与 keyframes]
relatedSpec: docs/05-构件设计/ui/视觉规范.md §6 动效规范
notes: |
  失效模式①（本次发生）：对 TS DOM lib 版本过度防御，自定义 DocumentWithViewTransition
  接口与内置 startViewTransition 类型冲突（TS2430）。规避：先查 lib 是否已内置，
  能直接调用就不写自定义接口。
  失效模式②：忘记关闭 View Transitions 的默认交叉淡入，圆环会被淡入冲淡。
  规避：对 ::view-transition-old/new(root) 显式 animation: none + mix-blend-mode: normal。
---

# 主题切换圆环揭示动画

> **版本** v1.0　|　**日期** 2026-09-30　|　**负责人** 待指派　|　**评审状态** 已通过
> **上游依据**：`docs/05-构件设计/ui/视觉规范.md` §6（只用 transform/opacity/clip-path，不动布局）

## 1. 提示词正文

```text
门户已用 data-theme 属性切换亮/暗主题（apps/web/src/composables/useTheme.ts）。
为切换加入动画：从页面中心开始，一个圆圈向外扩大，揭示新主题。
要求：
1. 用 document.startViewTransition 包裹 data-theme 的写入；
2. 动画定义在 styles/app.css：关闭默认交叉淡入（::view-transition-old/new(root)
   显式 animation: none + mix-blend-mode: normal），新快照以
   clip-path: circle(0 → 150% at 50% 50%) 从中心扩散，时长与缓动复用设计令牌；
3. 系统开启 prefers-reduced-motion 时直接切换、不播放动画；
4. 浏览器不支持 startViewTransition 时静默降级为直接切换；
5. TypeScript strict，不写 any；先确认 DOM lib 是否已内置 startViewTransition 类型。
```

## 2. 改动文件清单

| 路径 | 修改 | 说明 |
| --- | --- | --- |
| `apps/web/src/composables/useTheme.ts` | 修改 | `apply()` 用 `startViewTransition` 包裹换主题；增加同主题提前返回与减少动效判断 |
| `apps/web/src/styles/app.css` | 追加 | `::view-transition-old/new(root)` 覆盖 + `theme-circle-reveal` keyframes（800ms，`--asp-ease-reveal`） |

## 3. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| **类型过度防御** | 自定义接口与内置 `startViewTransition` 类型冲突，typecheck 报 TS2430 | 先确认 TS DOM lib 版本，能直接调用就不写自定义类型 |
| **默认交叉淡入未关** | 圆环被淡入效果冲淡，看不出扩散 | 对 old/new 两个伪元素显式 `animation: none` + `mix-blend-mode: normal` |
| **减少动效被忽略** | 动画打扰对动效敏感的用户 | 用 `matchMedia('(prefers-reduced-motion: reduce)')` 跳过 |

## 4. 评估记录

| 评估日期 | 使用场景 | 一次通过率 | 人工修正量 | 返工轮次 | effectScore | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-09-30 | 门户亮/暗切换圆环动画（含"更慢一点"的时长调整） | 0 / 1 | 1 处 | 1 | **4 / 5** | 可直接复用，先读 §3 失效模式① |

> 修正明细：删除自定义 `DocumentWithViewTransition` 接口（与内置类型冲突），直接调用 `document.startViewTransition`。
> 详细依据见 [`../_evaluation/效果评估记录.md`](../_evaluation/效果评估记录.md) 记录 4。
