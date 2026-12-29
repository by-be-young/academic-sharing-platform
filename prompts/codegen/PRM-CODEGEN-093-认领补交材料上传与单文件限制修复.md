---
id: PRM-CODEGEN-093
category: codegen
purpose: 修复工作台我的申请补交材料无法读取所选文件而被服务端拒绝的问题，并将认领申请与补交材料统一为每次仅上传 1 份证明材料
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/components/ClaimQueue.vue, apps/web/src/views/ClaimView.vue, apps/web/src/api/task.ts, apps/web/src/__tests__/workbench.spec.ts, apps/web/src/__tests__/archive-widgets.spec.ts]
outputs: [我的申请补交材料与申诉表单改用 change 事件读取所选单份文件, upload 仅允许单份证明材料并同步容量文案, 补交提交与单文件限制回归测试, 页面文档与线上 web 发布]
relatedSpec: specs/portal/SPEC-PORT-001-门户认领与审核流程.md
notes: 表单渲染在申请记录 v-for 内，模板 ref 被收集为数组导致读不到文件；按用户要求每次仅可上传 1 份证明材料
taskId: 认领补交材料上传与单文件限制修复
group: 共同维护
stage: 代码编写第二阶段
baseline: 796b2708
---

# 认领补交材料上传与单文件限制修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈截图：工作台「我的申请」待补件记录选择 `03-需求分析报告.pdf` 后点击「补交材料」，顶部提示「材料或成果标识列表格式不正确」；用户补充「只能上传一个文件，一起修了」并附认领申请证明材料区截图，要求修复后合并到 develop 并部署
> **下游文档**：`apps/web/src/components/ClaimQueue.vue`、`apps/web/src/views/ClaimView.vue`、`apps/web/src/api/task.ts`、`docs/05-构件设计/ui/pages/05-认领申请页.md`、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

工作台「我的申请」展开待补件或已驳回申请后，在补充材料／提交申诉表单中选择一份 PDF 并提交；认领申请页第二步也通过拖放区或文件选择上传证明材料。此前我的申请表单渲染在申请记录 `v-for` 列表内，`ref="files"` 会被 Vue 收集为数组，提交时读不到所选文件而以空 `evidenceIds` 请求补件接口，被服务端以 422「材料或成果标识列表格式不正确」拒绝，材料也没有上传记录。用户同时要求上传入口只允许一个文件。

## 2. 提示词正文

```text
这个预期提交的格式pdf交不上去，要不检查一下？

修改完后合并到develop，并部署

还有，只能上传一个文件。一起修了
```

## 3. 边界与验证

- `ClaimQueue.vue`：补充材料与申诉表单移除位于 `v-for` 内的模板 ref 与 `multiple`，改为在文件输入 `change` 事件中仅记录首个文件；提交时先校验已选文件，再上传并把返回的材料引用随 `version` 一起提交；切换申请详情或卸载时清空待上传文件。
- `ClaimView.vue`：证明材料输入移除 `multiple`，选择与拖放都只保留首个文件（拖放回写只含首份文件的 `DataTransfer`），容量区改为「文件大小」并标注单个文件上限 5 MB、每次仅可上传 1 份证明材料，复核摘要改为按「份」展示。
- `task.ts`：`upload()` 在传入多于 1 份文件时直接拒绝「每次仅可上传一份证明材料」，单份上限 5 MB；保留同一文件对象失败重试复用已成功引用的规则。
- 测试：新增我的申请补交材料用例，模拟列表内选择文件并断言先上传 `claim-evidence`、再以 `{ version, evidenceIds }` 提交补件；上传用例覆盖多文件拒绝与单份重试复用；认领申请用例断言文件输入无 `multiple` 且确认摘要为「1 份」。
- 验证：`npm run typecheck`、前端 23 文件 348 项单测、`npm run build`、`npm run check:docs`；PR 合入 develop 后由合并提交重新构建并经 `publish-web.sh` 发布线上，公网复核补交材料成功与单文件限制。