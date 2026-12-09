# scholar-service · 认领申请与审核闭环（C1-08）

| 项 | 内容 |
| --- | --- |
| 版本 | v0.1 |
| 日期 | 2026-12-09 |
| 编制人 | 吴文轩 |
| **审核人** | **TODO**（按过渡阶段分工安排第 4 条，由组长统一填写） |
| 对应任务 | C1-08 认领申请、材料与审核闭环 |
| 契约 | `contracts/openapi/scholar.openapi.yaml`（submitClaim / uploadClaimEvidence / reviewClaim / supplementClaimEvidence） |
| 规范 | `specs/portal/SPEC-PORT-001-门户认领与审核流程.md` |

## 1. 已实现

| 能力 | 实现 | 说明 |
| --- | --- | --- |
| 申请快照 | `ClaimService.submit` | 生成 `Claim` 快照；同账号同 `Idempotency-Key` 重放返回原申请 |
| 业务重复合并 | 同上 | 未终结的重复申请返回已有申请（200），不新建 |
| 材料上传 | `EvidenceService.upload` | 按**魔数**判定 PDF/JPG/PNG；单件 ≤ 5,000,000 字节 |
| 字节边界 | 同上 + `bindAll` | 单件超限 41301；绑定同一申请总量 ≤ 20,000,000 字节，超限 41301 |
| 补件 | `ClaimService.supplement` | 仅 `pending_conditions` 可补，补齐后回 `pending_review` |
| 三项审核 | `ClaimReview` | `checkClear/checkValid/checkConsistent` 全为 true 才允许批准 |
| 自审回避 | `ClaimService.review` | 申请人 = 审核人 → 403 / 40301 |
| 资格唯一 | `GrantRegistry.grant` | 一个账号至多一个有效资格；并发竞争只有一个成功 |
| 驳回重提 | `submit(previousApplicationId)` | 前序必须为 `rejected`；驳回必须给理由 |
| 超期 | `expireStale` | `pending_conditions` 超过 7 天转 `expired` |
| 日志脱敏 | `Redactor` | 邮箱、`Bearer` 令牌、长数字串脱敏；事件日志只含 id/动作/状态 |
| 受控存储适配器 | `ObjectStorage` / `LocalObjectStorage` | 材料落私有目录，对外只给 `local://<uuid>` 引用；拒绝外部伪造引用（防路径穿越） |
| 审核队列 | `GET /api/v1/admin/claims` | 按状态过滤 + 分页，页面 08 直接可用 |

## 2. 状态机

```
submitted → verifying → pending_review → approved
                     ↘ pending_conditions →（补件）→ pending_review
                                          ↘（7 天）→ expired
pending_review → rejected →（新建申请，previousApplicationId 关联）
```

对外状态一律小写（`pending_review` 等），与契约一致。

## 3. 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/v1/claims` | 提交申请（需 `Idempotency-Key`） |
| GET | `/api/v1/claims/{id}` | 查询申请（仅申请人） |
| GET | `/api/v1/claims/mine` | 我的申请 |
| POST | `/api/v1/claims/{id}/evidence` | 补件 |
| POST | `/api/v1/claim-evidence` | 上传材料（multipart） |
| GET | `/api/v1/admin/claims?status=&page=&size=` | 审核队列（页面 08） |
| POST | `/api/v1/admin/claims/{id}/review` | 人工审核 |

**认证**：演示态用 `X-Account-Id` 请求头代表认证主体；生产环境由网关注入的令牌主体取代，代码中未硬编码任何账号。

## 4. 验证

```powershell
cd services
.\mvnw.cmd -B -ntp -pl scholar-service test
.\mvnw.cmd -B -ntp verify
```

结果：**20 个用例全绿**，`verify` BUILD SUCCESS。实机样例见 [`docs/页面05-08响应样例.md`](docs/页面05-08响应样例.md)。

## 5. 未实现 / 待接续

| 项 | 说明 |
| --- | --- |
| 持久化 | 申请/资格/材料元数据仍为内存实现；接 MySQL 时把 `ClaimService`/`GrantRegistry` 换成仓储接口 |
| OBS 落盘 | `LocalObjectStorage` 落本机私有目录；接云 OBS 时实现同一 `ObjectStorage` 接口即可，调用方无需改动 |
| 认证与权限码 | `claim:review` 等权限校验由网关/认证服务负责，本服务只做领域校验 |
| 列表的检索条件 | 队列列表支持状态过滤与分页；关键词、时间范围等过滤未做 |
| 申诉 | `requestClaimAppeal` 契约已定义，本期未实现 |
