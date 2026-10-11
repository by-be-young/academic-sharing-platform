# contracts/ — 跨端、跨服务契约（契约优先）

接口与事件契约先于实现存在；前后端、服务之间、数据面与业务面全部通过本目录解耦。

| 目录 | 内容 | 规范 |
| --- | --- | --- |
| `openapi/` | OpenAPI 3.1 接口定义，按服务一文件 + 聚合文件 | 文件命名 `<service>.openapi.yaml`；`bundle.openapi.yaml` 为聚合产物 |
| `events/` | 领域事件契约（AsyncAPI 3.0） | 文件名 `<域>.<动作>.asyncapi.yaml` |
| `schemas/` | 共享 JSON Schema（DTO / 快照格式） | 被 OpenAPI 与 AsyncAPI `$ref` 复用 |

## 约定

1. **单一事实源**：REST 接口的权威定义在本目录，代码中的 Controller 必须与其一致（CI 用契约测试校验）；
2. **生成而非手写**：前端 API 客户端由 `openapi/` 生成到 `apps/packages/api-client/`，禁止手写请求；
3. **变更流程**：修改契约 → 同步更新对应 SPEC → 生成客户端/服务端桩 → 实现 → 契约测试通过；
4. **版本**：接口前缀 `/api/v1`；破坏性变更必须升版本并保留旧版本至少一个迭代周期；
5. **事件信封**：统一为 `{ eventId, eventType, occurredAt, producer, traceId, version, payload }`，消费端按 `eventId` 幂等。

## 计划清单

已实现的非业务连通性探针见 [core.openapi.yaml](./openapi/core.openapi.yaml)，仅确认 HTTP 服务可达。
以下业务契约仍待编写与负责人评审。

| 契约文件 | 对应服务 | 状态 |
| --- | --- | --- |
| `openapi/auth.openapi.yaml` | auth-service | 待编写 |
| `openapi/scholar.openapi.yaml` | scholar-service | 待编写 |
| `openapi/output.openapi.yaml` | output-service | 待编写 |
| `openapi/search.openapi.yaml` | search-service | 待编写 |
| `openapi/stats.openapi.yaml` | stats-service | 待编写 |
| `openapi/admin.openapi.yaml` | admin-service | 待编写 |
| `events/collection.task.asyncapi.yaml` | collector ↔ admin | 待编写 |
| `events/output.ingested.asyncapi.yaml` | etl → search/stats/scholar | 待编写 |
| `events/claim.asyncapi.yaml` | scholar ↔ admin/output | 待编写 |
