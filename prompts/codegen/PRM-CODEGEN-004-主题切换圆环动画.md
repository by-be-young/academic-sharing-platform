---
id: PRM-CODEGEN-004
category: codegen
purpose: "为门户亮/暗主题切换加入「从页面中心扩大圆圈」的揭示动画，并尊重系统减少动效设置"
version: "1.0.0"
model: "未提供精确模型标识（历史仅记录模型类别）"
owner: "吴昌骏、林绍宁"
created: "2026-09-30"
lastEvaluated: "2026-10-13"
effectScore: 4
inputs: ["apps/web/src/composables/useTheme.ts", "apps/web/src/styles/app.css", "apps/packages/ui-tokens/tokens.css（动效令牌）"]
outputs: ["useTheme.ts 的 apply() 改造", "app.css 的 ::view-transition-* 与 keyframes"]
relatedSpec: "docs/05-构件设计/ui/视觉规范.md §6 动效规范"
notes: |
  失效模式①（本次发生）：对 TS DOM lib 版本过度防御，自定义 DocumentWithViewTransition
  接口与内置 startViewTransition 类型冲突（TS2430）。规避：先查 lib 是否已内置，
  能直接调用就不写自定义接口。
  失效模式②：忘记关闭 View Transitions 的默认交叉淡入，圆环会被淡入冲淡。
  规避：对 ::view-transition-old/new(root) 显式 animation: none + mix-blend-mode: normal。
  本轮按规范化后的文档可复用性评分，依据见 prompts/_evaluation/提示词文档规范化与评审报告.md；不新增运行或人工统计。
taskId: "未登记（历史任务）"
group: "未登记（历史记录）"
stage: "前端实现"
baseline: "未登记（历史记录）"
---

# 主题切换圆环揭示动画

> **版本** v1.0　|　**日期** 2026-09-30　|　**负责人** 吴昌骏、林绍宁 |　**评审状态** 已通过
> **上游依据**：`docs/05-构件设计/ui/视觉规范.md` §6（只用 transform/opacity/clip-path，不动布局）
> **下游文档**：[提示词资产清单](../README.md)、[评审报告](../_evaluation/提示词文档规范化与评审报告.md)。
> 本轮文档规范化与评分已初步验收通过（2026-10-13）；实测与业务决策的缺项按评审报告继续补齐。

## 1. 使用场景

用于在现有门户亮暗主题切换上添加或维护圆环揭示。不重新设计主题体系，不增加手动减少动效开关，不推测浏览器支持；不支持 View Transitions 时直接切换。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/composables/useTheme.ts` | 当前主题状态、存储和切换时机 |
| 2 | `apps/web/src/styles/app.css` | 圆环及旧/新快照层叠样式 |
| 3 | `apps/packages/ui-tokens/tokens.css` | 缓动与系统减少动效约束 |
| 4 | 视觉规范 §6 与 TypeScript 配置 | 动效边界和 DOM lib 类型支持 |

## 3. 提示词正文

```text
为现有 data-theme 亮暗切换维护从页面中心扩大的圆环揭示动画。

【必读文件】
- apps/web/src/composables/useTheme.ts
- apps/web/src/styles/app.css
- apps/packages/ui-tokens/tokens.css
- docs/05-构件设计/ui/视觉规范.md §6

【约束】
1. 用 document.startViewTransition 包裹主题写入；切换与本地保存保持既有职责。
2. 旧/新快照关闭默认交叉淡入，animation: none，mix-blend-mode: normal。
3. 新快照 clip-path 从圆心扩散；当前已批准样式为 800ms，缓动引用既有令牌。
4. 系统 prefers-reduced-motion 为 reduce 时直接切换；不新增手动开关。
5. 浏览器不支持 startViewTransition 时直接切换，不建立多余兼容层。
6. TypeScript strict；先查 DOM lib，使用已内置类型，不再自定义冲突的 Document 接口。

【输出格式】
实际改动文件、层叠与令牌依据、检查命令结果和浏览器效果核对项。

【检查点】
需要改变已批准时长或视觉设计时，列出具体调整；复用既有规则的实现直接继续。
```

## 4. 输出格式要求

修改 `useTheme.ts` 与 `app.css`，保留有效中文注释。仓库根运行 `npm run typecheck`、`npm run build`；核对亮→暗、暗→亮、系统减少动效与不支持接口的分支。不将本轮文档审查写成新的浏览器实测。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 改变已批准视觉/动效参数 | 视觉负责人确认具体差异 |
| 浏览器分支无法验证 | 说明未验证项，不推断兼容性 |
| 类型定义与现有 lib 冲突 | 优先核对已安装 DOM 类型，避免无依据兼容代码 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| **类型过度防御** | 自定义接口与内置 `startViewTransition` 类型冲突，typecheck 报 TS2430 | 先确认 TS DOM lib 版本，能直接调用就不写自定义类型 |
| **默认交叉淡入未关** | 圆环被淡入效果冲淡，看不出扩散 | 对 old/new 两个伪元素显式 `animation: none` + `mix-blend-mode: normal` |
| **减少动效被忽略** | 动画打扰对动效敏感的用户 | 用 `matchMedia('(prefers-reduced-motion: reduce)')` 跳过 |

## 7. 评估记录

| 评估日期 | 使用场景 | 一次通过率 | 人工修正量 | 返工轮次 | effectScore | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-09-30 | 门户亮/暗切换圆环动画（含"更慢一点"的时长调整） | 0 / 1 | 1 处 | 1 | **4 / 5** | 可直接复用，先读 §6 失效模式① |

> 修正明细：删除自定义 `DocumentWithViewTransition` 接口（与内置类型冲突），直接调用 `document.startViewTransition`。
> 详细依据见 [`../_evaluation/效果评估记录.md`](../_evaluation/效果评估记录.md) 记录 4。

### 本轮评审

| 评估日期 | 使用场景 | 一次通过率 | 人工修正量 | 返工轮次 | effectScore | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-10-13 | 模板规范化与复用性评审 | 未重新实测 | 未统计 | 未统计 | 4 | 当前代码可核对圆环、默认淡入关闭与系统减少动效分支；历史仅一处类型修正。 |

评分依据与验收清单见[评审报告](../_evaluation/提示词文档规范化与评审报告.md)。历史统计保持原值，本轮不推算一次通过率、人工修正量或业务覆盖率。
