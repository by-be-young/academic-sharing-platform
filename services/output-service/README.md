# output-service

提供成果服务启动与健康检查入口。默认监听 `127.0.0.1:8084`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
本阶段健康检查只依赖服务进程。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl output-service -am package
java -jar output-service/target/output-service-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。
