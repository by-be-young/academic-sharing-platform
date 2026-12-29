# SPEC-SEC-001：认证鉴权与权限模型

> **上游依据**：任务书 二·（四）3；[SRS](../../docs/01&02-需求调研&需求建模/02-需求建模/提交材料/软件需求规格说明书（SRS）/软件需求规格说明书-SRS.md) SRS-SEC-001、SRS-SEC-002、SRS-IF-003、§7.3.2 DEC-03；[架构设计 §3.4/§5.3/§6.3](../../docs/01-项目框架与架构设计.md) ADR-006；`contracts/openapi/auth.openapi.yaml` v1.0；`contracts/openapi/admin.openapi.yaml` 的 `grantPermission`、`revokePermission`；`docs/05-构件设计/database/schema.sql` 的 `sys_user`、`sys_role`、`sys_user_role`、`sys_role_permission`
> **下游文档**：[SPEC-PORT-001](../portal/SPEC-PORT-001-门户认领与审核流程.md) §2.2 E 自审回避与 §2.2 M～O 可见性；[SPEC-ADM-001](../admin/SPEC-ADM-001-数据治理与审计.md) §2.2 G 权限配置；[specs/README.md](../README.md) 规范清单；页面 00 通用约定、08 认领审核、10 审计日志

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-27 | 王立斌 / 吴昌骏 | 按 T-03 动作 2 新建：认证固定四操作，删除注册、邮箱验证、密码找回与第三方登录；`sys_*` 四表与 36 表 DDL 对齐；权限码、对象授权、授撤销权、自审回避与契约一致；实现未验收 |
| v1.1 | 2026-12-27 | 吴昌骏 / 吴昌骏 | 按 2026-12-27 决策开放匿名自助注册：认证扩为注册、登录、刷新、退出、当前身份五操作；新增 `register` 契约、用户名与口令校验、注册即登录且默认零权限、重名 409、注册限流与 `ASP_AUTH_REGISTRATION_ENABLED` 开关；同步 §2.1、§2.2 A/B/K、§2.3、§2.4、§3 与 §4；邮箱验证、密码找回与第三方登录仍不包含 |
| v1.2 | 2026-12-29 | 吴昌骏 / 吴昌骏 | 修复登录限流连坐：来源维度改为按窗口内失败涉及的不同账号数计数（默认 10），单个账号失败不再限流同来源其他账号；登录成功只清当前账号计数，不清来源统计；新增 `ASP_AUTH_LOGIN_SOURCE_ACCOUNT_LIMIT`，同步 §2.2 B 与 §2.3 |
| v1.3 | 2026-12-29 | 吴昌骏 / 吴昌骏 | 刷新页面保持登录：注册、登录、刷新响应同时下发非 HttpOnly 的 `csrf_token` 双提交 Cookie，页面重载后前端读取其值作为 `X-CSRF-Token` 调用 `refreshToken` 恢复会话；访问令牌仍只驻留内存，不写 localStorage / sessionStorage；同步 §1.3、§2.1、§2.2 C/D/E、§2.3、§2.4、§3 与 §4 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-27 | 王立斌 | 按 T-03 动作 2 新建认证鉴权与权限模型；认证固定四操作，`sys_*` 四表与 36 表 DDL 对齐；实现未验收 |
| 2026-12-27 | 吴昌骏 | 开放匿名自助注册（AUTH-REG-01）：认证扩为五操作，新增 `register` 契约与 §2.2 A/B/K 注册规则、边界场景与 AC-12/AC-13；注册账号默认零权限，管理权限仍由管理员授予 |
| 2026-12-29 | 吴昌骏 | 登录与注册来源限流改为统计窗口内失败涉及的不同账号数，修复单账号失败连坐同来源其他账号；成功只清当前账号计数 |
| 2026-12-29 | 吴昌骏 | 会话 Cookie 增加非 HttpOnly、同站 Secure 的 `csrf_token` 双提交值，页面重载后前端据此调用刷新恢复会话；退出时与刷新 Cookie 一并过期；访问令牌仍只驻留内存 |

