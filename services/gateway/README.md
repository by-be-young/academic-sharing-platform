# gateway

按接口契约域路由，清理外部身份头并维护请求追踪。默认监听 `127.0.0.1:8080`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
上游地址通过 `ASP_<域>_SERVICE_URL` 配置，默认指向本机服务。

配置认证公钥 `ASP_AUTH_JWT_PUBLIC_KEY` 和服务间凭据 `ASP_AUTH_SERVICE_KEY`。网关本地验签后，经认证服务查询当前会话版本和权限，再注入可信身份。

管理、门户与成果服务已注册服务侧授权拦截器。受保护的控制器方法使用 `@RequiresAccess` 声明所需权限。拦截器独立校验访问令牌、当前会话与权限，方法在读取或变更具体对象前调用 `ServiceAccessInterceptor.requireObject` 执行归属和可见性规则。

采集管理、认领审核、治理与审计查询、账号权限配置分别对应四类权限码。登录、刷新、退出与公开检索按各自契约处理。内部会话查询使用独立路径和服务间凭据，网关只转发公开契约的 API 路径。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl gateway -am package
java -jar gateway/target/gateway-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。
