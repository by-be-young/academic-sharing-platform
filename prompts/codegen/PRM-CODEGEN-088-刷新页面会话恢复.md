---
id: PRM-CODEGEN-088
category: codegen
purpose: 修复刷新页面后登录状态消失：后端下发前端可读的 csrf_token 双提交 Cookie，前端启动时用刷新 Cookie 恢复会话，并同步契约与规范口径
version: 1.0.0
owner: 吴昌骏
model: 未提供
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [contracts/openapi/auth.openapi.yaml, contracts/openapi/common.openapi.yaml, specs/security/SPEC-SEC-001-认证鉴权与权限模型.md, services/auth-service, apps/web/src/api/client.ts, apps/web/src/main.ts]
outputs: [auth-service 下发与清除 csrf_token Cookie, 前端页面重载恢复会话与并发刷新合并, 契约与规范 v1.3 同步, 控制器与前端单测]
relatedSpec: specs/security/SPEC-SEC-001-认证鉴权与权限模型.md
notes: 访问令牌仍只驻留内存，不写 localStorage / sessionStorage；csrf_token Cookie 仅提供双提交值，不能单独鉴权；刷新失败或无 Cookie 时保持未登录且不阻塞页面挂载
taskId: 刷新页面登录状态保持
stage: 代码编写第二阶段
group: 共同维护
baseline: 7a6c7d42
---

# 刷新页面登录状态保持

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈“为什么刷新之后登录状态就消失了？”及确认“确认，文档口径同步更新”
> **下游文档**：SPEC-SEC-001 v1.3、认证契约、auth-service README、接口设计说明书、C1-07 接入与测试报告、评估流水、AI 使用日志

## 实际提示词

1. 为什么刷新之后登录状态就消失了？
2. 确认，文档口径同步更新

## 边界与验证

- 根因：访问令牌与 CSRF 只存内存，应用启动不调用刷新，且 `refreshAccessToken` 在 `csrfToken` 为空时直接返回，页面重载后刷新 Cookie 无法换回新会话。
- 后端 `AuthController`：注册、登录、刷新响应在 `refresh_token`（HttpOnly、Secure、SameSite=Strict、Path=/api/v1/auth）之外同时下发 `csrf_token`（非 HttpOnly、Secure、SameSite=Strict、Path=/，值与 `csrfToken` 相同并随刷新轮换）；退出时两个 Cookie 都设 Max-Age=0。
- 前端 `client.ts`：新增 `readCsrfCookie` 与 `restoreSession`，刷新 CSRF 值优先取内存、其次取 Cookie；并发刷新合并为一次请求，避免轮换竞争触发重用检测；`main.ts` 在挂载前等待会话恢复，无 Cookie 或失败时保持未登录且不阻塞渲染。
- 访问令牌仍只驻留内存，前端不写 `localStorage` 与 `sessionStorage`。
- 同步认证契约 `auth.openapi.yaml`、`common.openapi.yaml` 并重新生成聚合契约；SPEC-SEC-001 升 v1.3（新增 §2.2 D 恢复规则、§2.3 边界场景、AC-14）；同步 auth-service README、接口设计说明书、C1-07 接入与测试报告。
- 验证：auth-service 单测 24 项通过；前端相关单测、全量单测、`vue-tsc --noEmit`、`vite build` 与 `npm run check:docs` 通过。
