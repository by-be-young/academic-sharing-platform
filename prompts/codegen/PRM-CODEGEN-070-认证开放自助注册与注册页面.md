---
id: PRM-CODEGEN-070
category: codegen
purpose: 按用户“修改 SPEC，提供自助注册。真正改代码，传仓库，合 develop，部署上线”指令，为格物志 SCHOLARIS 开放自助注册并交付可用的注册页面
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-27
lastEvaluated: 2026-12-27
effectScore: 4/5
inputs: [specs/security/SPEC-SEC-001-认证鉴权与权限模型.md, contracts/openapi/auth.openapi.yaml, contracts/openapi/common.openapi.yaml, services/auth-service/src/main/java/com/asp/auth, services/gateway, apps/web/src/views/LoginView.vue, apps/web/src/router/index.ts, docs/05-构件设计/api/接口设计说明书.md, docs/05-构件设计/ui/pages/00-通用约定.md]
outputs: [SPEC-SEC-001 v1.1 自助注册规则与验收, auth 契约 POST /api/v1/auth/register 与 RegisterRequest, auth-service 注册实现与单测, 前端 /register 注册页与登录页入口及单测, 页面与接口文档同步, AI 日志与交接单, ECS auth 与 web 单服务发布及公网实测]
relatedSpec: specs/security/SPEC-SEC-001-认证鉴权与权限模型.md、contracts/openapi/auth.openapi.yaml、docs/05-构件设计/api/接口设计说明书.md、docs/05-构件设计/ui/pages/00-通用约定.md
notes: 按用户确认口径执行：开放匿名自助注册、注册即登录、新账号默认零权限、不做邮箱验证与找回密码、提供 ASP_AUTH_REGISTRATION_ENABLED 开关（默认开启）；不改 DDL、令牌与刷新会话既有规则；保留主工作树 UI-P15 未提交改动，使用独立 worktree 从 origin/develop 76f1e895 建立分支并合入 develop
taskId: AUTH-REG-01（认证开放自助注册与注册页面）
group: 共同维护
stage: 测试与修复第二阶段
baseline: 76f1e895
---

# 认证开放自助注册与注册页面

> **版本** v1.0.0　|　**日期** 2026-12-27　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户“那就修改SPEC，提供自助注册。真正改代码，传仓库，合develop，部署上线”；`specs/security/SPEC-SEC-001-认证鉴权与权限模型.md` v1.0；`contracts/openapi/auth.openapi.yaml` v1.0
> **下游文档**：`prompts/README.md` 资产清单、`docs/10-过程记录/AI使用日志.md`、`docs/10-过程记录/交接/AUTH-REG-20261227-交接.md`

## 1. 使用场景

平台原按 SPEC-SEC-001 v1.0 不开放自助注册，账号仅由管理员初始化，公网只存在 `/login` 登录页。用户确认开放匿名自助注册，要求同步修改规范、契约与代码，合入 develop 并在 ECS 上线，使访客能自行注册账号并登录。

不适用于：邮箱验证、密码找回、第三方登录/单点登录、管理员建号页面、账号管理后台；不改变四类权限码与对象级授权模型。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `specs/security/SPEC-SEC-001-认证鉴权与权限模型.md` | 认证操作范围、账号初始化、审计与限流规则、验收标准 |
| 2 | `contracts/openapi/auth.openapi.yaml`、`contracts/openapi/common.openapi.yaml` | 认证分域 Schema 与 `x-auth-policy.operations` |
| 3 | `services/auth-service/src/main/java/com/asp/auth/**`、`services/auth-service/src/test/**` | 登录/刷新实现、`Accounts` 端口、BCrypt 与 Redis 限流、既有测试风格 |
| 4 | `services/commons/src/main/java/com/asp/commons/security/AccessPolicy.java` | 网关匿名放行规则（`/api/v1/auth/` 除 `/me`） |
| 5 | `apps/web/src/views/LoginView.vue`、`apps/web/src/router/index.ts`、`apps/web/src/api/{client,task}.ts` | 登录页视觉与样式、路由结构、会话与错误反馈 |
| 6 | `scripts/check-api-drafts.py`、`scripts/build-api-bundle.mjs`、`contracts/README.md` | 契约聚合生成与检查脚本计数 |

