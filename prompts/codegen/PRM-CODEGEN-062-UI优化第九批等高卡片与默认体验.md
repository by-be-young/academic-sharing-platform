---
id: PRM-CODEGEN-062
category: codegen
purpose: 按用户对公网 P7 成品的反馈执行 UI-P8 体验收口：成果与学者卡片严格等高对齐，统计页进入即有数据且改用可读学科选择与示例学者，学者目录不再要求先输入姓名
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-26
lastEvaluated: 待评估
effectScore: 待评估
inputs: [apps/web/src/styles/archive.css, apps/web/src/styles/home.css, apps/web/src/layouts/StatsLayout.vue, apps/web/src/views/StatsInstitutionsView.vue, apps/web/src/views/StatsNetworkView.vue, apps/web/src/views/ScholarsView.vue, apps/web/src/composables/useStatsScope.ts, apps/web/src/api/format.ts, apps/web/src/__tests__/stats-timeline.spec.ts, apps/web/src/__tests__/detail-views.spec.ts, docs/05-构件设计/ui/UI与交互优化计划.md]
outputs: [archive.css 与 home.css 卡片等高, StatsLayout.vue 默认范围与学科选择器, StatsNetworkView.vue 学者名称标题, StatsInstitutionsView.vue 空态解释, ScholarsView.vue 线上作者速览, useStatsScope.ts 注入键, 单测, 优化计划 v0.9, AI 使用日志 v1.39, UI-P8 交接单]
relatedSpec: docs/05-构件设计/ui/页面/06-统计分析页.md 需同步；UI 设计说明书 §3.9/§4.1；页面 00、页面 01、页面 02
notes: 只改前端视图、布局、样式、测试与文档；不改后端、契约、主导航与主路由；不引入新依赖；不伪造学科中文名
taskId: UI-P8（UI 与交互优化第九批：等高卡片与统计/学者默认体验）
group: 共同维护
stage: 测试与修复第二阶段
baseline: cb4a56b3
---

# UI 优化第九批：等高卡片与统计/学者默认体验

> **版本** v1.0　|　**日期** 2026-12-26　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户对公网 P7 成品的反馈“档案的每张卡片高度不一致、统计页不输入就什么也没有等等”，`docs/05-构件设计/ui/UI与交互优化计划.md` §8、§11.8
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用户实际浏览公网成品后指出：成果档案卡片视图在不同标题长度下高度参差；统计页打开后必须手工输入“领域代码”才有内容，网络页还要求输入学者 ID；学者目录也停在“先输入姓名”的空态。本批以真实线上数据为依据，统一卡片尺寸并把默认入口改为可直接浏览。

不适用于：后端接口与契约改动、造假的统计排名、把合成学科码映射为真实中文专业名。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `apps/web/src/styles/archive.css`、`apps/web/src/styles/home.css` | 现有卡片网格与标题、底部结构 |
| 2 | `apps/web/src/layouts/StatsLayout.vue`、`composables/useStatsScope.ts` | 统计范围条的输入、URL 同步与子页注入 |
| 3 | `apps/web/src/views/StatsOverviewView.vue`、`StatsInstitutionsView.vue`、`StatsTrendsView.vue`、`StatsNetworkView.vue` | 空态条件与各子页加载触发 |
| 4 | `apps/web/src/views/ScholarsView.vue`、`api/client.ts`、`api/format.ts` | 学者接口 q 必填限制与线上可复用的作者字段 |
| 5 | `apps/web/src/__tests__/{stats-timeline,detail-views}.spec.ts` | 既有统计范围与学者目录测试断言 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志前端工程助手，执行 UI-P8 体验收口。按真实线上数据修复“档案卡片高度不一致、统计页不输入就没有内容、学者目录空态”等问题。

【必读文件】
- apps/web/src/styles/archive.css、apps/web/src/styles/home.css
- apps/web/src/layouts/StatsLayout.vue、apps/web/src/composables/useStatsScope.ts
- apps/web/src/views/StatsOverviewView.vue、StatsInstitutionsView.vue、StatsTrendsView.vue、StatsNetworkView.vue
- apps/web/src/views/ScholarsView.vue、api/client.ts、api/format.ts

【约束】
1. 不改视觉主题、不引入新依赖、不改主导航与主路由、不改后端与契约；不伪造学科中文名或统计数据。
2. 档案卡片严格等高：
   - 成果卡片网格所有行统一高度；卡片内部使用弹性列布局，标题固定两行并截断，作者单行省略，底部日期与被引始终贴底对齐。
   - 学者目录卡片同样跨行等高，姓名与机构单行省略，底部编号与箭头对齐；首页最近归档卡片与学科卡也保持等高对齐。
3. 统计页进入即有数据：
   - 进入 `/stats/*` 且 URL 未带学科时，自动读取线上检索分面，默认选中首个可用学科（SYN-F01），并将规范化范围写回地址栏；加载期间显示统计准备骨架，不闪现“等待领域条件”。
   - 范围条的领域文本输入改为可读学科选择框（学科方向 01 · SYN-F01（1,295）），选择后立即查询；仍支持 URL 传入的任意既有学科值追加为选项。
   - 网络子页在未指定学者时，由最近线上成果作者自动选出示例学者并写入 URL，网络、中心度与合作路径直接可看；网络面板标题优先显示学者姓名，无法取得姓名时回退编号。
   - 机构排名在当前范围没有机构数据时，展示原因解释与返回成果检索/切换学科的指引，不只是一行“暂无机构排名”。
   - 子页与范围条保留原有 URL 参数规则；年份、机构、学者与类型等已有功能不能退化。
4. 学者目录默认体验：
   - 未带关键词进入 `/archive/scholars` 时不再停在“先输入姓名”：从线上最近成果收集作者姓名，自动加载首位作者的学者卡片，并提供可点击的作者姓名速览；点击速览作者或用搜索框提交后进入正常关键词检索。
   - 找不到作者或请求失败时给出可重试/可输入的状态，不白屏。
5. 测试：同步 stats-timeline 与 detail-views 测试，新增统计默认学科/示例学者/可读选项、学者目录默认作者速览断言；所有既有测试继续通过。
6. 文档留痕：登记本提示词，更新优化计划、UI 设计说明书、页面 00/01/02/06、AI 使用日志与 P8 交接单；不写机器绝对路径。
7. 不改 services、contracts、specs、data-plane；实现完成并验证后按协作流程提交、PR 合入 develop、从 develop 构建部署 web 并公网核对。

【输出格式】
改动文件列表 + 每项用途 + 实际执行的验证命令与输出 + 真实浏览器公网走查结果 + 未执行项与待人工确认项。

【检查点】
线上学科仍只有合成编码 SYN-F01 至 SYN-F08 时，只能显示“学科方向 NN”可读标签并保留编码，不得自行改成计算机科学与技术等真实专业名称。机构排名为空必须如实解释数据边界。
```

## 4. 输出摘要

用于 P8 实现登记；实际产出与验证结果见 AI 使用日志与 UI-P8 交接单。