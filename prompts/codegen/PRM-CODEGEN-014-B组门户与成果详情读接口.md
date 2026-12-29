---
id: PRM-CODEGEN-014
category: codegen
purpose: "实现 B 组 C1-06 门户与四类成果详情读接口，含对象权限与局部失败"
version: "1.0.0"
model: "按工具类别记录模型标识"
owner: 刘正阳
created: "2026-12-07"
lastEvaluated: "2026-12-07"
effectScore: 3
inputs: ["contracts/openapi/scholar.openapi.yaml", "contracts/openapi/output.openapi.yaml", "contracts/openapi/common.openapi.yaml", "specs/portal/SPEC-PORT-001-门户认领与审核流程.md", "infra/db/migration/V1__baseline.sql", "services/commons/src/main/java/com/asp/commons/security"]
outputs: ["services/scholar-service/src/main/java/com/asp/scholar", "services/output-service/src/main/java/com/asp/output", "services/commons/src/main/java/com/asp/commons/web/ApiException.java", "services/commons/src/main/java/com/asp/commons/web/ApiExceptionHandler.java", "scripts/check-c1-06.mjs", "services/output-service/docs/sample-data.sql"]
relatedSpec: "SPEC-PORT-001"
notes: "只读接口；不改契约、DDL 与检索/ETL 行为；版本号与完整度口径按 GAP 标注。"
taskId: "C1-06"
group: "B"
stage: "代码编写第一阶段"
baseline: "a9c8057"
---

# B 组门户与成果详情读接口

在 `group-b/stage-code`（`a9c8057`）基础上实现两条只读链路：`GET /api/v1/scholars/{id}` 学者门户与 `GET /api/v1/outputs/{id}` 四类成果详情，另加 `/related` 相关成果与 `/source-completeness` 来源完整度。数据来自 MySQL 基线表与本域前缀表，只读不写；不跨服务读表，不引入第二套响应格式。

门户按板块独立降级：研究领域与成果计数各自读数，任一板块失败只把该板块置 `unavailable` 且值为 `null`，基础档案仍返回 200；超过新鲜度阈值（`asp.portal.stale-after`，默认 7 天）标记 `stale` 并保留旧值与旧时间。成果详情按 `out_output.output_type` 判别取扩展表，缺失字段返回 `null`、日期未知返回 `precision=unknown`，专利/项目的专属 DATE 只接受 `day` 精度，不补齐月日。

对象权限：公开成果任何人可读；非公开成果仅署名学者、`data:govern`、`claim:review` 可读，其他情况返回 403，不返回内容也不说明维护信息；不存在返回 404，与 403 可区分。维护类字段（`snapshot_key`、审核与授权记录、审计前后值）不进入任何读响应。

验证要求：`mvnw -pl scholar-service,output-service -am verify` 通过；`node scripts/check-c1-06.mjs` 在真实 MySQL 样本上通过；样例覆盖页面 03/04 可直接消费的外形。审核人结论由人工填写，本提示词只记录实现范围与方法。
