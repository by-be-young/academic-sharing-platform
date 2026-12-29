---
id: PRM-CODEGEN-060
category: codegen
purpose: 按 UI 与交互优化计划追加 P6 批次，在视觉主题、业务路由与接口契约不变的前提下，实现列表到详情 L3 共享元素过渡，重做登录、能力目录、404/未接入页为图形化高完成度界面，并补齐测试、响应式与动效验证
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-25
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/pages/00-通用约定.md, apps/web/src/App.vue, apps/web/src/router/index.ts, apps/web/src/components/SummaryList.vue, apps/web/src/components/ScholarAvatar.vue, apps/web/src/components/TypeSeal.vue, apps/web/src/components/icons.ts, apps/web/src/views/OutputView.vue, apps/web/src/views/ScholarView.vue, apps/web/src/views/ScholarsView.vue, apps/web/src/views/LoginView.vue, apps/web/src/views/DocsView.vue, apps/web/src/views/PlaceholderView.vue, apps/web/src/styles/app.css, apps/web/src/main.ts]
outputs: [composables/viewTransition.ts, styles/motion.css, App.vue 过渡协作, SummaryList.vue 与 ScholarsView.vue 共享元素接入, OutputView.vue 与 ScholarView.vue 目标共享标记, LoginView.vue 重做, DocsView.vue 重做, PlaceholderView.vue 重做, __tests__/view-transition.spec.ts, 视觉规范 v3.8, 页面 00 v1.6, UI 设计说明书 v1.12, 优化计划 v0.7, 素材许可清单 v1.8, AI 使用日志 v1.37, UI-P6 交接单]
relatedSpec: docs/05-构件设计/ui/视觉规范.md §6、§8；docs/05-构件设计/ui/UI与交互优化计划.md §11.6
notes: 只改前端视图、组件、样式、测试与文档；不引入新依赖、不改接口与契约、不改主导航与主路由；不虚构真实数据；不执行提交、推送与合并
taskId: UI-P6（UI 与交互优化第七批：次级页面与共享元素过渡）
group: 共同维护
stage: 测试与修复第二阶段
baseline: f676a9fb
---

# UI 优化第七批：次级页面与共享元素过渡

> **版本** v1.0　|　**日期** 2026-12-25　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：`docs/05-构件设计/ui/UI与交互优化计划.md` §8、§11.5，`docs/05-构件设计/ui/视觉规范.md` v3.7（产出同步为 v3.8）
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于 P0 至 P5 完成并部署后的追加批次（P6）：保持档案工业风视觉主题不变，启用 L3 列表到详情共享元素过渡，并把此前未覆盖的登录 `/login`、能力目录 `/docs` 与 404/未接入页重做为图形化、高完成度界面。

