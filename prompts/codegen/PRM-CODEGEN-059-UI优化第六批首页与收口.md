---
id: PRM-CODEGEN-059
category: codegen
purpose: 按 UI 与交互优化计划执行第六批（P5 首页与收口），在视觉主题、静态样例与接口契约不变的前提下重排首页，用图标入口、大数字、类型与学科分布条、学科缩略图、成果卡片和单步认领入口替代说明文字与重复样例徽章，并补齐动效、布局稳定性验证与文档收口
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-25
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/pages/00-通用约定.md, apps/web/src/views/HomeView.vue, apps/web/src/data/demo.ts, apps/web/src/data/home.ts, apps/web/src/components/TypeSeal.vue, apps/web/src/components/StatusBadge.vue, apps/web/src/components/ScholarAvatar.vue, apps/web/src/components/MeterBar.vue, apps/web/src/components/CountUp.vue, apps/web/src/components/Icon.vue, apps/web/src/components/icons.ts, apps/web/src/components/TerrainMap.vue, apps/web/src/components/TerrainScene.vue, apps/web/src/styles/app.css, apps/web/src/styles/atlas.css, apps/web/src/__tests__/routes.smoke.spec.ts, tools/ui/check-atlas.cjs]
outputs: [HomeView.vue 重排, DisciplineThumb.vue 或等价首页缩略图组件, home.css, app.css 与 atlas.css 旧首页样式清理, routes.smoke.spec.ts 首页断言同步, check-atlas.cjs 首页选择器与布局稳定性采集同步, 视觉规范 v3.7, UI 设计说明书 v1.11, 优化计划 v0.6, 素材许可清单 v1.7, AI 使用日志 v1.36, 布局稳定性走查报告, UI-P5 交接单]
relatedSpec: docs/05-构件设计/ui/UI与交互优化计划.md §5.3 首页行
notes: 只改前端首页、首页样式、测试与走查脚本及文档；不引入新依赖、不改接口调用、不虚构真实数据、不新增详情或学科跳转链接、不破坏既有测试语义
taskId: UI-P5（UI 与交互优化第六批：首页与收口）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 56274e41
---

# UI 优化第六批：首页与收口

> **版本** v1.0　|　**日期** 2026-12-25　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：`docs/05-构件设计/ui/UI与交互优化计划.md` §5.3 首页行、§6、§8 P5，`docs/05-构件设计/ui/视觉规范.md` v3.6（产出同步为 v3.7）
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于 UI 与交互优化计划的收尾批（P5）：保持档案工业风视觉主题与静态样例性质不变，重排首页首屏、概览带、学科区、最近归档与认领入口，以图形和数字替代说明句与重复样例徽章，并完成动效回归、布局稳定性验证、文档与交接收口。