| 项 | 内容 |
| --- | --- |
| 规范编号 | SPEC-SEC-001 |
| 版本 | v1.3 |
| 状态 | 设计修订 v1.3，审核人吴昌骏（2026-12-29）；页面重载后凭 `csrf_token` 双提交 Cookie 恢复会话 |
| 负责人 | 王立斌 |
| 创建日期 | 2026-11-27 |
| 上游依据 | 任务书 二·（四）3；架构 ADR-006；SRS SRS-SEC-001、002 |
| 对应代码 | `services/auth-service/**`、`services/gateway/**` |
| 对应测试 | `services/auth-service/src/test/java/com/asp/auth/**`、`services/gateway/src/test/java/com/asp/gateway/api/GatewaySecurityTest.java` |

---

## 1. 做什么（功能范围）

### 1.1 目标

本规范定义注册、登录、会话刷新、退出和当前身份查询五个认证操作，并规定网关与服务的访问校验职责、权限码、对象级授权及权限授予和撤销规则。

### 1.2 范围

- **包含**：五个认证操作的契约、匿名自助注册的账号规则与限流、令牌与刷新会话规则、令牌失效与撤权即时生效；四类权限码与有效授权聚合；对象级授权的判定顺序；授予与撤销权限的落库与审计；自审回避硬校验；认证相关错误码与限流。
- **不包含**：邮箱验证、密码找回、第三方登录与单点登录（注册账号默认零权限，管理权限仍由管理员授予）；网关与服务的部署拓扑；业务对象的授权细则（分散在 SPEC-PORT-001、SPEC-ADM-001，本规范只给统一模型）；口令散列算法参数的具体取值，按配置维护。

### 1.3 输入 / 输出

| 项 | 内容 | 形式 |
| --- | --- | --- |
| 输入 | 注册或登录的账号口令；刷新 Cookie 与 CSRF 值（请求头或 `csrf_token` Cookie）；访问令牌；权限授予或撤销请求 | HTTP 请求 |
| 输出 | 访问令牌、刷新 Cookie、CSRF 值及其 `csrf_token` Cookie、当前身份；授权结果；审计记录 | 统一响应 + 审计表 |

---

## 2. 怎么做（接口 / 算法 / 约束）

### 2.1 接口契约

契约文件 `contracts/openapi/auth.openapi.yaml` v1.0 与 `contracts/openapi/admin.openapi.yaml` v1.0 是唯一事实源。

| operationId | 方法 / 路径 | 鉴权 | 请求 | 响应 | 主要错误码 |
| --- | --- | --- | --- | --- | --- |
| `register` | `POST /api/v1/auth/register` | 无 | `username`、`password` | 201；与登录相同的会话：`accessToken`、`expiresIn=900`、`csrfToken`、`identity` | 400、403、409、429 |
| `login` | `POST /api/v1/auth/login` | 无 | `username`、`password` | `accessToken`、`expiresIn=900`、`csrfToken`、`identity` | 400、401、403、429 |
| `refreshToken` | `POST /api/v1/auth/refresh` | `refresh_token` Cookie + `X-CSRF-Token` | 无请求体 | 新访问令牌、新刷新 Cookie 与新 CSRF Cookie | 400、401、403、429 |
| `logout` | `POST /api/v1/auth/logout` | `refresh_token` Cookie + `X-CSRF-Token` | 无请求体 | `revoked=true` | 400、401、403、429 |
| `getCurrentUser` | `GET /api/v1/auth/me` | `bearerAuth` | 无 | `CurrentUser`：`accountId`、`username`、`permissions`、`scholarId` | 400、401、403、429 |
| `grantPermission` | `POST /api/v1/admin/accounts/{id}/permissions/grant` | `bearerAuth` + `permission:configure` | 角色或权限码 | 授权回执 | 400、401、403、409 |
| `revokePermission` | `POST /api/v1/admin/accounts/{id}/permissions/revoke` | `bearerAuth` + `permission:configure` | 角色或权限码 | 撤权回执 | 400、401、403、409 |

