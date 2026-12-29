# 接口与事件契约

> **上游依据**：[项目架构](../docs/01-项目框架与架构设计.md)、[SPEC 索引](../specs/README.md)、[过渡阶段分工 T-01](../docs/00-课程要求/04-代码编写/01-过渡阶段分工安排.md#t-01-契约补齐与聚合)。
> **下游文档**：[接口设计说明书](../docs/05-构件设计/api/接口设计说明书.md)、[操作索引](接口设计草案目录.md)。
>
> **版本口径**：本 README 的 v1.4 是契约包文档版本；各分域与聚合 OpenAPI 文件的 `info.version` 为 1.0.0。引用当前“契约包 v1.4”指本 README，v1.2 保留为 2026-11-30 冻结版本，v1.3 保留为 C2-02 增量版本，v1.4 为 AUTH-REG-01 自助注册增量版本；“业务契约 v1.0”指 OpenAPI 文档版本，两者不互换。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-24 | 林绍宁 / 吴昌骏 | 建立六个业务分域、聚合与事件契约的统一入口 |
| v1.1 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 前置差异收口 |
| v1.2 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 审核通过：六分域、聚合与事件契约收口；确认 54 + 2 操作、69 Schema、16 通道可用于代码阶段 |
| v1.3 | 2026-12-17 | 雷俊杰 | C2-02 会话确认四项固定快照参数、预测快照标识与图 422 声明 |
| v1.4 | 2026-12-27 | 吴昌骏 / 吴昌骏 | AUTH-REG-01：认证新增 `register` 匿名自助注册操作，认证 4→5 操作、业务操作 54→55、操作请求示例 56→57、命名 Schema 69→70；OpenAPI `info.version` 沿用 1.0.0 |
| v1.5 | 2026-12-29 | 吴昌骏 / 吴昌骏 | 客户端口径与实现对齐：生成器未建立前，前端经 `apps/web/src/api/client.ts` 薄封装、类型在 `apps/web/src/api/contract.ts` 按契约维护；`packages/api-client/` 预留为生成落点 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-24 | 林绍宁 | 建立六个业务分域、聚合与事件契约的统一入口 |
| 2026-11-29 | 邹恒洲 | 前置差异收口：申请快照、治理依据、数据源缺项与日期精度 |
| 2026-11-30 | 吴昌骏 | 审核通过；确认契约聚合与分域一致，可用于代码阶段 |
| 2026-11-30 | 吴昌骏 | 增补契约包 v1.2 与 OpenAPI `info.version` 1.0.0 的层级说明，避免版本口径混用 |
| 2026-12-27 | 吴昌骏 | 按 AUTH-REG-01 开放匿名自助注册：新增 `POST /api/v1/auth/register` 与 `RegisterRequest`，`x-auth-policy.operations` 增加 `register`，登录描述改为账号与口令校验；不改变已有操作与令牌/刷新规则 |
| 2026-12-29 | 吴昌骏 | 按实际前端实现修正客户端口径：薄封装与契约类型手工维护，生成包预留；契约文件、操作数与 Schema 未变 |

## 1. 交付范围

OpenAPI 1.0.0 契约包含 55 个业务操作和 2 个 HTTP 连通性探针。聚合含 70 个命名 Schema、57 个操作请求示例；事件契约定义 16 个 channel。

| 分域 | 合同文件 | 操作数 |
| --- | --- | ---: |
| 认证 | [auth](openapi/auth.openapi.yaml) | 5 |
| 检索 | [search](openapi/search.openapi.yaml) | 3 |
| 学者门户与认领 | [scholar](openapi/scholar.openapi.yaml) | 23 |
| 成果 | [output](openapi/output.openapi.yaml) | 5 |
| 管理 | [admin](openapi/admin.openapi.yaml) | 12 |
| 统计 | [stats](openapi/stats.openapi.yaml) | 7 |
| 连通性 | [core](openapi/core.openapi.yaml) | 2 |

- [共享 Schema、错误响应与策略](openapi/common.openapi.yaml)。
- [OpenAPI 单文件 YAML](openapi/scholaris.openapi.yaml)、[聚合 JSON](openapi/bundle.openapi.json)、[认证 JSON](openapi/auth.openapi.json)。
- [AsyncAPI 领域事件](events/scholaris.asyncapi.yaml)。
- 原 历史版本分域 JSON 及共享 JSON Schema 用于追溯构件阶段方案。当前字段和示例维护在分域 YAML。

## 2. 契约约定

1. **单一事实源**：REST 接口与事件字段以本目录为权威定义，实现与契约不一致时以契约为准并回写契约。
2. **与契约保持一致**：前端统一经 `apps/web/src/api/client.ts` 薄封装访问网关，类型声明在 `apps/web/src/api/contract.ts` 按分域 OpenAPI 维护，禁止在组件中手写请求 URL；`apps/packages/api-client/` 预留给后续生成器，生成器接入前不宣称存在生成物。聚合 `scholaris.openapi.yaml`、`bundle.openapi.json` 和 `auth.openapi.json` 由 `scripts/build-api-bundle.mjs` 生成。
3. **变更流程**：修改契约 → 同步对应 SPEC 与 `apps/web/src/api/contract.ts` → 生成聚合 → 实现 → 运行契约检查与类型检查。
4. **版本**：接口前缀 `/api/v1`；破坏性变更升版本并保留旧版本至少一个迭代周期。
5. **事件信封**：统一为 `{ eventId, eventType, occurredAt, producer, traceId, version, payload }`，消费端按 `eventId` 幂等。

## 3. 生成和检查

在仓库根目录运行，Python 环境需安装 PyYAML 和 jsonschema。构建脚本默认调用 python，可通过 API_CONTRACT_PYTHON 指向当前环境的解释器。

```bash
node scripts/build-api-bundle.mjs
node scripts/build-api-bundle.mjs --check
python scripts/check-api-drafts.py
python scripts/check-api-decisions.py
```

修改分域或共享组件后重新生成聚合。两个检查脚本分别核对引用、Schema、示例及事件角色，以及权限、材料、分页、状态和幂等约束的边界样例。

## AUTH-REG-01 自助注册增量

2026-12-27 按用户决策开放匿名自助注册（SPEC-SEC-001 v1.1）：认证分域新增 `POST /api/v1/auth/register`（`operationId: register`，无需鉴权）与 `RegisterRequest`（用户名 3～64 位 `[A-Za-z0-9_.-]`，口令至少 12 字符且 UTF-8 不超过 72 字节）；成功 201 返回与登录相同的 `AuthSession` 并设置同款刷新 Cookie；错误 400 参数不合规、403 注册开关关闭、409 用户名已存在、429 限流。`common.openapi.yaml` 与 `auth.openapi.yaml` 的 `x-auth-policy.operations` 增加 `register`，注册账号默认零权限，管理权限仍由 `grantPermission` 授予。operationId 和既有路径保留，OpenAPI `info.version` 沿用 1.0.0；聚合与认证 JSON 由 `scripts/build-api-bundle.mjs` 生成。审核人吴昌骏（2026-12-27）。

## C2-02 固定分析快照增量

2026-12-17 雷俊杰在本次任务会话确认最小提案：四项操作新增可选 query snapshotId；FieldForecast 新增必填可空 snapshotId；指定快照继承原完整范围，缺失或显式条件冲突 400；路径和中心度补充公共 422 引用。operationId 和路径保留，OpenAPI info.version 沿用本包 1.0.0。聚合生成器显式按 UTF-8 解码 Python 标准输入，避免 Windows 系统编码损坏中文。独立非作者复核随 PR 执行，具体调用与集成边界见 [统计服务](../services/stats-service/README.md)。

## 前置差异收口

ClaimRequest / ClaimDetail 增加申请快照字段；GovernanceItem 增加 evidence；SourceRegistration 的 null 与数据库缺项一一对应；类型专属日期为日精度。操作数量保持 54 + 2，治理执行保持 previewId/version。生成物由 build-api-bundle.mjs 生成，审核人吴昌骏（2026-11-30）。
