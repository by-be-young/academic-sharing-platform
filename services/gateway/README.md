# gateway

按接口契约域路由，清理外部身份头并维护请求追踪。默认监听 `127.0.0.1:8080`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
上游地址通过 `ASP_<域>_SERVICE_URL` 配置，默认指向本机服务。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl gateway -am package
java -jar gateway/target/gateway-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。