认证操作固定为 `register`、`login`、`refreshToken`、`logout`、`getCurrentUser` 五个；`grantPermission`、`revokePermission` 属权限模型的管理操作，来自 `admin.openapi.yaml`，本规范只定义其权限判定与落库约束，不新增认证操作。

会话响应统一 `Cache-Control: no-store`，并返回 `X-Trace-Id`，与响应体 `traceId` 一致。

### 2.2 算法与规则

**A. 账号来源与初始化**：账号有两种来源：管理员通过 `ASP_AUTH_BOOTSTRAP_*` 配置或迁移脚本初始化，以及访客通过 `POST /api/v1/auth/register` 匿名自助注册。自助注册是否开放由环境变量 `ASP_AUTH_REGISTRATION_ENABLED` 控制，默认开启，关闭时 `register` 返回 403。自助注册要求登录名 3～64 位，仅含字母、数字、下划线、点和连字符，且全局唯一（`uk_user_username` 唯一索引兜底并发）；口令至少 12 个字符且 UTF-8 编码不超过 72 字节。新账号只写入 `sys_user`，不绑定任何角色，`permissions` 为空，`scholarId` 为 `null`，管理权限仍由管理员通过 §2.2 I 授予。`sys_user` 保存 `username`、`password_hash`、`email`、`status`、`token_version`、`created_at`，`username` 与 `email` 各自唯一。`status` 取 `active`、`disabled` 两值，停用账号不得登录。

**B. 登录校验与注册限流**：登录按 `username` 定位账号，校验口令与 `password_hash`；`status` 非 `active` 时返回 403 且不签发令牌。限流分账号与来源两个维度：同一账号的连续失败按限流窗口计数，达到 `ASP_AUTH_LOGIN_FAILURE_LIMIT`（默认 5）返回 429 并带 `Retry-After`；同一来源只统计窗口内失败涉及的不同账号数，达到 `ASP_AUTH_LOGIN_SOURCE_ACCOUNT_LIMIT`（默认 10）才禁止该来源继续尝试，单个账号反复失败不连坐同来源的其他账号。登录成功只清除当前账号计数，不清除来源统计。注册按注册名与来源复用同一限流窗口：注册名按失败次数、来源按失败涉及的不同注册名数判定；字段不合规返回 400 且不写库；用户名已存在（含并发唯一键冲突）计入失败并返回 409；超限返回 429 并带 `Retry-After`；成功清除当前注册名计数并签发与登录相同的会话（刷新 Cookie 与 CSRF）。注册口令经 BCrypt 编码后写入 `password_hash`；口令只在校验与注册中使用，不写日志、不入审计正文。

**C. 访问令牌**：载体为 JWT，有效期 900 秒，存于页面内存；前端不写 `localStorage` 与 `sessionStorage`。声明至少包含账号标识、会话标识与 `token_version`；网关本地验签，不查询数据库。`token_version` 改变后旧令牌在网关即验签失败，改密与停用由此即时生效。

**D. 刷新会话**：刷新令牌通过同站 `HttpOnly`、`Secure` Cookie 传递，空闲 7 天、绝对 30 天到期；每次刷新轮换 Cookie，旧刷新令牌进入重用检测集合，检测到重用时撤销该会话并要求重新登录。刷新与退出均校验可信 `Origin` 与 `X-CSRF-Token`，任一不符返回 403。注册、登录、刷新响应在设置 `refresh_token` Cookie 的同时下发 `csrf_token` Cookie：非 `HttpOnly`、`Secure`、`SameSite=Strict`、`Path=/`，值与响应体 `csrfToken` 相同并随刷新一同轮换，退出时与刷新 Cookie 一并立即过期。页面重载后访问令牌与内存 CSRF 值清空，前端启动时读取 `csrf_token` Cookie 的值填入 `X-CSRF-Token` 调用 `refreshToken` 换取新访问令牌、CSRF 与身份并写回内存；`csrf_token` Cookie 只用于提供双提交值，本身不能通过任何鉴权。并发请求需要刷新时前端共用同一次刷新，避免轮换竞争触发重用检测。

