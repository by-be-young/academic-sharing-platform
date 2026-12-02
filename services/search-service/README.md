# search-service

通过 Elasticsearch 集群健康 API 检查就绪。默认监听 `127.0.0.1:8083`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
Elasticsearch 使用 `ASP_ES_ENDPOINT`，启用认证时填写 `ASP_ES_USER` 和 `ASP_ES_PASSWORD`。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl search-service -am package
java -jar search-service/target/search-service-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。
