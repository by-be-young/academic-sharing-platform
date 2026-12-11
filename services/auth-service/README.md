# auth-service

提供登录、刷新、退出和当前身份四项认证操作。默认监听 `127.0.0.1:8081`，可通过 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT` 调整。认证使用 MySQL 中的现有账号、有效授权和门户绑定，刷新会话及限流计数保存在 Redis。

| 配置 | 用途 |
| --- | --- |
| `ASP_AUTH_JWT_PRIVATE_KEY`、`ASP_AUTH_JWT_PUBLIC_KEY` | 同一 RSA 密钥对，分别为 PKCS#8、SPKI DER 的 Base64。私钥只配置在认证进程 |
| `ASP_AUTH_SERVICE_KEY` | 认证、网关和调用内部会话接口的服务使用同一个 32 字符以上随机凭据 |
| `ASP_AUTH_BOOTSTRAP_USERNAME`、`ASP_AUTH_BOOTSTRAP_PASSWORD_HASH` | 可选。通过管理员配置初始化一个新账号，散列格式为 BCrypt。重复启动保留已有账号 |
| `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD` | MySQL 基线数据库连接 |
| `ASP_REDIS_HOST`、`ASP_REDIS_PORT`、`ASP_REDIS_PASSWORD` | 刷新会话存储 |
| `ASP_AUTH_ALLOWED_ORIGINS` | 逗号分隔的可信 Web Origin。刷新和退出必须携带匹配的 Origin 与 X-CSRF-Token |
| `ASP_AUTH_LOGIN_ATTEMPTS`、`ASP_AUTH_LOGIN_WINDOW_SECONDS` | 登录限流窗口。默认同一账号与来源 60 秒内最多 5 次尝试 |

访问令牌有效期为 900 秒。刷新 Cookie 使用 Secure、HttpOnly、SameSite=Strict，空闲期 7 天、绝对期限 30 天。浏览器联调通过 HTTPS 入口，访问令牌保存在页面内存。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl auth-service -am package
java -jar auth-service/target/auth-service-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。

从仓库根执行 `node --test tests/integration/auth/c1-02.test.mjs`。脚本在独立 Docker 网络内启动 MySQL、Redis、认证服务、网关和服务端授权夹具，生成一次性密钥并在结束时清理测试实例。

## 联调示例

通过网关按登录、身份查询、刷新、退出的顺序联调。示例值均为占位符。刷新和退出使用当前会话的 Cookie 与 CSRF 值，Origin 与认证服务配置一致。

### 登录并获取会话

```http
POST /api/v1/auth/login
Content-Type: application/json
X-Trace-Id: auth-demo-login

{"username":"<测试账号>","password":"<测试口令>"}
```

```http
HTTP/1.1 200 OK
Content-Type: application/json
Cache-Control: no-store
X-Trace-Id: auth-demo-login
Set-Cookie: refresh_token=<刷新令牌>; Path=/api/v1/auth; Max-Age=604800; Secure; HttpOnly; SameSite=Strict

{"code":0,"message":"ok","traceId":"auth-demo-login","data":{"accessToken":"<访问令牌>","expiresIn":900,"csrfToken":"<CSRF 值>","identity":{"accountId":"1","username":"<测试账号>","permissions":[],"scholarId":null}}}
```

### 查询当前身份

```http
GET /api/v1/auth/me
Authorization: Bearer <访问令牌>
X-Trace-Id: auth-demo-me
```

```http
HTTP/1.1 200 OK
Content-Type: application/json
Cache-Control: no-store
X-Trace-Id: auth-demo-me

{"code":0,"message":"ok","traceId":"auth-demo-me","data":{"accountId":"1","username":"<测试账号>","permissions":[],"scholarId":null}}
```

### 刷新会话

```http
POST /api/v1/auth/refresh
Origin: https://<已配置的 Web 域名>
Cookie: refresh_token=<当前刷新令牌>
X-CSRF-Token: <当前 CSRF 值>
X-Trace-Id: auth-demo-refresh
```

```http
HTTP/1.1 200 OK
Content-Type: application/json
Cache-Control: no-store
X-Trace-Id: auth-demo-refresh
Set-Cookie: refresh_token=<新刷新令牌>; Path=/api/v1/auth; Max-Age=604800; Secure; HttpOnly; SameSite=Strict

{"code":0,"message":"ok","traceId":"auth-demo-refresh","data":{"accessToken":"<新访问令牌>","expiresIn":900,"csrfToken":"<当前 CSRF 值>","identity":{"accountId":"1","username":"<测试账号>","permissions":[],"scholarId":null}}}
```

后续请求使用新 Cookie 和本次响应里的 CSRF 值。Cookie 的 `Max-Age` 受会话绝对到期时间限制。Origin 或 CSRF 校验失败返回 `403`。

### 退出会话

```http
POST /api/v1/auth/logout
Origin: https://<已配置的 Web 域名>
Cookie: refresh_token=<最新刷新令牌>
X-CSRF-Token: <最新 CSRF 值>
X-Trace-Id: auth-demo-logout
```

```http
HTTP/1.1 200 OK
Content-Type: application/json
Cache-Control: no-store
X-Trace-Id: auth-demo-logout
Set-Cookie: refresh_token=; Path=/api/v1/auth; Max-Age=0; Secure; HttpOnly; SameSite=Strict

{"code":0,"message":"ok","traceId":"auth-demo-logout","data":{"revoked":true}}
```

退出后用原访问令牌查询当前身份，预期 `401`，响应中的 `traceId` 与该次请求一致。