**E. 退出**：`logout` 撤销服务端会话与刷新令牌，令 `refresh_token` 与 `csrf_token` Cookie 立即过期，返回 `revoked=true`；已签发但未到期的访问令牌在会话撤销后不得再访问受保护资源，服务层以会话状态校验兜底。

**F. 当前身份**：`getCurrentUser` 返回账号标识、登录名、逻辑权限集合与绑定学者标识。`permissions` 由有效 `sys_user_role` 关联 `sys_role_permission` 聚合派生，不落库；`scholarId` 由有效 `clm_portal_grant` 反查，账号不直接持有学者标识，未认领时为 `null`。

**G. 网关可信身份注入**：网关剥离外部传入的身份头，验签后注入可信身份与服务间调用凭证；业务服务只信任注入身份，按对象权限与撤销状态判定。撤权或停用后，后续请求立即按无权限处理。

**H. 权限码与对象级授权**：逻辑权限固定四类，取值为 `collection:manage`、`claim:review`、`data:govern`、`permission:configure`，由 `sys_role_permission.permission_code` 枚举约束。对象级授权判定顺序为：身份有效 → 权限码命中 → 对象归属命中 → 对象类别可见性；任一层不通过即 403，且不返回对象内容。

| 权限码 | 覆盖对象 | 典型操作 |
| --- | --- | --- |
| `collection:manage` | 采集任务、数据源登记 | `createCollectionTask`、`actOnCollectionTask`、`listSourceRegistrations` |
| `claim:review` | 认领申请、申诉、认领材料 | `listClaimsForReview`、`reviewClaim`、`reviewClaimAppeal` |
| `data:govern` | 治理队列、纠错受理、索引重建 | `listGovernanceItems`、`previewGovernance`、`executeGovernance` |
| `permission:configure` | 账号与角色授权 | `grantPermission`、`revokePermission` |

**I. 授予与撤销**：授予写 `sys_user_role` 的 `account_id`、`role_id`、`granted_at`、`granted_by`；撤销写 `revoked_at`。`active_marker` 为生成列，`revoked_at` 为空时为 1，唯一键 `(account_id, role_id, active_marker)` 保证同一账号同一角色只有一条有效授权；撤销后重新授予新增一条记录，历史保留。

**J. 自审回避**：认领审核与申诉复核硬校验「申请人 ≠ 审核人」，同人时拒绝并记审计；权限配置操作不得由被授权账号自身执行。

**K. 审计**：注册成功与用户名冲突、登录成功与失败、退出、权限授予与撤销写 `sys_audit_log`，字段含 `trace_id`、`actor_type`、`actor_id`、`action`、`object_type`、`object_id`、`before_value`、`after_value`、`detail`、`result`、`created_at`；保留 180 天，正文不含口令与令牌。认证动作码为 `auth.register`、`auth.login`、`auth.logout`；注册成功记新账号标识，冲突记系统匿名主体。

**L. 错误码语义**：未提供或无效身份 401；身份有效但权限或对象归属不足 403；并发冲突与重复授权 409；触发限流 429；依赖不可用 503。

### 2.3 边界条件与异常

