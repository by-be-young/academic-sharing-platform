---
id: PRM-CODEGEN-006
category: codegen
purpose: 建立仅提供 ping 的 Java 后端启动工程
version: 1.0.0
model: 未提供精确模型标识
owner: 待指派
created: 2026-10-11
lastEvaluated: 2026-10-11
effectScore: 待人工评审
inputs: [services/AGENTS.md, services/README.md, docs/项目现状与开发导航.md]
outputs: [services/pom.xml, services/asp-core, Maven Wrapper, 任务与验证记录]
relatedSpec: 不适用；用户明确授权的非业务连通性骨架
notes: 不引入数据库、鉴权或业务模块；必须实际启动验证 HTTP，不能以编译代替连通性。
---

# 后端连通性骨架

> **版本** v1.0 | **日期** 2026-10-11 | **负责人** 待指派 | **评审状态** 待评审
> **上游依据**：用户本次请求、根 AGENTS、服务目录规范。
> **下游文档**：TASK-backend-001、AI 使用日志与交接。

## 实际任务提示词

帮我搭一下后端 能ping通就行 不涉及具体业务功能

同任务后续请求：使用电脑插件操作 PowerShell 进行测试，有 bug 则修复。
实际执行方式：读取 computer-use 技能后，其操作指南不允许自动操控终端 UI；
改用 PowerShell 执行通道验证现有 HTTP 服务、重新构建及 README 的 Wrapper 启动入口。
原计划保留当前运行实例并使用独立端口测试；实测发现旧实例锁住 target/server.log，
因此核对进程归属后停止旧实例，干净构建并恢复 8080 服务，日志改放 services/.run。
独立端口 18080 的 Wrapper 启动测试完成后停止，不留额外测试实例。

## 执行边界

- 共同工程基础，不计 A/B 独立成果；基线 dd343eae4500237fe05412dc3c061e077fa495b1。
- Java 21 + Spring Boot，建立 asp-core 启动模块及 Maven Wrapper。
- GET /ping 返回纯文本 pong；同时提供 /api/v1/ping 供现有前端代理连通性检查。
- 无数据库、缓存、消息队列、鉴权或业务规则；不创建业务空壳模块。
- 用户授权已覆盖基础搭建，业务 SPEC 不适用；接口仅为技术探针。
- 编译打包后启动 JAR，验证响应、状态码与未知路径，再执行文档与差异检查。
- 不切分支、提交或推送；实际结果同步任务卡、现状入口、评估与交接。

## 后续发布授权

用户随后要求“远端提交这个commit”，授权将本任务改动提交并推送。
按共同工程维护流程创建 integration/backend-bootstrap 分支，不直推 develop/master，不合并。
此前不提交/推送的约束仅描述前轮范围，本次以用户新增授权为准。
