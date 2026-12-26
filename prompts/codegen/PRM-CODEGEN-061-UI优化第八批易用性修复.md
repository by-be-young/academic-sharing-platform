---
id: PRM-CODEGEN-061
category: codegen
purpose: 按用户对公网成品“按钮点不了、找不到学科成果”的反馈执行 UI-P7 易用性修复：首页顶端保持不变，首页其余区域接入线上检索数据并全部可点击，成果检索无条件下默认展示全部成果，修复工作台访客提示与窄屏导航
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-26
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/06-测试/公网访客缺陷清单-20261225.md, docs/05-构件设计/ui/UI与交互优化计划.md, docs/05-构件设计/ui/视觉规范.md, apps/web/src/views/HomeView.vue, apps/web/src/views/SearchView.vue, apps/web/src/layouts/WorkbenchLayout.vue, apps/web/src/styles/home.css, apps/web/src/styles/workbench.css, apps/web/src/api/client.ts, apps/web/src/api/format.ts, apps/web/src/__tests__/routes.smoke.spec.ts, apps/web/src/__tests__/search-view.spec.ts]
outputs: [HomeView.vue 下半区线上数据与真实链接, SearchView.vue 无条件浏览与学科可读标签, WorkbenchLayout.vue 访客提示, workbench.css 窄屏换行, __tests__/routes.smoke.spec.ts, __tests__/search-view.spec.ts, 优化计划 v0.8, AI 使用日志 v1.38, UI-P7 交接单]
relatedSpec: docs/05-构件设计/ui/UI设计说明书.md §4；docs/06-测试/公网访客缺陷清单-20261225.md 02、03、04、08
notes: 只改前端视图、组件、样式、测试与文档；不改后端、契约、主导航与主路由；不引入新依赖；首页首屏与顶栏不动；不伪造学科名称映射
taskId: UI-P7（UI 与交互优化第八批：易用性修复）
group: 共同维护
stage: 测试与修复第二阶段
baseline: b21f37df
---

# UI 优化第八批：易用性修复

> **版本** v1.0　|　**日期** 2026-12-26　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：`docs/06-测试/公网访客缺陷清单-20261225.md` 02、03、04、08，`docs/05-构件设计/ui/UI与交互优化计划.md` §8、§11.6
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用户查看公网 P6 成品后反馈“首页顶端不变，其他赶紧优化好了；有些按钮点都点不了，也不知道计算机科学与技术等成果到底在哪”。本批保持首页首屏（标题、检索框、快捷入口、地形图）和全局顶栏不变，修复首页下半区不可点击、线上数据与首页静态样例脱节、成果检索空条件无结果、工作台访客提示矛盾与窄屏导航裁切。

不适用于：后端与契约改动、真实数据接入、主路由重组。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/06-测试/公网访客缺陷清单-20261225.md` | 访客已复现的按钮与学科问题 |
| 2 | `apps/web/src/views/HomeView.vue`、`styles/home.css` | 首页现有静态样例结构与样式 |
| 3 | `apps/web/src/views/SearchView.vue`、`api/client.ts`、`api/format.ts` | 检索空条件限制、分面值与展示格式 |
| 4 | `apps/web/src/layouts/WorkbenchLayout.vue`、`styles/workbench.css` | 访客提示和窄屏模块条 |
| 5 | `apps/web/src/__tests__/{routes.smoke,search-view}.spec.ts` | 既有测试断言与需要同步的行为 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P7 易用性修复。保持首页首屏（标题、检索框、快捷入口、地形图）和全局顶栏不变，其余区域立即改为可点击、与线上检索数据一致的界面。

【必读文件】
- docs/06-测试/公网访客缺陷清单-20261225.md
- apps/web/src/views/HomeView.vue 与 apps/web/src/styles/home.css
- apps/web/src/views/SearchView.vue、apps/web/src/api/client.ts、apps/web/src/api/format.ts

【约束】
1. 不改视觉主题、不引入新依赖、不改主导航与主路由、不改后端与契约。
2. 首页首屏 `.hm-hero` 保持原结构、原文案与原样式，不修改。
3. 首页下半区改为读取 `/api/v1/search/outputs`（浏览全部年份时使用合法兜底条件 yearFrom=1，且仅在请求中携带，不改变地址栏）：
   - 概览指标、成果类型、学科方向、按学科浏览、最近归档全部来自线上响应；加载中显示“—”和固定高度，失败时显示可重试提示，不能跳动。
   - 概览指标卡、成果类型行、学科分布行、8 张学科卡、3 张最近归档卡全部是真实链接；点击后进入对应筛选或真实成果详情。
   - 学科显示不伪造映射：线上 SYN-F01 至 SYN-F08 使用“学科方向 01”等可读名称并保留原编码，旧 0812/0701/0805 只作为兼容标签。
   - 不再把本地演示数据（DEMO-0001 等）作为可点击成果；移除首页对本地 demo 数据的依赖。
4. 成果检索：无任何筛选条件时默认请求线上成果（yearFrom=1、sort=relevance、size=10、分面 type/field/year），结果区显示“全部已知年份”提示；有筛选时保持原有 URL 状态与请求参数；零结果时仍显示当前生效学科与清除按钮。
5. 学科分面芯片使用可读标签，不再只显示裸编码；选中但不在分面中的学科仍需显示并可清除。
6. 工作台：未登录提示改为“访客预览，可查看只读内容；登录后可提交申请或执行管理操作”，不否认下方可见数据；窄屏模块导航允许换行，全部模块完整可见，不横向裁切。
7. 测试：更新 routes.smoke 首页断言为真实可点击链接；为 SearchView 新增空条件浏览测试；保持原有检索、分页、错误态测试通过。
8. 文档留痕：更新优化计划、UI 设计说明书、AI 使用日志、提示词登记与 P7 交接单；不写机器绝对路径。
9. 不改 services、contracts、specs、data-plane；不执行提交、推送、合并与部署。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 真实浏览器走查结果 + 未执行项与待人工确认项。

【检查点】
如果线上 SYN 学科编码没有可确认的中文名称，不要自行映射为计算机科学与技术等真实学科，如实显示“学科方向 NN”与编码并在交付说明中说明。
```

## 4. 输出摘要

用于 P7 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P7 交接单。