不适用于：后端与契约改动、新增真实数据源、为静态样例补详情或学科跳转链接。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/05-构件设计/ui/UI与交互优化计划.md` §5.3 首页行、§6、§8 P5、§11 | 确认首页逐项方案、动效与零跳变规则、阶段边界与既有收窄 |
| 2 | `docs/05-构件设计/ui/视觉规范.md` §2、§5、§6、§7、§8 | 确认色板、组件形态、页面范式、响应式、动效与红线 |
| 3 | `apps/web/src/views/HomeView.vue`、`apps/web/src/data/demo.ts`、`apps/web/src/data/home.ts` | 现有首页结构、真实样例字段与静态数据范围 |
| 4 | `apps/web/src/components/{TypeSeal,StatusBadge,ScholarAvatar,MeterBar,CountUp,Icon,TerrainMap,TerrainScene}.vue`、`components/icons.ts` | 可复用的图形组件与图标名称 |
| 5 | `apps/web/src/styles/{app,atlas,archive,stats,workbench}.css`、`main.ts` | 既有首页样式、共用壳层样式与样式引入顺序 |
| 6 | `apps/web/src/__tests__/routes.smoke.spec.ts`、`tools/ui/check-atlas.cjs` | 既有首页断言、走查选择器与布局偏移采集 |
| 7 | `docs/10-过程记录/交接/UI-P4-20261225-交接.md` | 前批收尾口径、未运行项与复发风险 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI 与交互优化计划的收尾批（P5）：首页与收口。

【必读文件】
- docs/05-构件设计/ui/UI与交互优化计划.md
- docs/05-构件设计/ui/视觉规范.md
- apps/web/src/views/HomeView.vue 与首页相关样式

【约束】
1. 视觉主题不变：不改色板、字体栈、圆角与切角语言、纹理与红线；不引入新的运行时依赖；首页新样式集中到 styles/home.css，旧首页专用死样式在确认不影响其他页面后清理。
2. 首页全为静态样例：不连接真实接口、不虚构平台真实规模、不把静态样例编号包装成真实档案；展示的数据继续来自 data/demo.ts 的 outputs、scholars、fields 与 outputTypes。
3. 首屏：左侧品牌字、缩短的引导语、搜索框与 4 个图标入口（成果检索、学者门户、统计分析、工作台）；右侧保留 TerrainMap 学科地形、角度尺与刻度；移除首屏说明性小字。
4. 概览带：三张大数字指标（成果档案、研究学者、学科方向）配合固定宽度数字递增；右侧或下方给出成果类型占比条（四类灰阶区分，带类型方章、名称与数量）与学科分布条（三个学科，横条按最大值缩放并给出数量）；全页只保留 1 处「静态样例」图例。
5. 学科区：三张学科卡改为固定比例地形缩略图（自建 SVG，程序绘制，无位图）、序号与领域代码、名称、英文名、占比条与成果数量；卡片不是链接，保留悬停抬升与信号顶线。
6. 最近归档：改为三张等宽卡片，包含 TypeSeal、标题、作者缩写圈与姓名、年份、引用条与数值；卡片不是详情链接；保留「浏览论文」入口并指向 type=paper&sort=recency。
7. 认领入口：收敛为深色档案面板，含一枚图形图标、标题与单个主行动按钮「发现学者门户」；删除说明段落。
8. 动效：只动 transform、opacity 与 stroke-dasharray；使用 reveal 错峰揭示、占比条与引用条 scaleX、卡片悬停抬升、数字递增（CountUp）；固定数字容器宽度、缩略图与卡片预留高度，刷新与悬停不改变文档流；prefers-reduced-motion 下直接切换。
9. 零跳变与响应式：1366、1024、375、320 宽与亮暗主题无整页横向溢出；主区最小高度由壳层保证；不改变顶栏、底栏与其他页面。
10. 测试与走查：更新 routes.smoke.spec.ts 首页断言（三张成果卡、全页仅 1 处静态样例图例、卡片与学科卡无详情或学科链接、浏览论文链接带 type=paper&sort=recency）；更新 tools/ui/check-atlas.cjs 首页选择器，并让布局稳定性采集记录首页与路由切换的 CLS 与主区高度变化，产出走查报告。
11. 保留既有搜索行为：首页搜索提交到 /search 并带 q；键盘 / 聚焦首页搜索、G 分区盘、T 主题切换等全局快捷键不被破坏。
12. 不改 services、contracts、specs、data-plane、其他批次视图；不执行提交、推送与合并。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 未执行项与待人工复核项。

【检查点】
遇到需要改变首页数据口径、新增跳转链接或调整全局壳层样式的判断时，先列出选项等待人工复核。
```

## 4. 输出格式要求

产出位于 `apps/web/src/views/HomeView.vue`、`apps/web/src/components/`、`apps/web/src/styles/{home,app,atlas}.css`、`apps/web/src/main.ts`、`apps/web/src/__tests__/routes.smoke.spec.ts`、`tools/ui/check-atlas.cjs`、`docs/05-构件设计/ui/视觉规范.md`、`docs/05-构件设计/ui/UI设计说明书.md`、`docs/05-构件设计/ui/UI与交互优化计划.md`、`docs/05-构件设计/ui/素材许可清单.md`、`apps/web/README.md`、`apps/web/ASSETS.md`，并同步提示词登记、AI 使用日志、布局稳定性走查报告与交接单。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 首页静态样例是否可点击 | 成果卡与学科卡保持非链接，只有显式检索与「浏览论文」入口可跳转 |
| 学科分布与类型占比口径 | 只统计 `data/demo.ts` 的 12 条样例成果，不等同于平台真实规模，页面保留静态样例图例 |
| 旧首页样式清理 | 仅删除只服务旧 HomeView 的规则，保留 `.section-heading`、`.scholar-card`、`.home-section` 等共享或仍被其他页面引用的选择器 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 全局 label 规则撑高表单 | 搜索框被普通 `<label>` 包裹后出现额外 margin 或块级布局 | 继续使用 `label.sr-only` 或 aria-label，不让 label 参与首页栅格 |
| 数字递增导致宽度抖动 | CountUp 从 0 到 12 时数字位数变化推动相邻元素 | 数字容器使用等宽字并预留 `ch` 最小宽度 |
| 卡片高度不一致 | 学科名、作者名长短不同导致网格行高跳动 | 缩略图固定比例，标题最小高度固定，作者行限制行数 |
| 重复样例徽章回归 | 子区块又各自加 `.demo-label` | 仅概览标题处保留 1 处图例，测试断言 `.demo-label` 数量为 1 |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。