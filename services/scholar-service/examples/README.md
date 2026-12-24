# 页面 03、05 和 08 响应样例

## 页面 03 门户维护

以下 JSON 为合成响应。页面从 `/scholars/10` 的维护按钮进入 `/profile/manage?scholar=10`，所有 API 请求通过网关。五项写操作携带 `Authorization`、`Idempotency-Key` 和 `X-Trace-Id`。修改门户、可见性与已有成果时提交当前对象 `version`，新增成果返回初始版本 1。

| operationId | 请求 | HTTP | 响应 |
| --- | --- | --- | --- |
| updateScholarPortal | `PATCH /api/v1/scholars/10` | 200 | [门户信息已保存](03-portal-updated.json) |
| createOutput | `POST /api/v1/scholars/10/outputs` | 201 | [成果已新增](03-output-created.json) |
| updateOutput | `PATCH /api/v1/scholars/10/outputs/501` | 200 | [成果已修改](03-output-updated.json) |
| unlinkScholarOutput | `DELETE /api/v1/scholars/10/outputs/501?version=2` | 200 | [关联已解除](03-output-unlinked.json) |
| setPortalVisibility | `PUT /api/v1/scholars/10/visibility` | 200 | [整体可见性已保存](03-visibility-updated.json) |
| getPortalCompleteness | `GET /api/v1/scholars/10/completeness` | 200 | [完善提示列表](03-completeness.json) |
| 五项写入及完善度 | 相同路径，使用他人账号或已撤销资格 | 403 | [无维护资格](03-forbidden.json) |
| 四项携带版本的写入 | 相同路径，提交旧版本 | 409 | [版本冲突](03-version-conflict.json) |

可见性请求示例为 `{"version":1797379200000001,"portalInformation":"restricted","claimEvidence":"authorized_only"}`。门户展示信息整体应用 `public/restricted`，认领材料整体采用 `authorized_only`。完善度返回 `missingItems`，页面将缺失字段跳到表单项，将成果项跳到成果详情。

| HTTP / code | 触发条件 |
| --- | --- |
| 400 / 40001 | 参数类型、日期精度、扩展类型不匹配、未知顶层字段或可见性值无效 |
| 401 / 40101 | 未登录或凭据失效 |
| 403 / 40301 | 本人有效门户资格或成果署名关联缺失 |
| 404 / 40401 | 门户或成果不存在 |
| 409 / 40901 | 对象版本、唯一键或引用约束冲突 |
| 409 / 40902 | 同主体、操作和幂等键对应不同载荷 |
| 409 / 40906 | 相同幂等键正在处理，响应携带 `Retry-After: 1` |
| 422 / 42201 | 研究领域或机构引用不存在 |
| 503 / 50301 | 数据库、认证依赖或私有回执密钥不可用 |

## 页面 05 与 08 认领和审核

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
