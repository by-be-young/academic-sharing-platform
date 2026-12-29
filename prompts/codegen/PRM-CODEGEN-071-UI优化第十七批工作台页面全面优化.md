---
id: PRM-CODEGEN-071
category: codegen
purpose: 按“现在重点优化工作台页面”全面优化工作台外壳、空态、采集任务、审计筛选、治理、权限与门户维护选人体验，执行 UI-P16
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/layouts/WorkbenchLayout.vue, apps/web/src/components/WorkPanel.vue, apps/web/src/components/ClaimQueue.vue, apps/web/src/views/CollectionView.vue, apps/web/src/views/GovernanceView.vue, apps/web/src/views/AuditView.vue, apps/web/src/views/AccessView.vue, apps/web/src/views/ProfileManageView.vue, apps/web/src/styles/workbench.css, apps/web/src/__tests__/workbench.spec.ts, apps/web/src/__tests__/profile-manage.spec.ts]
outputs: [工作台外壳精简与移动端横向滚动模块导航, WorkEmpty 统一空态与空结果分页收敛, 采集任务状态药丸筛选与中文化回执, 审计筛选两行布局与筛选计数, 治理空态去矛盾与动作分段控件, 权限变更摘要与危险操作区分, 门户维护内嵌学者搜索选择, 更新单测, 走查截图]
relatedSpec: docs/05-构件设计/ui 视觉规范、UI设计说明书 §3.6、UI与交互优化计划 §11.16、页面 05/07/08/09/10
notes: 只改前端工作台组件、视图、样式、测试；不改后端接口与契约，不改首页首屏、全局顶栏、主导航、主路由；保持纸墨中性 + 信号黄主题；不引入依赖
taskId: UI-P16（UI 与交互优化第十七批：工作台页面全面优化）
group: 共同维护
stage: 测试与修复第二阶段
baseline: c7cc3d25
---

# UI 优化第十七批：工作台页面全面优化

> **版本** v1.0.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户“现在重点优化工作台页面”；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.16
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`、`docs/10-过程记录/交接/UI-P16-20261227-交接.md`

## 1. 使用场景

工作台承载申请反馈、门户维护、采集任务、认领审核、数据治理、审计记录与权限范围七个模块。基准走查发现：桌面访客横幅与页内门禁重复；顶部“7 个模块”芯片无信息量；375 窄屏模块导航换行占三行且激活箭头因样式优先级错位；空结果仍显示完整分页条且各模块空态只有一行“暂无…”；采集任务状态筛选只靠下拉，下游状态与操作状态直接暴露英文枚举；审计筛选五个字段挤成一行；治理无数据时左右两栏同时出现矛盾的空提示；权限撤销与授予共用同一信号黄主按钮；门户维护未选学者时只能跳去学者目录，不能在工作台内搜索选人。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/layouts/WorkbenchLayout.vue`、`apps/web/src/styles/workbench.css` | 外壳、导航、空态、响应式样式 |
| 2 | `apps/web/src/components/WorkPanel.vue`、`ClaimQueue.vue`、`WorkGate.vue` | 公共面板、分页、认领队列与门禁 |
| 3 | `apps/web/src/views/CollectionView.vue`、`GovernanceView.vue`、`AuditView.vue`、`AccessView.vue`、`ProfileManageView.vue` | 七个模块的视图与交互 |
| 4 | `apps/web/src/api/client.ts`、`workbench.ts`、`contract.ts` | 学者搜索和现有工作台接口 |
| 5 | `apps/web/src/__tests__/workbench.spec.ts`、`profile-manage.spec.ts` | 既有断言与回归范围 |

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P16。视觉主题（纸墨中性 + 信号黄）、首页首屏、全局顶栏、主导航、主路由与后端契约保持不变。

【目标】
1. 工作台外壳：页内有门禁时全断点隐藏重复访客横幅；移除顶部无信息量的“7 个模块”芯片；900 以下模块导航改为单行横向滚动药丸（隐藏激活箭头、隐藏滚动条、聚焦不裁切），路由切换自动将当前项滚入视野；保持 375 首屏尽快露出主体内容。
2. 公共面板与空态：新增 WorkEmpty 组件统一所有工作台空态，包含图标、标题、说明与可选下一步按钮或路由；空结果时隐藏无意义的“第 1 页 · 共 0 条 / 上一页 / 下一页”分页条，各空态提供切合场景的下一步。认领队列区分申请/申诉与申请人/审核人文案；治理无数据时只保留一个说明卡，不出现左右矛盾提示。
3. 采集任务：创建表单改单行三列布局（来源编号、增量/全量 Segmented、创建按钮），移动端单列；状态筛选改为“全部 + 六态”药丸按钮组并保留当前总数；下游索引/统计状态、resultStatus 与 operation 状态中文化，不暴露英文枚举；保留进度条信号黄与回执结构。
4. 审计筛选：筛选卡改三列两行布局，字段标签去掉杂散图标，占位符给出可理解示例；显示已筛选条件数；无筛选时禁用重置；空态根据是否存在筛选给出重置或刷新入口。
5. 数据治理：无数据时只显示单一空态；动作选择改为“合并/更正/恢复”分段控件；无选中且有数据时右侧给出选择指引；表单主操作统一落位。
6. 权限范围：权限变更摘要行实时展示“授予/撤销 + 账号 + 权限范围”；撤销时主按钮使用深色 plate 变体并与授予的信号黄区分，提交图标随动作变化；保持四权限卡选中态。
7. 门户维护：未选学者的 pick 态保留“去学者目录 / 返回我的申请”，并新增工作台内学者搜索（提交后调用 /api/v1/search/scholars，大小 6）；结果行展示姓名、机构、认领状态与“选择并维护”，点击携带 scholar 查询参数进入同一页面；处理加载、空结果与失败重试；初始挂载不发起搜索请求。
8. 响应式与溢出：1366/375 两视口无横向溢出，长账号编号、机构名、状态枚举与药丸筛选横向滚动不撑爆容器；无窗口跳变。
9. 测试与验证：更新既有断言并新增空态、采集筛选、审计筛选计数、权限摘要、门户维护搜索选择测试；依次执行 typecheck、test、build、check:docs、git diff --check，并登录真实管理员账号做本地与公网 1366/375 走查。
```

## 4. 输出摘要

用于 P16 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P16 交接单。