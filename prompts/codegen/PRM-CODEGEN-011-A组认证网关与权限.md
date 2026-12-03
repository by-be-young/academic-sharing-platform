---
id: PRM-CODEGEN-011
category: codegen
purpose: "完成 A 组 C1-02 认证、网关与权限骨架"
version: "1.0.0"
model: "Codex（具体版本未提供）"
owner: 林绍宁
created: "2026-12-02"
lastEvaluated: "2026-12-03"
effectScore: 3
inputs: ["A 组 C1-01 骨架", "SPEC-SEC-001", "认证 OpenAPI", "数据库基线"]
outputs: ["认证与网关实现", "自动化验收证据", "交接记录"]
relatedSpec: "SPEC-SEC-001"
notes: "首次产出经独立 Agent 评为 3/5。审计权限、服务侧授权及接口示例已补齐，修订版另经复核。首次评分待林绍宁确认。"
taskId: C1-02
group: A
stage: 代码编写第一阶段
baseline: 85eaa17
---

# A 组认证、网关与权限骨架

> **审核人** TODO · **提示词效果评审** 林绍宁

基于 A 组 C1-01，实现登录、刷新、退出、当前身份、JWT 校验和四类权限码。刷新使用轮换 Cookie 并检测旧令牌重用。网关清理外部身份头，服务端检查有效角色、会话撤销与对象权限。沿用已冻结契约与 DDL，验证认证失败、过期、重用、伪造身份与越权。提供 1～2 份可共享的验证证据。交付审核人留 TODO，提示词效果由林绍宁填写。

## 复用校验清单

本节根据首次评估补写。

- 逐项对照冻结的 [管理接口](../../contracts/openapi/admin.openapi.yaml) 和 [门户接口](../../contracts/openapi/scholar.openapi.yaml) 中的 `x-required-permission`，检查每条受保护路由，并验证权限允许和拒绝。
- 独立验证网关身份传递和服务侧授权。直接向测试服务发请求，验证拦截器对身份、角色、撤权和对象归属的处理。
- 交接时附上 [认证契约](../../contracts/openapi/auth.openapi.yaml) 四项操作的联调示例，说明请求头、成功响应和会话变化。