## 3. 任务与约束

1. **契约**：新增 `POST /api/v1/auth/register`（`operationId: register`，无鉴权），请求 `{username, password}`；成功 201 返回与登录相同的 `AuthSession`（注册即登录，设置同款刷新 Cookie 与 CSRF）；错误 400 参数不合规、403 注册未开放、409 用户名占用、429 限流、500/503 依赖错误。`common` 的 `x-auth-policy.operations` 增加 `register`。
2. **SPEC**：`SPEC-SEC-001` 升 v1.1，把范围、接口表、账号初始化、限流审计、边界条件与验收标准改为包含自助注册，并追加版本变更历史、修订记录与评审记录（吴昌骏，2026-12-27）。
3. **后端**：`AuthService.register` 校验用户名（3～64 位 `[A-Za-z0-9_.-]`）与密码（至少 12 字符、UTF-8 ≤72 字节）；按注册名与来源复用登录限流窗口；用户名冲突返回 409（先查再依赖唯一键兜底并发）；BCrypt（沿用 `ASP_AUTH_BCRYPT_COST`）写入 `sys_user`，新账号不绑角色、默认零权限；成功记 `auth.register` 审计并签发会话；环境变量 `ASP_AUTH_REGISTRATION_ENABLED`（默认 `true`）关闭时返回 403。网关 `/api/v1/auth/**` 匿名策略已覆盖，不修改网关代码。
4. **前端**：新增 `/register` 路由与 `RegisterView.vue`，复用登录页左右两栏视觉（共享 `styles/access.css`），含账号、密码、确认密码与行内错误；登录页增加“注册账号”入口并保留站内 `redirect`；注册成功即登录并展示身份与工作入口；不改视觉主题与主导航。
5. **留痕与同步**：更新 `contracts/README.md`、`specs/README.md`、`scripts/check-api-drafts.py`、接口设计说明书、页面 00 与 UI 说明书、AI 使用日志、交接单与评估记录；不修改 DDL 与历史冻结记录。
6. **验证**：`services` 下 `mvnw verify`（auth-service/commons/gateway 相关至少全量通过）、`npm run typecheck`、`npm run test --workspace @asp/web`、`npm run build`、`npm run check:docs`、`node scripts/build-api-bundle.mjs --check`、`python scripts/check-api-drafts.py`、`python scripts/check-api-decisions.py`、`git diff --check`。
7. **交付**：分支 `feature/feat/auth-register` 提交并推送，PR 经 `docs` 与 `verify` 检查通过后合入 develop；从合并后的 develop 构建 auth-service 与 web，部署 ECS 仅重建 auth 与 web 容器，公网实测注册、登录、刷新、重复 409 与弱密码 400 并留存证据。

## 4. 人工检查点

- 已确认口径（用户，2026-12-27）：开放匿名自助注册；注册即登录；默认零权限；不做邮箱验证；带注册开关默认开启。
- 接口契约变化评估：仅新增一个匿名操作与一个请求 Schema，不改已有操作、令牌/刷新规则与权限模型。

## 5. 产出与验收

| 验收项 | 方式 | 阈值 |
| --- | --- | --- |
| 契约与 SPEC 一致 | `check-api-drafts.py`、`build-api-bundle.mjs --check`、契约聚合生成 | 退出 0 |
| 注册成功、重名 409、弱密码 400、限流 429、开关关闭 403 | `AuthServiceTest`、`AuthControllerTest` | 用例通过 |
| 前端注册页表单、成功即登录、错误映射、登录页入口 | `register-view.spec.ts`、`routes.smoke.spec.ts` | 用例通过 |
| 公网真实注册并登录可用 | ECS 部署后 HTTP 实测 + 页面入口检查 | 201/200 与记录一致 |