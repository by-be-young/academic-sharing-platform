---
id: PRM-CODEGEN-010
category: codegen
purpose: "C1-01 A 组服务骨架、网关和本地连通验收"
version: "1.0.0"
model: "Codex（GPT-6，具体版本未提供）"
owner: 吴昌骏
created: "2026-12-02"
lastEvaluated: "2026-12-02"
effectScore: 4
inputs: ["C1-01 第一阶段分工", "services/pom.xml", "contracts/openapi/core.openapi.yaml", "contracts/openapi/common.openapi.yaml", "infra/compose/docker-compose.dev.yml"]
outputs: ["services/", "apps/web/vite.config.ts", "本地冒烟检查及交接记录"]
relatedSpec: "架构设计 §5.3；冻结 OpenAPI core、common 与六分域契约"
notes: "保留旧探针表示；经真实 Web 代理校验追踪和存储就绪；独立检查 HTTP 错误和降级。"
taskId: C1-01
group: A
stage: 代码编写第一阶段
baseline: 88c622a
---

# A 组后端工程骨架与本地启动

> **版本** v1.0 · **日期** 2026-12-02 · **登记人** 吴昌骏 · **审核人** TODO · **评审状态** 待人工评审

## 实际任务提示词

```text
/goal 建立可启动的后端模块骨架、网关路由、统一错误响应与本地 Compose 健康检查，打通 Web→网关→服务→MySQL/ES 的最小请求链。
goal:services 父 POM 与七个最小模块；网关路由、统一错误响应、traceId 透传；services/README.md 启动说明；Web→网关→scholar-service 最小请求脚本或测试。
完成验收：1) gateway/auth-service/scholar-service 的 Maven verify 通过；2) GET /api/v1/ping 返回 200、traceId 和统一响应结构；3) 五个核心容器健康，服务能连 MySQL 与 ES；4) 启动说明按实际命令可复现。
参考任务docs/00-课程要求/04-代码编写/02-代码编写第一阶段分工安排.md C1-01任务 A组
```

## 实施边界

沿用父 POM 和 Compose 基线，保留已有 `asp-core` 探针，按冻结契约使用域路由和错误字段。验收区分 HTTP 连通性与真实存储检查，记录实际结果。保留真实人员确认与复核记录。

## 用户后续指令

```text
现在重新跑一趟测试 测试成功的结果进行截图
不用整理 直接给出原始截图
填写相关文档。填完指出你的修改。最后commit本次所有变动。
```

## 验证回填

在网关、下游和容器错误派发各层检查追踪头是否重复。编排健康通过后，用真实应用账号和 Elasticsearch 查询探测服务依赖，并从 Web 验证路由。
