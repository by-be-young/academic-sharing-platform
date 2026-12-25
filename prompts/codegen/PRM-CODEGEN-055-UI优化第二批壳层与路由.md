---
id: PRM-CODEGEN-055
category: codegen
purpose: 按 UI 与交互优化计划执行第二批（P1），在视觉主题不变的前提下重组路由为四个主页面加多级子页面、收敛全局导航、加入图形面包屑与路由过渡，并建立零跳变基线
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-25
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/pages/00-通用约定.md, apps/web/src/router/index.ts, apps/web/src/App.vue, apps/web/src/components/AppHeader.vue, apps/web/src/components/AppFooter.vue, apps/web/src/components/WorkPanel.vue, apps/web/src/styles/app.css, apps/web/src/styles/atlas.css]
outputs: [apps/web/src/router/index.ts 路由表与重定向, apps/web/src/components/Breadcrumb.vue, apps/web/src/layouts/ArchiveLayout.vue, apps/web/src/layouts/WorkbenchLayout.vue, apps/web/src/components/AppHeader.vue 与 AppFooter.vue 收敛, apps/web/src/App.vue 路由过渡, apps/web/src/styles 零跳变基线, apps/web/src/__tests__/routes.spec.ts, tools/ui/check-atlas.cjs 布局稳定性采集, 视觉规范 §6 与页面 00 同步, 交接单]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 只改前端壳层与路由，不改视图内部排版、接口调用与契约字段；统计子页拆分留待 P3，档案与工作台视图重排留待 P2 与 P4
taskId: UI-P1（UI 与交互优化第二批：壳层与路由）
group: 共同维护
stage: 测试与修复第一阶段
baseline: 7d339880
---

# UI 优化第二批：壳层与路由

> **版本** v1.0　|　**日期** 2026-12-25　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：`docs/05-构件设计/ui/UI与交互优化计划.md`、`docs/05-构件设计/ui/视觉规范.md` v3.2
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于 UI 与交互优化计划的第二批（P1）：把 16 个平铺路由重组为四个主页面加多级子页面，收敛顶栏、分区盘与窄屏底栏，加入图形面包屑与路由出场入场过渡，并建立主区最小高度、滚动策略与滚动条槽位的零跳变基线。

不适用于：视图内部排版与图形化重排（P2 至 P4）、统计子页拆分（P3）、视觉主题更换、后端与契约改动。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/05-构件设计/ui/UI与交互优化计划.md` | 确认目标信息架构、旧路径重定向与零跳变规则 |
| 2 | `docs/05-构件设计/ui/视觉规范.md` | 确认不可改动的色板、造型、红线与动效分级 |
| 3 | `docs/05-构件设计/ui/pages/00-通用约定.md` | URL 恢复、状态呈现与可访问性共用约定 |
| 4 | `apps/web/src/router/index.ts`、`apps/web/src/App.vue` | 路由表、滚动策略与页面容器 |
| 5 | `apps/web/src/components/AppHeader.vue`、`AppFooter.vue`、`WorkPanel.vue`、`AdminNav.vue` | 导航入口与工作台外壳现状 |
| 6 | `apps/web/src/styles/app.css`、`atlas.css`、`apps/packages/ui-tokens/tokens.css` | 既有类名、响应式断点与令牌 |
| 7 | `apps/web/src/__tests__/*.spec.ts`、`tools/ui/check-atlas.cjs` | 路由冒烟与走查约定 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI 与交互优化计划的第二批（P1）：壳层与路由。

【必读文件】
- docs/05-构件设计/ui/UI与交互优化计划.md
- docs/05-构件设计/ui/视觉规范.md
- docs/05-构件设计/ui/pages/00-通用约定.md
- apps/web/src/router/index.ts
- apps/web/src/components/AppHeader.vue

【约束】
1. 视觉主题不变：不改色板、字体栈、圆角与切角语言、纹理与红线；tokens.css 只增不改。
2. 路由重组只在前端：接口调用、契约字段、错误码与板块降级语义保持不变；旧路径重定向保留查询参数与哈希。
3. 零新增运行时依赖：不引入图标库、动画库或路由增强库；图标使用既有 Icon 组件。
4. 壳层组件只消费令牌，图形必须有等价文本，装饰图形 aria-hidden；键盘可达，焦点顺序与视觉顺序一致。
5. 动效只使用 transform 与 opacity；路由出场 120ms、入场 240ms 上移 8px；prefers-reduced-motion 下直接切换。
6. 零跳变基线：主区最小高度、进入新页面回到顶部而同页筛选与分页保留位置、滚动条槽位稳定。
7. 不改视图内部排版与数据请求逻辑；统计子页拆分、工作台模块重排与视图图形化留待后续批次。
8. 不改 services、contracts、specs、data-plane；不执行提交、推送与合并。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 未执行项与待人工确认项。

【检查点】
遇到需要改变契约字段、权限语义、数据口径或视觉主题的判断时，先列出选项等待人工确认。
```

## 4. 输出格式要求

产出位于 `apps/web/src/router/`、`apps/web/src/layouts/`、`apps/web/src/components/`、`apps/web/src/App.vue`、`apps/web/src/styles/`、`apps/web/src/__tests__/`、`tools/ui/check-atlas.cjs`、`docs/05-构件设计/ui/视觉规范.md`、`docs/05-构件设计/ui/pages/00-通用约定.md`、`docs/05-构件设计/ui/UI设计说明书.md`、`apps/web/README.md`，并同步提示词登记、AI 使用日志与交接单。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 旧路径重定向会影响外部书签或评测链接 | 是否接受重定向并保留查询参数 |
| 需要改动契约字段、权限或降级语义 | 是否属于本批范围，或留待业务批次 |
| 统计子页拆分需要改动统计视图内部状态 | 是否提前到本批，或按计划留待 P3 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 首次评估后填写 | | |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。
