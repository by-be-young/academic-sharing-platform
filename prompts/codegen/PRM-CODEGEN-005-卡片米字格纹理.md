---
id: PRM-CODEGEN-005
category: codegen
purpose: 让门户所有卡片容器背景铺满米字格线条，并把该规则写入架构文档 §9.3 合适位置
version: 1.0.0
model: 强代码模型（Claude Sonnet 4 / GPT-5 级）
owner: 待指派
created: 2026-09-30
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/packages/ui-tokens/tokens.css, apps/web/src/styles/app.css, docs/05-构件设计/ui/视觉规范.md §5/§7]
outputs: [tokens.css 的 --asp-lattice 令牌, app.css 卡片纹理规则, docs/05-构件设计/ui/视觉规范.md §5/§7 条款]
relatedSpec: docs/05-构件设计/ui/视觉规范.md §5 背景处理 / §7 组件规范
notes: |
  失效模式（写入时预判）：卡片 hover 若用 background 简写会清掉 background-image，
  纹理被实色覆盖。规避：hover 只改 background-color，并写入文档约束。
  评估时机：浏览器实跑逐块确认纹理渲染后补数（含亮/暗两主题）。
---

# 卡片米字格纹理

> **版本** v1.0　|　**日期** 2026-09-30　|　**负责人** 待指派　|　**评审状态** 评审中
> **上游依据**：`docs/05-构件设计/ui/视觉规范.md`（原 docs/01 §9.3 独立展开：令牌唯一来源 + 低透明度细线纹理语言）

## 1. 提示词正文

```text
门户所有卡片容器的背景都要铺满「米字格」线条（外框 + 十字中线 + 对角斜线）。
要求：
1. 新纹理必须做成令牌（--asp-lattice，SVG data URI，32px 平铺，不透明度 ≤ 10%），
   加到 apps/packages/ui-tokens/tokens.css §10 背景纹理，禁止在页面样式里现编纹理；
2. 应用到门户全部卡片容器：热门领域 .field、成果卡片 .card、统计分析 .entry、
   全部页面入口 .page-card、认领 CTA .cta；
3. 卡片 hover 只允许改 background-color，不得用 background 简写（会清掉纹理）；
4. 把这条规则同步写进 docs/05-构件设计/ui/视觉规范.md 的合适位置（原 docs/01 §9.3 已独立成文）
   （背景处理 / 组件规范两处都要覆盖），作为长期约束；
5. 纹理保持低存在感：不遮文字、亮暗主题共用、不违反「无渐变」红线。
```

## 2. 改动文件清单

| 路径 | 修改 | 说明 |
| --- | --- | --- |
| `apps/packages/ui-tokens/tokens.css` | 修改 | §10 追加 `--asp-lattice` 令牌（32×32 米字格 SVG） |
| `apps/web/src/styles/app.css` | 修改 | 五类卡片容器叠加 `background-image: var(--asp-lattice)`；`.field:hover` / `.page-card:hover` 由 `background` 简写改 `background-color` |
| `docs/05-构件设计/ui/视觉规范.md` | 修改 | §5 新增「卡片米字格纹理」条款；§7 卡片条目补纹理引用 |

## 3. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| **hover 简写清纹理** | `.field:hover { background: … }` 把 background-image 重置为 none，悬停时纹理消失 | hover 只写 `background-color`；已写入文档条款强制 |
| **现编纹理绕过令牌** | 页面样式直接写 SVG/渐变，令牌失去唯一来源 | 硬约束：纹理必须先进 tokens.css |
| **密度过大遮内容** | 线条过密/过深，影响卡片文字可读性 | 32px 平铺 + 不透明度 ≤ 10%，与等高线同一存在感 |

## 4. 评估记录

| 评估日期 | 使用场景 | 一次通过率 | 人工修正量 | 返工轮次 | effectScore | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 待评估 | 门户全部卡片米字格纹理 + 文档同步 | 待评估 | 待评估 | 待评估 | 待评估 | 需浏览器实跑亮/暗两主题逐块验收后补数 |
