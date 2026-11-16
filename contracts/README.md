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

## B组接口设计草案（2026-11-12）

当前个人分支新增五个服务的核心HTTP契约，尚待审核与协作对齐。上方“计划清单”的YAML文件仍为规划名称；本轮采用课程允许的JSON格式，以下是实际草案入口，不并存同义YAML。旧ping探针保持原样，不纳入业务聚合。

| 服务 | 契约 | 状态 |
| --- | --- | --- |
| 检索 | [search.openapi.json](./openapi/search.openapi.json) | 核心草案，3项操作 |
| 门户与认领 | [scholar.openapi.json](./openapi/scholar.openapi.json) | 核心草案，9项操作；含门户分页、审核详情 |
| 成果 | [output.openapi.json](./openapi/output.openapi.json) | 详情与纠错受理草案，2项操作；类型扩展待补 |
| 采集管理 | [admin.openapi.json](./openapi/admin.openapi.json) | 核心草案，5项操作 |
| 统计 | [stats.openapi.json](./openapi/stats.openapi.json) | 基础查询草案，4项操作；创新与部分指标待补 |
| 共享DTO | [api-common.schema.json](./schemas/api-common.schema.json) | 唯一字段来源，技术映射待审核 |
| 聚合导入 | [bundle.openapi.json](./openapi/bundle.openapi.json) | 生成文件，勿手改；Swagger导入待验证 |

说明与缺口见[B组接口设计说明书](../docs/05-构件设计/api/B组-接口设计说明书.md)。受保护接口的逻辑权限须在服务端执行，OpenAPI声明不代表鉴权已实现。认证、材料上传、门户维护、治理、创新扩展和内部事件仍需接续。

构建：`node scripts/build-api-bundle.mjs`；一致性检查：`node scripts/build-api-bundle.mjs --check`；有限静态检查：`node scripts/check-api-draft.mjs --self-test`。不宣称已有完整标准校验或业务验收。

详情字段接续：GET /outputs/{id}现使用OutputDetail与四类details，并带公开来源和日期精度；列表摘要不变。68个共享Schema、182个请求/响应示例的有限检查通过。字段映射来源及剩余限制见[数据库对接记录](../docs/05-构件设计/api/B组-数据库字段对接记录.md)。技术草案尚待集中复核。
