---
id: PRM-CODEGEN-056
category: codegen
purpose: 按 UI 与交互优化计划执行第三批（P2 档案域），在视觉主题不变的前提下重排成果检索、学者目录、学者门户、成果详情与认领申请五个页面，补齐档案域图形组件，内部链接切到规范路由
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-25
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/pages/01-成果检索页.md, docs/05-构件设计/ui/pages/02-学者检索页.md, docs/05-构件设计/ui/pages/03-学者门户页.md, docs/05-构件设计/ui/pages/04-成果详情页.md, docs/05-构件设计/ui/pages/05-认领申请页.md, apps/web/src/views/SearchView.vue, apps/web/src/views/ScholarsView.vue, apps/web/src/views/ScholarView.vue, apps/web/src/views/OutputView.vue, apps/web/src/views/ClaimView.vue, apps/web/src/components/SummaryList.vue, apps/web/src/components/ScholarTimeline.vue, apps/web/src/styles/app.css, apps/web/src/api/contract.ts, apps/web/src/api/client.ts]
outputs: [TypeSeal.vue, StatusBadge.vue, RingGauge.vue, YearHistogram.vue, StepRail.vue, TimelineRail.vue, icons.ts 补充字段与文件图标, SearchView.vue 与 SummaryList.vue 重排, ScholarsView.vue 重排, ScholarView.vue 与 ScholarTimeline.vue 重排, OutputView.vue 重排, ClaimView.vue 三步向导, apps/web/src/api/client.ts 合作者方法, search-view.spec.ts 与 detail-views.spec.ts 同步, tools/ui/check-atlas.cjs 选择器同步, 视觉规范 v3.4 与页面 01-05 同步, 交接单]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 只改前端档案域视图与组件；不改契约字段、接口路径、权限与降级语义；统计域留待 P3，工作台与门户维护留待 P4
taskId: UI-P2（UI 与交互优化第三批：档案域）
group: 共同维护
stage: 测试与修复第一阶段
baseline: 7d339880
---

# UI 优化第三批：档案域

> **版本** v1.0　|　**日期** 2026-12-25　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：`docs/05-构件设计/ui/UI与交互优化计划.md` §5.3 档案域各行、`docs/05-构件设计/ui/视觉规范.md` v3.3
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于 UI 与交互优化计划的第三批（P2）：在不改视觉主题与契约的前提下，按计划 §5.3 重排成果检索、学者目录、学者门户、成果详情与认领申请五个页面，补齐档案域图形组件，并把档案域内部链接切到 P1 的规范路由。

不适用于：统计域（P3）、工作台与门户维护（P4）、首页（P5）、视觉主题更换、后端与契约改动。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/05-构件设计/ui/UI与交互优化计划.md` §5.3、§6 | 确认档案域逐页方案、动效分级与零跳变规则 |
| 2 | `docs/05-构件设计/ui/视觉规范.md` §3—§5、§8 | 确认三级信息密度、图标与图形组件形态、动效约束 |
| 3 | `docs/05-构件设计/ui/pages/00-通用约定.md`、`01`—`05` | 确认 URL 恢复、状态呈现、各页字段口径 |
| 4 | `apps/web/src/views/{SearchView,ScholarsView,ScholarView,OutputView,ClaimView}.vue` | 现有状态机、调用与降级语义 |
| 5 | `apps/web/src/components/{SummaryList,ScholarTimeline,Segmented,Chip,MeterBar,SkeletonBlock,EmptyArt,Icon}.vue`、`icons.ts` | 复用的基础组件与图标名 |
| 6 | `apps/web/src/api/{client,contract,format,usePanel,task,workbench}.ts` | 契约字段与上传校验 |
| 7 | `apps/web/src/__tests__/{search-view,detail-views,ui-kit,routes.smoke}.spec.ts`、`tools/ui/check-atlas.cjs` | 既有断言与走查选择器 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI 与交互优化计划的第三批（P2）：档案域。

【必读文件】
- docs/05-构件设计/ui/UI与交互优化计划.md
- docs/05-构件设计/ui/视觉规范.md
- docs/05-构件设计/ui/pages/00-通用约定.md 至 05-认领申请页.md
- apps/web/src/views/SearchView.vue 等五个档案域视图

【约束】
1. 视觉主题不变：不改色板、字体栈、圆角与切角语言、纹理与红线；tokens.css 只增不改；不引入新的运行时依赖。
2. 接口调用、契约字段、错误码与降级语义保持不变：各视图仍经 @/api/client 调用同一路径与参数；状态判定（403、404、降级、重试、URL 恢复）不改口径。
3. 图形化优先用自绘 SVG、CSS 与既有 Icon 组件；每个图形必须给出等价文本，装饰图形 aria-hidden；键盘可达。
4. 动效分级：L1 微反馈 120—160ms；L2 状态过渡 200—320ms；L3 列表到详情按计划评估，本批不引入 View Transitions；只动 transform、opacity 与 clip-path；prefers-reduced-motion 下直接切换。
5. 零跳变：占位与内容同高；筛选与翻页期间保留旧结果并降透明度标记更新中；图形尺寸用固定视框；窗口宽度变化不引起横向溢出。
6. 内部链接改用规范路由：/archive/outputs、/archive/outputs/:id、/archive/scholars、/archive/scholars/:id、/archive/scholars/:id/claim、/workbench/profile?scholar=X。
7. 不改 services、contracts、specs、data-plane、其他批次视图；不执行提交、推送与合并。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 未执行项与待人工复核项。

【检查点】
遇到需要改变契约字段、权限语义、数据口径或视觉主题的判断时，先列出选项等待人工复核。
```

## 4. 输出格式要求

产出位于 `apps/web/src/components/`、`apps/web/src/views/`、`apps/web/src/styles/`、`apps/web/src/api/client.ts`、`apps/web/src/__tests__/`、`tools/ui/check-atlas.cjs`、`docs/05-构件设计/ui/视觉规范.md`、`docs/05-构件设计/ui/pages/01`—`05`、`docs/05-构件设计/ui/UI设计说明书.md`、`docs/05-构件设计/ui/UI与交互优化计划.md`、`apps/web/README.md`，并同步提示词登记、AI 使用日志与交接单。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 需要为合作者、完善度调用契约已有但客户端未封装的操作 | 是否在前端客户端补方法，不改路径与字段 |
| 学者门户分段子页超出契约可支持范围（如公开访问下的完善度） | 是否改为仅公开可读分段，完善度回工作台维护页 |
| 列表到详情的共享元素过渡 | 本批按计划默认方案不启用，是否提前 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 首次评估后填写 | | |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。