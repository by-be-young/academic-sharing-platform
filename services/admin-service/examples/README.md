# 页面 07、09、10 响应样例

## C2-07 治理命令联调

[09 预览](./c2-07/09-preview.json)、[09 执行](./c2-07/09-execute.json)、[10 审计](./c2-07/10-audit.json) 使用 GovernanceFlowTest 的应用层返回值，按 HTTP 响应结构封装。SQLite 合成成果 10 合并至 11，执行与审计使用相同 auditId。固定测试时钟与实际运行时间独立。

## C1-09 隔离样例

以下文件来自 `AdminHttpTest.page07_09_10ResponsesAndErrors` 的实际响应，使用合成身份、对象和固定时钟；生成目录为模块 `target/page-examples/`。本阶段负责人雷俊杰，审核人吴昌骏。

| 文件 | 页面 / 操作 | 范围 |
| --- | --- | --- |
| [07-create.json](./07-create.json) | 07 / createCollectionTask | 202 的响应体；Location 等于 data.statusUrl，Retry-After=5；未知总量为 null |
| [09-preview.json](./09-preview.json) | 09 / previewGovernance | 测试影响提供者的预览；不会修改业务事实 |
| [09-execute.json](./09-execute.json) | 09 / executeGovernance | 隔离骨架的执行回执，auditId 可回查；非生产成果变更证据 |
| [10-audit.json](./10-audit.json) | 10 / listAuditEvents | 前后值、traceId、操作人、UTC、结果；password/nested/email 均已脱敏 |
| [synthetic-state.json](./synthetic-state.json) | 离线启动种子 | 合成来源和治理项；只授予 synthetic-admin 本地对象作用域 |

验证：仓库根执行 `python -m pytest tests/collector/test_admin_contract_examples.py -q`；按冻结 OpenAPI 对响应信封及字段进行 JSON Schema 校验。180 天保留由查询边界执行，契约没有 retentionDays 响应字段，因此样例不增加此字段。

| 版本 | 日期 | 修改人 | 说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-12-07 | 吴昌骏 | 登记合成响应、生成命令与校验入口；已提交评审 |
| v1.1 | 2026-12-07 | 雷俊杰 / 吴昌骏 | 按补充说明中指令更正当前负责人和审核人；响应内容未变，已提交评审 |
| v1.2 | 2026-12-07 | 雷俊杰 / 吴昌骏 | 负责人确认完成本次检查并授权提交推送；留痕评审已通过，审核人登记为吴昌骏，复核结论按团队 PR 记录 |
