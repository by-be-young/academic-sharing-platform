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
本轮已建立24个核心业务HTTP操作及共享模型的设计草案，见[草案目录](./接口设计草案目录.md)与[接口设计说明书](../docs/05-构件设计/api/接口设计说明书.md)。六份草案已升为`0.2.0-draft`：2026-11-14用户采用D-01～D-06、暂缓D-07，相关SPEC及架构已同步。接口负责人确认、整稿及非作者复核TODO:待进行；未发布客户端/实现，完整一期仍不齐。具体决定见说明书§9。

| 契约文件 | 对应服务 | 状态 |
| --- | --- | --- |
| `openapi/auth.openapi.yaml` | auth-service | 待编写 |
| [scholar.openapi.yaml](./openapi/scholar.openapi.yaml) | scholar-service | 核心11操作设计草案，含私有材料；TODO:待评审 |
| [output.openapi.yaml](./openapi/output.openapi.yaml) | output-service | 详情/纠错2操作设计草案，完整维护待补；TODO:待评审 |
| [search.openapi.yaml](./openapi/search.openapi.yaml) | search-service | 检索/联想3操作设计草案；TODO:待评审 |
| [stats.openapi.yaml](./openapi/stats.openapi.yaml) | stats-service | 基础统计4操作设计草案，图/榜单边界已按D-06同步；TODO:待评审 |
| [admin.openapi.yaml](./openapi/admin.openapi.yaml) | admin-service | 采集任务4操作设计草案；TODO:待评审 |
| [common.openapi.yaml](./openapi/common.openapi.yaml) | 共享模型 | JSON Schema及错误响应草案，无业务路径；TODO:待评审 |
| `events/collection.task.asyncapi.yaml` | collector ↔ admin | 待编写 |
| `events/output.ingested.asyncapi.yaml` | etl → search/stats/scholar | 待编写 |
| `events/claim.asyncapi.yaml` | scholar ↔ admin/output | 待编写 |

## 草案静态检查

在仓库根执行`python scripts/check-api-drafts.py`，需要PyYAML与jsonschema。检查本地引用、operationId、路径参数、Schema、已有示例及默认值；**不等同完整OpenAPI 3.1验证或真实接口测试**。2026-11-17 已补单文件聚合与 `openapi-spec-validator` 结构校验（见下节）；客户端或服务端桩仍未生成，正式发布前补齐生成验证。
另执行`python scripts/check-api-decisions.py`检查已采纳规则的60项Schema/必填头正反边界；该检查同样不代替业务运行验收。

## 2026-11-17 合并与校验

构件设计阶段合并后，新增单文件聚合 [scholaris.openapi.yaml](./openapi/scholaris.openapi.yaml)，由 6 份业务 YAML 与 `common.openapi.yaml` 内联 `$ref` 生成：25 个 path、26 个操作（24 个业务操作＋2 个 `ping`）、36 个 Schema、12 个响应。生成脚本不写入仓库，聚合文件可重复生成；提交包副本为 `docs/05-构件设计/提交材料/07-OpenAPI文档.yaml`。

校验结果：

| 检查 | 命令/工具 | 结果 |
| --- | --- | --- |
| 单文件 YAML 解析 | PyYAML | 25 path/26 操作，通过 |
| OpenAPI 3.1 结构校验 | `openapi-spec-validator` | 通过（`validate()` 无错误） |
| 分域文件解析 | 7 份 YAML | 26 个操作，通过 |
| 路径与说明书一致 | 人工对照接口说明书 §4 | 一致；B 独有 `GET /admin/collection/sources` 未并入，待接口负责人决定 |

限制：校验只证明文档结构合法与引用可解析，不代表鉴权、业务联调、性能或真实接口测试已完成；`bundle.openapi.yaml` 聚合文件仍未建立。

## 2026-11-14 修订记录

雷俊杰（编制人，Codex辅助）按本会话用户决定同步契约与索引；确认人实名TODO:待确认；整稿及非作者复核TODO:待进行。

## B 组 JSON 草案（对照，2026-11-12）

B 组另建立一套 JSON 草案，23 项操作、共享 Schema 与聚合文件；按课程 `07-OpenAPI 文档-团队名.yaml` 要求，**终稿以本目录 YAML 为准，JSON 草案保留作对照与校验来源**，不再两套并行维护。

| 服务 | 契约 | 状态 |
| --- | --- | --- |
| 检索 | [search.openapi.json](./openapi/search.openapi.json) | 核心草案，3 项操作 |
| 门户与认领 | [scholar.openapi.json](./openapi/scholar.openapi.json) | 核心草案，9 项操作；含门户分页、审核详情 |
| 成果 | [output.openapi.json](./openapi/output.openapi.json) | 详情与纠错受理草案，2 项操作；类型扩展待补 |
| 采集管理 | [admin.openapi.json](./openapi/admin.openapi.json) | 核心草案，5 项操作 |
| 统计 | [stats.openapi.json](./openapi/stats.openapi.json) | 基础查询草案，4 项操作；创新与部分指标待补 |
| 共享 DTO | [api-common.schema.json](./schemas/api-common.schema.json) | 字段对照来源，技术映射待审核 |
| 聚合导入 | [bundle.openapi.json](./openapi/bundle.openapi.json) | 生成文件，勿手改；Swagger 导入待验证 |

说明与缺口见[B组接口设计说明书](../docs/05-构件设计/api/B组-接口设计说明书.md)。受保护接口的逻辑权限须在服务端执行，OpenAPI 声明不代表鉴权已实现。认证、材料上传、门户维护、治理、创新扩展和内部事件仍需接续。

构建：`node scripts/build-api-bundle.mjs`；一致性检查：`node scripts/build-api-bundle.mjs --check`；有限静态检查：`node scripts/check-api-draft.mjs --self-test`。不宣称已有完整标准校验或业务验收。

详情字段接续：`GET /outputs/{id}` 现使用 OutputDetail 与四类 details，并带公开来源和日期精度；68 个共享 Schema、182 个请求/响应示例的有限检查通过。字段映射来源及剩余限制见[数据库对接记录](../docs/05-构件设计/api/B组-数据库字段对接记录.md)。
