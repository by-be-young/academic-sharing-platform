# auth-service

独立 HTTP 服务模块，默认监听回环地址的 8081 端口，健康检查入口为 `/actuator/health`。
配置样例见 `src/main/resources/application.yml`；构建、本地启动、依赖与路由说明见 [服务总览](../README.md)。

## 配置与账号初始化

认证服务使用冻结 MySQL 基线中的账号、角色、有效授权、门户资格与审计表，Redis 保存会话及限流计数。JWT 有效期固定为 900 秒，刷新空闲时限 7 天，绝对时限 30 天。刷新令牌与 CSRF 在 Redis 中仅保存 SHA-256 摘要。

| 环境变量 | 配置 |
| --- | --- |
| `ASP_AUTH_JWT_SECRET` | 必填，独立生成的至少 32 字节密钥，网关和业务服务使用相同值 |
| `ASP_SERVICE_TOKEN` | 必填，独立生成的至少 32 字符服务调用凭据 |
| `ASP_AUTH_ALLOWED_ORIGINS` | 必填，逗号分隔的可信 Origin，精确匹配协议、主机和端口 |
| `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD` | MySQL 连接，默认端口 3307 |
| `ASP_REDIS_HOST`、`ASP_REDIS_PORT`、`ASP_REDIS_PASSWORD` | Redis 连接，默认端口 6379 |
| `ASP_AUTH_BCRYPT_COST` | 默认 12，邹恒洲于 2026-12-02 确认 |
| `ASP_AUTH_LOGIN_FAILURE_LIMIT` | 默认 5，同一账号（或同一注册名）在窗口内的失败次数上限 |
| `ASP_AUTH_LOGIN_SOURCE_ACCOUNT_LIMIT` | 默认 10，同一来源在窗口内失败涉及的不同账号数上限；单个账号反复失败不会限流同来源的其他账号 |
| `ASP_AUTH_LOGIN_WINDOW_SECONDS` | 默认 900，达到阈值后返回 429 和 Retry-After；登录成功只清当前账号计数 |
| `ASP_AUTH_BOOTSTRAP_ENABLED` | 默认 false，启用后从环境初始化管理员 |
| `ASP_AUTH_BOOTSTRAP_USERNAME`、`ASP_AUTH_BOOTSTRAP_PASSWORD` | 初始化登录名及口令，口令至少 12 字符且 UTF-8 最多 72 字节 |
| `ASP_AUTH_BOOTSTRAP_ID` | 默认 9000001，账号及初始化授权记录的正整数主键 |
| `ASP_AUTH_REDIS_PREFIX` | 默认 asp:auth:，隔离环境使用独立前缀 |

初始化仅创建缺失的账号并赋予管理员角色；已有同名账号保持原值。执行启动命令的终端应已经配置上述变量，Java 进程继承当前终端环境。浏览器认证使用 HTTPS 同站入口，刷新 Cookie `refresh_token` 固定为 HttpOnly、Secure、SameSite=Strict、Path=/api/v1/auth。注册、登录、刷新同时下发前端可读的 `csrf_token` 双提交 Cookie（Secure、SameSite=Strict、Path=/），页面重载后前端读取其值填入 `X-CSRF-Token` 调用刷新接口恢复会话；退出时两个 Cookie 都立即过期。

## 操作示例

以下为合成示例，详细字段以 [认证契约](../../contracts/openapi/auth.openapi.yaml) 为准。

| 操作 | 请求 | 成功数据 |
| --- | --- | --- |
| 登录 | POST /api/v1/auth/login，JSON 为 `{"username":"example-admin","password":"example-only-password"}` | accessToken、expiresIn=900、csrfToken、identity；响应设置刷新 Cookie 与 `csrf_token` Cookie |
| 刷新 | POST /api/v1/auth/refresh；Origin 为配置中的同站来源，携带 refresh_token Cookie 与 X-CSRF-Token | 新访问令牌、新 CSRF、新刷新 Cookie 与新 `csrf_token` Cookie |
| 退出 | POST /api/v1/auth/logout；同上携带 Origin、Cookie 和 CSRF | `{"revoked":true}`，两个会话 Cookie 的 Max-Age=0 |
| 当前身份 | GET /api/v1/auth/me；Authorization: Bearer example-access-token | accountId、username、permissions、scholarId |

响应采用统一信封，traceId 与 X-Trace-Id 一致。会话操作设置 Cache-Control: no-store。
未知账号与错误口令统一返回 401，停用账号返回 403，存储依赖故障返回 503。刷新重用撤销整个会话，退出后的旧访问令牌由实时会话校验拒绝。

## 自动化验证

在 `services` 执行 `./mvnw.cmd -B -pl auth-service,gateway -am verify`。
完整本地链路在仓库根执行 `node scripts/check-c1-02.mjs`。脚本启动独立测试进程、创建 `asp_c102_时间戳` 测试库并应用现有基线，生成仅存于进程内的合成凭据。测试覆盖四操作、刷新重用、并发刷新、撤销、四类越权、令牌版本、实时权限和日志脱敏。结束后停止测试进程，保留隔离测试库供排查。

脚本需要已健康的本地 MySQL、Redis、Elasticsearch，以及已构建的 auth-service、gateway、scholar-service JAR；默认测试端口为 28080～28082。测试库在容器内建立，并使用仅授权该测试库的独立数据库账号运行服务。

从仓库根执行 `docker build -f services/auth-service/Dockerfile -t scholaris/auth-service:local services` 构建运行镜像。
容器监听地址由 `ASP_AUTH_BIND` 设置，端口由 `ASP_AUTH_PORT` 设置。
