---
id: PRM-CODEGEN-010
category: codegen
purpose: "实现 B 组 C1-01 工程骨架并验证本地最小链路"
version: "1.0.0"
model: "未提供精确模型标识"
owner: 邹恒洲
created: "2026-12-02"
inputs: ["docs/00-课程要求/04-代码编写/02-代码编写第一阶段分工安排.md", "contracts/openapi/scholaris.openapi.yaml", "infra/compose/docker-compose.dev.yml"]
outputs: ["services/pom.xml", "services/README.md", "scripts/check-c1-01.mjs"]
relatedSpec: "冻结 OpenAPI 的探针与统一错误格式"
lastEvaluated: "2026-12-02"
effectScore: 3
notes: "依据 Maven 构建和联调结果评分，见效果评估记录。"
taskId: "C1-01"
group: "B"
stage: "代码编写第一阶段"
baseline: "88c622a"
---

> 当前审核人：吕海齐（待复核）。历史提示词原文见下。

# B 组工程骨架与本地启动

从最新 develop 和现有父 POM 开始，保留 asp-core 技术探针，新增七个可独立启动的服务及健康检查。用固定服务路由把 Web 的 API 请求转发到对应服务，统一错误信封和 traceId。按冻结契约保留文本探针能力，验证时请求 JSON 响应。复用 Compose 的五个核心容器，从 scholar-service 实际验证 MySQL 和 Elasticsearch。配置使用 ASP_ 环境变量和本地示例值，保持冻结业务契约和 DDL。交付可复现命令、最小链路脚本和实测结果，审核人留 TODO。