不适用于：后端与契约改动、主导航重组、新增业务路由、真实数据接入。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/05-构件设计/ui/视觉规范.md` §6、§7、§8 | 页面范式、响应式与 L3 共享元素/零跳变规则 |
| 2 | `docs/05-构件设计/ui/UI与交互优化计划.md` §8、§11.1～§11.5 | P0 至 P5 已落地边界、收窄项与未启用 L3 的原因 |
| 3 | `apps/web/src/App.vue`、`router/index.ts`、`styles/app.css` | 页面过渡、滚动策略、路由表与既有过渡时长 |
| 4 | `components/SummaryList.vue`、`views/ScholarsView.vue`、`views/OutputView.vue`、`views/ScholarView.vue` | 列表行与卡片链接、详情/门户目标图形位置 |
| 5 | `views/LoginView.vue`、`views/DocsView.vue`、`views/PlaceholderView.vue` | 三个次级页面现状、既有请求与会话逻辑 |
| 6 | `components/icons.ts`、`components/{ActionButton,ScholarAvatar,TypeSeal,Icon}.vue` | 可用图标名与既有自绘图形组件 |
| 7 | `docs/10-过程记录/交接/UI-P5-20261225-交接.md` | 前批收尾口径、未运行项与发布状态 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI 与交互优化追加批（P6）：L3 列表到详情共享元素过渡，以及登录、能力目录、404/未接入页的图形化重做。

【必读文件】
- docs/05-构件设计/ui/视觉规范.md
- docs/05-构件设计/ui/UI与交互优化计划.md
- apps/web/src/App.vue 与 apps/web/src/router/index.ts

【约束】
1. 视觉主题不变：不改色板、字体栈、圆角与切角语言、纹理与红线；不引入新依赖、外部图标库或动画库；图标只使用 icons.ts 中已有名称并保持分组测试一致。
2. 不改主导航、主路由与业务接口：登录继续调用 /api/v1/auth/login 并保留会话存取与既有文案；能力目录仍为 /docs；未知路径与未接入模块仍由 PlaceholderView 承载。
3. L3 共享元素过渡：
   - 成果检索行/卡片方章 TypeSeal 到成果详情档案栏方章，键 output:<id>；学者目录 ScholarAvatar 到学者门户档案卡头像，键 scholar:<id>。
   - 仅在 document.startViewTransition 可用且 prefers-reduced-motion 未开启时启用；导航前标记源图形，路由切换后等待新目标（排除旧节点，最长 600ms）并转交共享名；结束、跳过或异常后清理全部内联共享名与 vt-shared 类。
   - 列表链接保留原生 a[href]，左键普通点击走共享导航，中键与组合键仍能新标签打开。
   - 共享期间页面 Transition 切到零时长并取消 out-in 等待，普通跨页保持 120ms 出场、240ms 入场；首屏挂载、滚动回顶与后退恢复策略不被破坏。
   - 只动 transform 与 opacity，使用 380ms 形变、新快照 240ms 延迟 80ms 淡入、根快照淡出淡入；减少动效下关闭。
4. 登录页：重做为左右两栏，左侧深色身份通行证视觉（自绘轨道、节点、网格、黄色切角 ID 核心、角度读数与权限图例），右侧图标字段表单、行内反馈条；已登录后展示身份条、我的申请与采集任务图形入口及退出按钮；保留原有校验与错误文案。
5. 能力目录：重做为图形化能力目录，顶部标题与五域折线轨道图、三枚网关提示胶囊；六列 Bento 五张能力卡（成果检索深色跨三列、学者门户跨三列、认领申请/异步采集/统计快照各跨两列），行动链接指向真实业务地址；不写长段说明，不保留样例查询参数。
6. 404/未接入页：点阵圆环与大号 404 艺术字、信号黄切角印章；右侧标题、一句说明与总览、成果检索、学者目录三枚图形入口；未接入模块共用模板并显示模块名。
7. 响应式与动效：1366、1024、375 宽与亮暗主题无整页横向溢出；720px 以下能力卡插画移到顶部缩放，不遮挡标题与芯片；所有动效在 prefers-reduced-motion 下关闭；页面切换无横向抖动。
8. 测试：新增 view-transition.spec.ts 覆盖无 API 回退、减少动效回退、共享名交接与清理、失败清理；同步受 RouterLink 改原生链接影响的测试。
9. 文档留痕：同步视觉规范、页面 00、UI 设计说明书、优化计划、素材许可清单、前端 README/ASSETS、提示词登记、AI 使用日志与 P6 交接单；不写机器绝对路径。
10. 不改 services、contracts、specs、data-plane；不执行提交、推送、合并与部署。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 真实 Chrome 探针结果 + 未执行项与待人工复核项。

【检查点】
遇到需要改变主路由、页面文案语义、接口调用或新增外部依赖的判断时，先列出选项等待人工复核。
```

## 4. 输出格式要求

产出位于 `apps/web/src/composables/viewTransition.ts`、`apps/web/src/styles/motion.css`、`apps/web/src/main.ts`、`apps/web/src/App.vue`、`apps/web/src/components/SummaryList.vue`、`apps/web/src/views/{ScholarsView,OutputView,ScholarView,LoginView,DocsView,PlaceholderView}.vue`、`apps/web/src/__tests__/view-transition.spec.ts`、`docs/05-构件设计/ui/{视觉规范,UI设计说明书,UI与交互优化计划,素材许可清单}.md`、`docs/05-构件设计/ui/pages/00-通用约定.md`、`apps/web/{README,ASSETS}.md`，并同步提示词登记、AI 使用日志与 P6 交接单。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 共享过渡范围 | 只接成果方章与学者头像两处；统计与工作台内部切换保持普通出场入场 |
| 能力目录链接 | 五个入口指向真实规范路由；学者入口不带样例查询参数 |
| 登录页行为 | 请求地址、会话存取、成功与退出文案、错误反馈与既有逻辑一致 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| RouterLink 拦截导航 | 自定义 click 因 defaultPrevented 直接返回，View Transition 未启动 | 改用原生 a[href] 加自定义左键点击，保留组合键默认行为 |
| 过渡中被 out-in 冻结 | 旧页滞留、目标未挂载，共享名找不到新节点 | 共享期间取消 out-in 等待并同步完成离场；等待目标排除旧节点 |
| 共享名残留 | 结束后页面仍带 inline view-transition-name 或多个同名节点 | 结束与异常分支都清理源/目标内联名与 vt-shared 类 |
| 页面切换后滚动未复位 | 从列表下部进入详情仍停在旧滚动位置 | 沿用离场后 releaseScroll 与共享过渡收尾，探针验证 scrollY=0 |
| 404 图标名不存在 | 运行时报未知图标 | 只用 icons.ts 既有名称，不凭语义猜测 unlock/lock 等 |
| 能力目录窄屏插画遮挡 | 绝对定位插画压住标题或芯片 | 720px 以下改插画占顶部文档流、缩放并重排卡片顺序 |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。