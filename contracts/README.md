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
本轮已建立24个核心业务HTTP操作及共享模型的设计草案，见[草案目录](./接口设计草案目录.md)与[接口设计说明书](../docs/05-构件设计/api/接口设计说明书.md)。全部新增契约为`0.1.0-draft`，TODO:待接口负责人与前后端人工评审；仅用于设计，不作为已发布客户端/实现依据。业务行为未因草案而变更；具体技术待决项见说明书D-01～D-07。

| 契约文件 | 对应服务 | 状态 |
| --- | --- | --- |
| `openapi/auth.openapi.yaml` | auth-service | 待编写 |
| [scholar.openapi.yaml](./openapi/scholar.openapi.yaml) | scholar-service | 核心11操作设计草案，含私有材料；TODO:待评审 |
| [output.openapi.yaml](./openapi/output.openapi.yaml) | output-service | 详情/纠错2操作设计草案，完整维护待补；TODO:待评审 |
| [search.openapi.yaml](./openapi/search.openapi.yaml) | search-service | 检索/联想3操作设计草案；TODO:待评审 |
| [stats.openapi.yaml](./openapi/stats.openapi.yaml) | stats-service | 基础统计4操作设计草案，图/榜单边界待补；TODO:待评审 |
| [admin.openapi.yaml](./openapi/admin.openapi.yaml) | admin-service | 采集任务4操作设计草案；TODO:待评审 |
| [common.openapi.yaml](./openapi/common.openapi.yaml) | 共享模型 | JSON Schema及错误响应草案，无业务路径；TODO:待评审 |
| `events/collection.task.asyncapi.yaml` | collector ↔ admin | 待编写 |
| `events/output.ingested.asyncapi.yaml` | etl → search/stats/scholar | 待编写 |
| `events/claim.asyncapi.yaml` | scholar ↔ admin/output | 待编写 |

## 草案静态检查

在仓库根执行`python scripts/check-api-drafts.py`，需要PyYAML与jsonschema。检查本地引用、operationId、路径参数、Schema、已有示例及默认值；**不等同完整OpenAPI 3.1验证或真实接口测试**。本轮未生成聚合文件、客户端或服务端桩；正式发布前补齐全量验证与生成验证。
