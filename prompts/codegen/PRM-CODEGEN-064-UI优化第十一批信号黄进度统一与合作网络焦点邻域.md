---
id: PRM-CODEGEN-064
category: codegen
purpose: 按用户“继续优化，进度条都用信号黄”执行 UI-P10：全站进度类指示统一信号黄并丰富进度动效，同时把合作网络默认视图收为焦点邻域，提升可读性
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/components/MeterBar.vue, apps/web/src/components/StepRail.vue, apps/web/src/views/CollectionView.vue, apps/web/src/views/ClaimView.vue, apps/web/src/views/OutputView.vue, apps/web/src/views/UiKitView.vue, apps/web/src/components/ScholarNetwork.vue, apps/web/src/styles/workbench.css, apps/web/src/styles/stats.css, apps/web/src/styles/app.css, apps/web/src/__tests__/ui-kit.spec.ts, apps/web/src/__tests__/archive-widgets.spec.ts, apps/web/src/__tests__/stats-timeline.spec.ts]
outputs: [MeterBar 进度色参数, 采集任务信号黄进度与运行流光, StepRail 信号黄连接线, 加载轨道信号黄, 容量与来源准入刻度信号黄, 合作网络焦点邻域默认视图与完整网络切换, 单测, 视觉规范与页面文档更新, AI 使用日志, UI-P10 交接单]
relatedSpec: docs/05-构件设计/ui/视觉规范.md 需同步；UI 设计说明书；UI与交互优化计划 §11.10；页面 00、03、04、06、07
notes: 只改前端组件、视图、样式、测试与文档；不改后端、契约、主导航、首屏与主路由；不引入新依赖；不伪造网络节点或进度数值
taskId: UI-P10（UI 与交互优化第十一批：信号黄进度统一与合作网络焦点邻域）
group: 共同维护
stage: 测试与修复第二阶段
baseline: d54197cc
---

# UI 优化第十一批：信号黄进度统一与合作网络焦点邻域

> **版本** v1.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户“继续优化，进度条都用信号黄”指令；公网 P9 版本截图与 `build/ui/p8-after-stats-network-1366.png` 合作网络密集态观察；`docs/05-构件设计/ui/UI与交互优化计划.md` §11.9
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

公网 P9 版本中，进度类指示分散使用墨色、危险红与成功绿：采集任务进度随状态变色，认领材料容量、来源准入比例、三步向导连接线与加载轨道为墨色，导致“信号黄 = 正在推进/进度”的视觉语义不统一。同时，合作网络在默认示例学者下把 240 个节点与 1690 条关系同时画在环上，形成难以辨认的密集团块，焦点学者标签被遮挡。

本批把全站进度类指示统一为信号黄，并让合作网络默认展示焦点学者邻域、按需切换完整网络。

不适用于：修改数据统计口径、更改构成环或数据榜单的墨色阶语义、放宽接口或改动契约。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/components/MeterBar.vue`、`StepRail.vue`、`ScrollProgress.vue` | 共享刻度条、步骤条与滚动进度 |
| 2 | `apps/web/src/views/{CollectionView,ClaimView,OutputView,UiKitView}.vue` | 采集进度、容量与来源准入进度、组件样张 |
| 3 | `apps/web/src/styles/{workbench,stats,app}.css` | 进度条、加载轨道与网络图样式及减少动效分支 |
| 4 | `apps/web/src/components/ScholarNetwork.vue`、`views/StatsNetworkView.vue`、`api/statistics.ts` | 网络节点、边、焦点、路径与无障碍文本 |
| 5 | `apps/web/src/__tests__/{ui-kit,archive-widgets,stats-timeline}.spec.ts` | 刻度条、步骤条与网络图既有断言 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P10。视觉主题、首页首屏、全局顶栏、主导航与主路由保持不变。

【必读文件】
- apps/web/src/components/MeterBar.vue、StepRail.vue、ScrollProgress.vue、ScholarNetwork.vue
- apps/web/src/views/CollectionView.vue、ClaimView.vue、OutputView.vue、UiKitView.vue、StatsNetworkView.vue
- apps/web/src/styles/workbench.css、stats.css、app.css、home.css、archive.css

【约束】
1. 不改视觉主题、不引入依赖、不改后端与契约、不改主导航与主路由；不伪造数据或进度。
2. 进度条全部使用信号黄：
   - 采集任务进度条填充恒为信号黄（不再随 PENDING/SUCCESS/FAILED 变成墨/绿/红；状态仍由状态灯、徽章、下游回执区分）；运行与重试态在填充上加低幅流光，总量未知用信号黄斜纹循环条，减少动效偏好下全部停止。
   - MeterBar 增加 tone 参数（默认 ink，可选 signal）：认领证明材料容量、成果来源准入比例与组件样张中的单值进度使用 signal；数据条（被引刻度、趋势行、误差对比、类型占比等）继续使用墨色，不得改成信号黄。
   - 三步向导连接线完成段、加载轨道改为信号黄；顶部滚动进度保持信号黄。
   - 进度元素只动 scaleX/translate 或透明度，轨道与文字占位不变，不引起布局跳动。
3. 合作网络可读性：
   - ScholarNetwork 新增视图切换：默认“焦点邻域”，只画焦点学者、其直接合作者以及当前合作路径涉及节点与边；焦点节点居中，周边节点环形排布。
   - 提供“完整网络”切换展示快照全部节点与边；切回焦点或路径变化时保持/回落到合理视图，不丢路径高亮。
   - 概览芯片、等价文本与节点列表基于当前显示视图的节点/关系数，并保留完整网络规模说明；焦点标签不被遮挡。节点较多时只给焦点与路径节点常显标签，其余通过底栏键盘/滑动切换读取名称与度中心度。
   - 减少动效偏好下节点、边与脉冲动效停止；1366 与 375 宽无整页横向溢出、不跳变。
4. 测试：补 MeterBar tone、StepRail 填充、ScholarNetwork 焦点邻域/完整网络切换与节点/边数断言；更新受影响的旧断言；既有测试全部通过。
5. 文档留痕：登记本提示词，更新视觉规范、UI 设计说明书、UI 与交互优化计划、页面 00/03/04/06/07、AI 使用日志与 UI-P10 交接单；不写机器绝对路径。
6. 实现完成并验证后按协作流程提交、创建 PR、合入 develop，从 develop 构建部署 web 单服务并公网核对。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 真实浏览器走查结果 + 未执行项与待人工确认项。

【检查点】
所有进度类条（顶部滚动、加载轨道、三步向导、文件容量、来源准入、采集任务）均为信号黄；数据条仍为墨色阶；合作网络默认不再是一团密集连线，焦点学者与直接合作者可辨；完整网络可切换；375 宽无横向滚动。
```

## 4. 输出摘要

用于 P10 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P10 交接单。