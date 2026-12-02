# scholar-service

提供 API ping 和 MySQL 就绪检查。默认监听 `127.0.0.1:8082`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
MySQL 使用 `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD`。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl scholar-service -am package
java -jar scholar-service/target/scholar-service-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。
