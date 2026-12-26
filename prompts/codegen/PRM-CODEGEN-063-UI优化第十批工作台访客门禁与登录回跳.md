---
id: PRM-CODEGEN-063
category: codegen
purpose: 按用户“继续优化”执行 UI-P9 工作台访客体验收口：鉴权模块以图形化访问门禁替代红色告警与无效表单，登录后回到原页面，门户维护给出清晰的访客态与选人引导
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/layouts/WorkbenchLayout.vue, apps/web/src/components/WorkPanel.vue, apps/web/src/components/ClaimQueue.vue, apps/web/src/views/CollectionView.vue, apps/web/src/views/GovernanceView.vue, apps/web/src/views/AuditView.vue, apps/web/src/views/AccessView.vue, apps/web/src/views/ProfileManageView.vue, apps/web/src/views/LoginView.vue, apps/web/src/styles/workbench.css, apps/web/src/api/task.ts, apps/web/src/__tests__/workbench.spec.ts, apps/web/src/__tests__/profile-manage.spec.ts, build/ui/p9-before-audit.json]
outputs: [WorkGate.vue 共享访问门禁, WorkPanel.vue 访客态, 工作台各视图访客分流, ProfileManageView 访客态与未选学者引导, LoginView redirect 回跳, workbench.css 门禁样式, 单测, 视觉规范与页面文档更新, AI 使用日志, UI-P9 交接单]
relatedSpec: docs/05-构件设计/ui/视觉规范.md 需同步；UI 设计说明书；UI与交互优化计划 §11.9；页面 00 与工作台相关页面文档
notes: 只改前端工作台外壳、组件、视图、样式、测试与文档；不改后端、契约、主导航与主路由；不引入新依赖；访客态不发起鉴权请求、不伪造任何业务数据
taskId: UI-P9（UI 与交互优化第十批：工作台访客门禁与登录回跳）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 2bc5b85d
---

# UI 优化第十批：工作台访客门禁与登录回跳

> **版本** v1.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户“继续优化”指令；`build/ui/p9-before-audit.json` 公网 P8 基线审计；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.8
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

公网 P8 基线审计发现：访客进入工作台各模块时，顶部已有访客预览横幅，下方仍出现宽幅粉红告警“请先登录账号”，并继续渲染可输入的创建任务、权限变更、审计筛选表单以及“共 0 条”分页；门户维护在未带学者编号或访客访问时显示“REQUEST FAILED / 门户维护暂时不可用”，视觉上像页面故障。本批把工作台鉴权模块统一为成熟的门禁引导，并让登录后回到原页面。

不适用于：后端鉴权与契约改动、放宽工作台权限、向访客展示任何私有数据。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/layouts/WorkbenchLayout.vue`、`apps/web/src/components/WorkPanel.vue` | 访客横幅、会话判断、面板结构与分页 |
| 2 | `apps/web/src/components/ClaimQueue.vue`、`views/{Collection,Governance,Audit,Access,ProfileManage}View.vue` | 各鉴权模块的初始请求、表单与错误态 |
| 3 | `apps/web/src/views/LoginView.vue`、`apps/web/src/api/client.ts`、`api/task.ts` | 内存会话、登录流程与 401 处理 |
| 4 | `apps/web/src/styles/workbench.css` | 工作台设计令牌、已有图形与响应式样式 |
| 5 | `apps/web/src/__tests__/{workbench,profile-manage}.spec.ts` | 既有测试在无会话下直接挂载视图，需要同步 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P9 工作台访客体验收口。视觉主题、主导航与主路由保持不变。

【必读文件】
- apps/web/src/layouts/WorkbenchLayout.vue、apps/web/src/components/WorkPanel.vue、apps/web/src/components/ClaimQueue.vue
- apps/web/src/views/CollectionView.vue、GovernanceView.vue、AuditView.vue、AccessView.vue、ProfileManageView.vue、LoginView.vue
- apps/web/src/styles/workbench.css、apps/web/src/api/client.ts、apps/web/src/api/task.ts

【约束】
1. 不改视觉主题、不引入新依赖、不改主导航与主路由、不改后端与契约；访客态不伪造数据、不隐藏真实错误。
2. 新增共享图形化访问门禁 WorkGate：纸墨中性底色 + 信号黄核心图标 + 同心圆/轨道线图形，标题、说明与主次入口；主入口为“账号登录”并携带当前内部路径 redirect，次入口回到公开成果或学者目录。带轻量入场与轨道动效，并尊重 prefers-reduced-motion；桌面与 375 窄屏不横向溢出、不跳变。
3. 工作台鉴权模块（我的申请、认领审核、采集任务、数据治理、审计记录、权限范围）：
   - 访客（内存会话无 accessToken）进入时不再请求私有接口、不显示红色“请先登录账号”告警、不渲染无效表单/筛选/分页，改为在工作台页头下展示对应模块的 WorkGate 门禁说明与登录入口。
   - 已登录时保持原有数据加载与操作逻辑不变；若会话中途失效返回 401，保留清晰提示。
   - WorkbenchLayout 访客横幅文案与门禁一致并精简；登录入口携带当前路径 redirect。
4. 门户维护：
   - 访客进入直接显示门禁（登录后维护学者门户），不请求接口，不显示 REQUEST FAILED；携带 scholar 查询时登录回跳保留该查询。
   - 已登录但未带 scholar 查询时不再报“门户维护暂时不可用”，改为“选择要维护的学者门户”的引导卡，主入口去学者目录、次入口回我的申请。
   - 已有 scholar 但接口 403/503 等仍保留原有权限态与错误态。
5. 登录页：读取经校验的内部 redirect（以 / 开头且非 //、非 /login），登录成功后 router.replace 回原页面；无 redirect 保持原行为。退出登录保持原行为。
6. 测试：同步 workbench 与 profile-manage 测试为已登录态设置内存会话；新增访客门禁不发请求、显示登录入口与模块文案，门户维护访客态/未选学者引导态，以及登录 redirect 回跳用例。既有测试全部继续通过。
7. 文档留痕：登记本提示词，更新视觉规范、UI 设计说明书、UI 与交互优化计划、通用约定与工作台相关页面文档、AI 使用日志与 P9 交接单；不写机器绝对路径。
8. 不改 services、contracts、specs、data-plane；实现完成并验证后按协作流程提交、PR 合入 develop、从 develop 构建部署 web 并公网核对。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 真实浏览器公网走查结果 + 未执行项与待人工确认项。

【检查点】
访客看不到任何私有数据或无意义的空分页；点击门禁“账号登录”进入登录页并携带 redirect；未登录不会触发 401 私有接口请求；375 宽度下工作台各页无整页横向滚动。
```

## 4. 输出摘要

用于 P9 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P9 交接单。