---
id: PRM-CODEGEN-012
category: codegen
purpose: "对齐 B 组 search-service 合入后的依赖残余：产物名与统一响应/追踪基线"
version: "1.0.0"
model: "未提供精确模型标识"
owner: 刘正阳
created: "2026-12-07"
lastEvaluated: "2026-12-07"
effectScore: 3
inputs: ["services/pom.xml", "services/commons/src/main/java/com/asp/commons/web/ApiResponse.java", "services/commons/src/main/java/com/asp/commons/web/HttpBaseline.java", "contracts/openapi/search.openapi.yaml", "services/search-service/Dockerfile"]
outputs: ["services/search-service/pom.xml", "services/search-service/src/main/java/com/asp/search/web/SearchController.java", "services/search-service/src/test/java/com/asp/search/web/SearchControllerTest.java", "services/search-service/README.md", "services/search-service/docs/样本查询与结果.md"]
relatedSpec: "SPEC-SRCH-001"
notes: "只修依赖对接，不改检索语义、排序、分面与索引映射；审核人留 TODO。"
taskId: "C1-06（前置修复）"
group: "B"
stage: "代码编写第一阶段"
baseline: "a9c8057"
---

> 当前审核人：吕海齐（待复核）。历史提示词原文见下。

# B 组检索服务依赖残余修复

B 组 C1-01～05 成果合入 `group-b/stage-code` 后，检索域仍有两处与 C1-01 基线不对接：模块 `artifactId` 为 `asp-search-service`，产物名与 `Dockerfile` 中 `COPY search-service/target/search-service-0.1.0-SNAPSHOT.jar` 不一致，容器构建会失败；`SearchController` 自行生成 `trace-<uuid>`，不读取网关透传的 `X-Trace-Id`，错误体也缺少统一信封的 `details` 字段。

修复范围限定为：把模块产物名改回 `search-service`，与其余六个模块和 `Dockerfile` 对齐；检索接口改用 `HttpBaseline.traceId(request)` 与 `ApiResponse` 信封，成功与 400 响应都沿用同一套外层结构。检索语义、排序、分页、分面、别名与投影逻辑不改；真实 ES 与 MySQL 仍为既有缺口，不在本次修复范围。

验证要求：`mvnw -pl search-service -am verify` 通过；新增「沿用 X-Trace-Id」与「400 含 details」用例；本机起 scholar/search/gateway 三进程，用带 `X-Trace-Id` 的请求验证响应头与响应体一致。审核人保留 TODO，由非作者复核。