| 场景 | 期望行为 |
| --- | --- |
| 注册字段不符合规则 | 400，不写库、不签发令牌 |
| 注册用户名已存在（含并发冲突） | 409，记冲突审计，不签发令牌 |
| 注册尝试超限 | 429，带 `Retry-After` |
| 注册开关关闭 | 403，不写库、不签发令牌 |
| 账号或口令错误 | 401，不区分账号不存在与口令错误 |
| 账号已停用 | 403，不签发令牌，记审计 |
| 连续失败超限（单账号失败次数或来源失败涉及的不同账号数） | 429，带 `Retry-After` |
| 刷新缺少 CSRF 值或 `Origin` 不符 | 403，不轮换 Cookie |
| 旧刷新令牌被重放 | 撤销会话，401，要求重新登录 |
| 访问令牌过期 | 401，前端以刷新换取新令牌 |
| 页面重载且 `refresh_token` 与 `csrf_token` Cookie 均有效 | 前端启动时读取 Cookie 值作为 `X-CSRF-Token` 调用刷新接口，恢复访问令牌、CSRF 与身份 |
| 页面重载但无 `csrf_token` Cookie，或刷新被拒、网络异常 | 保持未登录并正常渲染页面，不清除服务端会话以外的状态、不阻塞挂载 |
| 退出后继续使用旧访问令牌 | 401 或 403，服务层按会话状态拒绝 |
| 无权限码执行管理操作 | 403，不泄露对象内容 |
| 越权访问他人对象 | 403，不返回对象字段 |
| 对已撤销授权再次撤销 | 409，保留原撤销记录 |
| 审核人即申请人 | 403，记审计，申请保持原状态 |
| 认证服务不可用 | 503，受保护操作拒绝而非降级放行 |

### 2.4 约束

- **性能约束**：网关验签在本地完成，不引入逐请求数据库查询；注册、登录与刷新在 100 并发下 P95 < 200 ms。
- **安全约束**：访问令牌存内存、前端不写 `localStorage` / `sessionStorage`、刷新令牌走 `HttpOnly` Cookie、CSRF 值另以非 `HttpOnly` 同站 `Secure` 的 `csrf_token` 双提交 Cookie 承载、轮换与重用检测；口令散列参数按配置维护；注册按注册名与来源限流且默认零权限；日志与审计不记录凭据。
- **合规约束**：审计保留 180 天；身份材料访问按对象授权并脱敏。
- **依赖约束**：认证读写 `sys_*` 并只读 `clm_portal_grant`；业务服务不直连认证库表，凭注入身份判定；不跨服务读写数据库。

---

## 3. 做到什么程度（验收标准）

| 编号 | 验收项 | 度量方式 | 阈值 |
| --- | --- | --- | --- |
| AC-1 | `login` 返回 `accessToken`、`expiresIn=900`、`csrfToken` 与 `identity` 四项，未登录访问受保护操作 401 | 集成测试 | 用例全通过 |
| AC-2 | `refreshToken` 轮换 Cookie；旧令牌重放触发会话撤销 | 集成测试 | 重放检测 100% |
| AC-3 | `logout` 撤销服务端会话，旧访问令牌与旧刷新令牌均不可用 | 集成测试 | 用例全通过 |
| AC-4 | `getCurrentUser` 的 `permissions` 与有效授权聚合一致，`scholarId` 与 `clm_portal_grant` 一致 | 集成测试 | 逐项一致 |
| AC-5 | 四类权限码之外取值被拒绝；`permissions` 只含四类枚举 | 单元测试 + 契约检查 | 非法值 0 例 |
| AC-6 | 对象级授权四层判定按序执行，越权一律 403 且不返回对象字段 | 集成测试 | 越权暴露 0 例 |
| AC-7 | 授予与撤销落 `sys_user_role`，`active_marker` 唯一键阻止重复有效授权，撤销后可重新授予 | 单元测试 | 用例全通过 |
| AC-8 | 撤权与停用后后续请求即时失效，无需等待令牌到期 | 集成测试 | 失效延迟 0 请求 |
| AC-9 | 自审回避硬校验拒绝申请人自审并经审计 | 单元测试 | 用例全通过 |
| AC-10 | 注册成功与冲突、登录、退出、授撤销权均写 `sys_audit_log`，含 `trace_id` 与前后值，正文无凭据 | 单元测试 + 日志抽查 | 缺字段 0 例 |
| AC-11 | 认证核心逻辑行覆盖率 | JaCoCo | ≥ 80% |
| AC-12 | `register` 校验用户名与口令，字段不合规 400、重名或并发冲突 409、超限 429、开关关闭 403；成功返回与登录相同的会话且新账号 `permissions` 为空 | 单元测试 + 集成测试 | 用例全通过 |
| AC-13 | 注册成功与冲突写 `sys_audit_log`，动作码 `auth.register`，不含口令与令牌 | 单元测试 | 缺字段 0 例 |
| AC-14 | 注册、登录、刷新下发非 `HttpOnly` 的 `csrf_token` Cookie 且退出时立即过期；页面重载后凭 `csrf_token` 与 `refresh_token` Cookie 调用刷新恢复登录状态，无 Cookie 或刷新失败时保持未登录 | 单元测试 + 集成测试 | 用例全通过 |

