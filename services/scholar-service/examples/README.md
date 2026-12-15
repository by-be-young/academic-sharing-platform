# 页面 05 和 08 响应样例

以下 JSON 为合成样例，使用同一组申请和材料标识。请求路径均从网关发起。

| 页面 | 操作 | HTTP | JSON |
| --- | --- | --- | --- |
| 05 | `POST /api/v1/claims` | 201 | [缺材料，等待补件](05-submit.json) |
| 05 | `POST /api/v1/claim-evidence` | 201 | [上传材料引用](05-upload.json) |
| 05 | `POST /api/v1/claim-evidence` | 413 | [材料单件超限](05-file-too-large.json) |
| 05 | `POST /api/v1/claims/5101/evidence` | 200 | [原单补件后待审核](05-supplement.json) |
| 05 | `GET /api/v1/claims/5101` | 200 | [本人申请及快照](05-detail.json) |
| 08 | `GET /api/v1/admin/claims` | 200 | [待审核队列](08-queue.json) |
| 08 | `GET /api/v1/admin/claims/5101` | 200 | [审核详情](08-detail.json) |
| 08 | `POST /api/v1/admin/claims/5101/review` | 200 | [审核通过](08-approved.json) |
| 08 | `POST /api/v1/admin/claims/5101/review` | 409 | [版本竞争，需刷新](08-version-conflict.json) |

上传、提交和补件请求均携带 `Idempotency-Key`。补件输入为当前 `version` 和最终 `evidenceIds`。审核批准输入携带当前 `version`、`decision: approve`、`reason` 及三个布尔勾选。驳回重提沿用提交操作，在新请求的 `previousApplicationId` 填旧申请标识。审核详情只返回前次申请标识，查看历史驳回理由时调用前次申请的审核详情。

新申请和上传成功的 `Location` 分别为 `/api/v1/claims/{id}` 与 `/api/v1/claim-evidence/{id}`。材料读取返回相应媒体类型的附件，并带 `Cache-Control: no-store`。所有 JSON 示例的 `traceId` 对应响应头 `X-Trace-Id`。
