---
id: PRM-CODEGEN-058
category: codegen
purpose: 按 UI 与交互优化计划执行第五批（P4 工作台域），在视觉主题、接口契约与权限语义不变的前提下重排工作台外壳与七个模块页面，用状态灯、进度条、回执、开关组、对比卡、时间轴、字段级对比与权限矩阵替代纯文字，并保留所有写入、版本、冲突与降级语义
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-25
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/pages/07-管理后台-采集任务管理.md, docs/05-构件设计/ui/pages/08-管理后台-认领审核.md, docs/05-构件设计/ui/pages/09-管理后台-消歧工作台.md, docs/05-构件设计/ui/pages/10-管理后台-审计日志.md, apps/web/src/layouts/WorkbenchLayout.vue, apps/web/src/components/WorkPanel.vue, apps/web/src/components/ClaimQueue.vue, apps/web/src/views/CollectionView.vue, apps/web/src/views/GovernanceView.vue, apps/web/src/views/AuditView.vue, apps/web/src/views/AccessView.vue, apps/web/src/views/ProfileManageView.vue, apps/web/src/api/workbench.ts, apps/web/src/api/task.ts, apps/web/src/api/format.ts, apps/web/src/router/index.ts, apps/web/src/__tests__/workbench.spec.ts, apps/web/src/__tests__/profile-manage.spec.ts, apps/web/src/__tests__/routes.smoke.spec.ts, tools/ui/check-atlas.cjs]
outputs: [WorkbenchLayout.vue 重构, WorkPanel.vue 重构, ClaimQueue.vue 重构, CollectionView.vue、GovernanceView.vue、AuditView.vue、AccessView.vue、ProfileManageView.vue 重排, workbench.css, workbench.spec.ts 同步, check-atlas.cjs 工作台路径与选择器同步, 视觉规范 v3.6 与页面 07-10 同步, UI 设计说明书 v1.10, 优化计划 v0.5, 素材许可清单 v1.6, AI 使用日志 v1.35, UI-P4 交接单]
relatedSpec: docs/05-构件设计/ui/pages/08-认领审核页.md
notes: 只改前端工作台域视图、组件、样式与文档；不改契约字段、接口路径、权限判断、版本固定、幂等键与降级语义；首页与收口留待 P5
taskId: UI-P4（UI 与交互优化第五批：工作台域）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 56274e41
---

# UI 优化第五批：工作台域

> **版本** v1.0　|　**日期** 2026-12-25　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：`docs/05-构件设计/ui/UI与交互优化计划.md` §4.3、§5.3 工作台行、§8 P4，`docs/05-构件设计/ui/视觉规范.md` v3.5（产出同步为 v3.6）
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于 UI 与交互优化计划的第五批（P4）：在不改视觉主题、接口契约与权限语义的前提下，重排工作台外壳与七个模块页面，以左侧模块导航、状态汇总芯片、左队列右详情和图形化状态表达替代纯文字列表，并补齐动效与零跳变。

不适用于：首页与收口（P5）、后端与契约改动、权限判断规则改动。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/05-构件设计/ui/UI与交互优化计划.md` §4.1、§4.3、§5.3、§8 P4 | 确认工作台模块划分、逐页方案与阶段边界 |
| 2 | `docs/05-构件设计/ui/视觉规范.md` §5、§6、§8 | 确认组件形态、页面范式、动效分级与零跳变规则 |
| 3 | `docs/05-构件设计/ui/pages/07` 至 `10` | 确认字段、状态、轮询、版本与回执语义 |
| 4 | `apps/web/src/layouts/WorkbenchLayout.vue`、`components/{WorkPanel,ClaimQueue}.vue` | 现有外壳与公共面板 |
| 5 | `apps/web/src/views/{Collection,Review,ClaimStatus,Governance,Audit,Access,ProfileManage}View.vue` | 现有调用与表单交互 |
| 6 | `apps/web/src/api/{workbench,task,client}.ts`、`router/index.ts` | 契约类型、上传与鉴权规则 |
| 7 | `apps/web/src/__tests__/{workbench,profile-manage,routes.smoke}.spec.ts`、`tools/ui/check-atlas.cjs` | 既有断言与走查选择器 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI 与交互优化计划的第五批（P4）：工作台域。

【必读文件】
- docs/05-构件设计/ui/UI与交互优化计划.md
- docs/05-构件设计/ui/视觉规范.md
- docs/05-构件设计/ui/pages/07 至 10 工作台页面文档

【约束】
1. 视觉主题不变：不改色板、字体栈、圆角与切角语言、纹理与红线；不引入新的运行时依赖；新增样式集中在 styles/workbench.css。
2. 接口调用、契约字段、权限判断、版本固定、幂等键与错误映射保持不变：继续经 api/workbench 与 api/task 调用；一次只允许一次写入；409 保留输入且要求重读；403 锁态；上传仍按 multipart 逐件并复用已成功引用。
3. 工作台外壳：桌面左侧模块图标导航（我的申请、门户维护、管理五模块），顶部状态汇总芯片；窄屏改为横向可滑模块条；未登录时给出登录与认领图形入口；保留面包屑。
4. 公共面板：统一图标页头、管理/申请人徽标、消息条、忙碌提示与底部分页条；写操作时继续用 fieldset disabled 锁定表单。
5. 页面图形化：采集任务六态状态灯、进度条、失败与重试标记、下游索引/统计两段回执；认领审核申请/申诉分段、状态徽章、左队列右详情、三项核对开关组与材料文件卡；治理候选对对比卡与影响三环；审计时间轴与字段级前后值对比；权限矩阵；门户维护深色完善清单与图形化可见性选择。
6. 动效分级：L1 微反馈 120—160ms；L2 状态灯脉冲、消息条与面板淡入、分段滑块、抽屉；只动 transform、opacity；prefers-reduced-motion 下直接切换；状态灯脉冲仅用于运行中与重试中。
7. 零跳变：队列与详情占位固定，切换选中项不塌缩；筛选与分页保留列表区域高度；浮层与抽屉不产生横向抖动；375 宽不横向溢出。
8. 保留既有可访问文本与测试选择器：article、form、button、input、checkbox、下载材料、查看详情、重新申请、previous 查询参数等语义不变；图形给等价文本。
9. 不改 services、contracts、specs、data-plane、其他批次视图；不执行提交、推送与合并。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 未执行项与待人工复核项。

【检查点】
遇到需要改变权限规则、接口字段、轮询节奏或删除既有状态提示的判断时，先列出选项等待人工复核。
```

## 4. 输出格式要求

产出位于 `apps/web/src/layouts/WorkbenchLayout.vue`、`apps/web/src/components/`、`apps/web/src/views/`、`apps/web/src/styles/workbench.css`、`apps/web/src/__tests__/`、`tools/ui/check-atlas.cjs`、`docs/05-构件设计/ui/视觉规范.md`、`docs/05-构件设计/ui/pages/`、`docs/05-构件设计/ui/UI设计说明书.md`、`docs/05-构件设计/ui/UI与交互优化计划.md`、`apps/web/README.md`、`apps/web/ASSETS.md`，并同步提示词登记、AI 使用日志与交接单。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 工作台未登录时的入口 | 本批只显示登录与学者认领入口，不推断权限，不改网关鉴权 |
| 采集任务是否轮询 | 保留手动刷新与操作后刷新，不新增自动轮询 |
| 审计前后值如何对比 | 按顶层字段并排展示变更前与变更后，缺失字段以破折号表示，不推断差异业务含义 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 首次评估后填写 | | |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。