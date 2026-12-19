# 页面 03、05 和 08 响应样例

以下 JSON 为合成样例，使用同一组申请和材料标识。请求路径均从网关发起。

## 页面 03 门户维护

页面 03 的门户维护与成果管理请求均携带 `Idempotency-Key` 和服务端签发的认证令牌；成功响应的 `traceId` 对应响应头 `X-Trace-Id`。

| 页面 | 操作 | HTTP | JSON |
| --- | --- | --- | --- |
| 03 | `PATCH /api/v1/scholars/10` | 200 | [更新门户资料回执](03-portal-update.json) |
| 03 | `PUT /api/v1/scholars/10/visibility` | 200 | [设置两类对象可见性回执](03-portal-visibility.json) |
| 03 | `POST /api/v1/scholars/10/outputs` | 201 | [新增成果回执](03-output-create.json) |
| 03 | `PATCH /api/v1/scholars/10/outputs/9101` | 200 | [修改成果回执](03-output-update.json) |
| 03 | `DELETE /api/v1/scholars/10/outputs/9101` | 200 | [解除成果关联回执](03-output-unlink.json) |
| 03 | `GET /api/v1/scholars/10/completeness` | 200 | [完善度缺失项](03-completeness.json) |
| 03 | 旧版本提交门户或成果 | 409 | [版本冲突](03-version-conflict.json) |
| 03 | 同一幂等键提交不同载荷 | 409 | [幂等载荷冲突](03-idempotent-conflict.json) |
| 03 | 非本人或没有对象维护授权 | 403 | [越权](03-forbidden.json) |

新增成果成功的 `Location` 为 `/api/v1/outputs/{id}`。版本冲突返回 `40901`，同一幂等键的请求仍在处理时返回 `40906` 并携带 `Retry-After`。成功请求的幂等记录与业务写入在同一事务提交，完成后 24 小时内相同载荷重放首次响应。

门户完善度只返回 `missingItems`，每项包含 `kind`、`field`、`targetId`，页面据此列举并跳转到对应字段或成果；不返回排名、评分或质量结论。可见性只维护 `portalInformation` 与 `claimEvidence` 两类对象整体，不提供字段级开关。

### 页面 03 错误码

| HTTP | code | 场景 | 样例 |
| --- | --- | --- | --- |
| 400 | 40001 | 缺少 `Idempotency-Key`、字段格式或取值不合法、未提交可更新字段 | — |
| 401 | 40101 | 未登录或身份校验未通过 | — |
| 403 | 40301 | 非本人、没有有效门户维护授权，或成果不属于该门户 | [03-forbidden.json](03-forbidden.json) |
| 404 | 40401 | 学者或成果不存在 | — |
| 409 | 40901 | 门户或成果版本落后，需要重新读取后提交 | [03-version-conflict.json](03-version-conflict.json) |
| 409 | 40902 | 同一幂等键携带了不同请求载荷 | [03-idempotent-conflict.json](03-idempotent-conflict.json) |
| 409 | 40906 | 同一幂等键的请求仍在处理，按 `Retry-After` 重试 | — |
| 422 | 42201 | 研究领域代码或机构引用无效 | — |
| 429 | 42901 | 认证或对象服务限流 | — |
| 503 | 50301 | 门户写操作、身份回查或幂等数据存储暂不可用 | — |

## 页面 05 和 08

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
