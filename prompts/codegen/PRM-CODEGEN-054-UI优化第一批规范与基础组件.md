---
id: PRM-CODEGEN-054
category: codegen
purpose: 按 UI 与交互优化计划执行第一批（P0），在不改变视觉主题的前提下扩展设计令牌、建立自绘图标集与基础图形组件，并同步视觉规范 v3.2
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-25
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, apps/packages/ui-tokens/tokens.css, apps/web/src/styles/app.css, apps/web/src/components, apps/web/src/router/index.ts]
outputs: [tokens.css 增量, apps/web/src/components/icons.ts 与基础图形组件, apps/web/src/views/UiKitView.vue 组件样张, apps/web/src/__tests__/ui-kit.spec.ts, 视觉规范 v3.2, 素材许可与前端说明同步, 交接单]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 只做基础层，不改路由结构、页面内容与后端契约；页面范式与信息架构调整留待后续批次
taskId: UI-P0（UI 与交互优化第一批：规范与基础组件）
group: 共同维护
stage: 测试与修复第一阶段
baseline: 7ec674fd
---

# UI 优化第一批：规范与基础组件

> **版本** v1.0　|　**日期** 2026-12-25　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：`docs/05-构件设计/ui/UI与交互优化计划.md`、`docs/05-构件设计/ui/视觉规范.md` v3.1
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于 UI 与交互优化计划的第一批（P0）：扩展设计令牌、建立自绘图标集与基础图形组件、提供组件样张与单元测试，并把已落地内容写入视觉规范 v3.2。

不适用于：路由与信息架构重组、页面内容重排、视觉主题更换、后端与契约改动。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/05-构件设计/ui/UI与交互优化计划.md` | 确认本批范围、量化目标与零跳变规则 |
| 2 | `docs/05-构件设计/ui/视觉规范.md` | 确认不可改动的色板、造型与红线 |
| 3 | `apps/packages/ui-tokens/tokens.css` | 令牌唯一来源，只增不改 |
| 4 | `apps/web/src/styles/app.css`、`apps/web/src/components/*.vue` | 沿用既有类名、令牌与组件写法 |
| 5 | `apps/web/src/router/index.ts`、`apps/web/src/__tests__/*.spec.ts` | 样张路由与测试约定 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI 与交互优化计划的第一批（P0）：规范与基础组件。

【必读文件】
- docs/05-构件设计/ui/UI与交互优化计划.md
- docs/05-构件设计/ui/视觉规范.md
- apps/packages/ui-tokens/tokens.css
- apps/web/src/styles/app.css

【约束】
1. 视觉主题不变：不改色板、字体栈、圆角与切角语言、纹理与红线；tokens.css 只新增令牌，不改既有取值。
2. 零新增运行时依赖：图标与图形全部为项目自绘 SVG 与 CSS，登记素材许可。
3. 不改路由结构与页面内容，不改 services、contracts、specs、data-plane。
4. 新组件使用作用域样式并只消费令牌；图形必须有等价文本，装饰图形 aria-hidden。
5. 动效只使用 transform、opacity、clip-path；骨架使用不透明度脉动，不用渐变位移；尊重 prefers-reduced-motion。
6. 抽屉使用原生 dialog，锁定滚动并补偿滚动条宽度，关闭后焦点回到触发元素。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 待人工确认项。

【检查点】
遇到需要改变信息架构、路由路径、契约字段或视觉主题的判断时，先列出选项等待人工确认。
```

## 4. 输出格式要求

产出位于 `apps/packages/ui-tokens/tokens.css`、`apps/web/src/components/`、`apps/web/src/views/UiKitView.vue`、`apps/web/src/__tests__/ui-kit.spec.ts`、`docs/05-构件设计/ui/视觉规范.md`、`docs/05-构件设计/ui/素材许可清单.md`、`apps/web/ASSETS.md`、`apps/web/README.md`，并同步提示词登记、AI 使用日志与交接单。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 需要改动路由或页面范式 | 是否进入下一批（P1）并确认信息架构方案 |
| 需要新增运行时依赖 | 是否接受引入，或改用自绘实现 |
| 图标或图形风格与既有界面冲突 | 是否调整图标网格、描边粗细或尺寸阶梯 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 首次评估后填写 | | |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。