### 测试要求

- 单元测试覆盖用例：口令校验、停用账号、限流计数、自助注册字段校验与重名冲突、注册限流与开关、令牌声明与 `token_version` 失效、刷新轮换与重放、CSRF 与 `Origin` 校验失败、`csrf_token` Cookie 下发与清除、页面重载恢复会话与并发刷新合并、权限聚合、对象授权四层、授予撤销与唯一键、自审回避、审计字段。
- 覆盖率要求（核心模块 ≥ 80%）：`services/auth-service` 与网关鉴权过滤器行覆盖率 ≥ 80%。
- 测试数据来源：`data/samples/auth/**`，账号与口令为脱敏样例。

---

## 4. 防御性设计说明

| 要素 | 说明 |
| --- | --- |
| 精确性 | 五操作契约见 §2.1；自助注册规则见 §2.2 A/B；令牌、刷新与页面重载恢复规则见 §2.2 C～E；权限聚合与注入见 §2.2 F～G；权限码与对象授权见 §2.2 H；授撤销权见 §2.2 I；审计见 §2.2 K |
| 预判依赖 | 实现前必须先读：本 SPEC、`contracts/openapi/auth.openapi.yaml`、`contracts/openapi/admin.openapi.yaml`、`schema.sql` 的 `sys_*` 与 `clm_portal_grant`、SPEC-PORT-001 §2.2 E、SPEC-ADM-001 §2.2 G |
| 人工检查点 | 口令散列参数、登录限流窗口、刷新会话时限如需调整，由安全负责人在实现前确认并登记；本规范取值为 900 秒、7 天、30 天 |
| 强类型 | 权限码用枚举；JWT 声明用固定字段集；DTO 与 OpenAPI 一致；授权判定集中在统一入口，禁止在各控制器散落判断 |

---

## 5. 评审记录

| 日期 | 评审人 | 主要意见 | 结论 |
| --- | --- | --- | --- |
| 2026-11-30 | 吴昌骏 | 新建稿，审核人吴昌骏（2026-11-30） | 审核通过 |
| 2026-12-27 | 吴昌骏 | 按用户决策开放匿名自助注册，新增 `register` 操作：注册即登录、默认零权限、重名 409、注册限流与开关，邮箱验证与找回密码仍不包含 | 审核通过 |
| 2026-12-29 | 吴昌骏 | 来源限流按不同账号数计数，单账号失败不连坐同来源其他账号；成功只清账号计数 | 审核通过 |
| 2026-12-29 | 吴昌骏 | 注册、登录、刷新同步下发非 HttpOnly 的 `csrf_token` 双提交 Cookie，页面重载后前端读取该值调用刷新恢复会话；访问令牌仍只驻留内存，退出清除两个 Cookie | 审核通过 |
