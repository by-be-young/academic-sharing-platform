# asp-core — 后端连通性骨架

当前仅提供技术探针，没有业务逻辑、数据库、认证、缓存或消息队列依赖。
接口定义见 [core.openapi.yaml](../../contracts/openapi/core.openapi.yaml)。
Spring Boot 固定为 3.5.16，沿用 Spring Boot 3.x 兼容线；Java 25，Maven Wrapper 固定构建工具版本。

## 启动与验证

Windows PowerShell，在仓库根执行（需要 JDK 25；首次构建需要联网下载依赖）：

```powershell
cd services
./mvnw.cmd -pl asp-core spring-boot:run
```

另开终端验证：

```powershell
curl.exe -i http://localhost:8080/ping
curl.exe -i http://localhost:8080/api/v1/ping
```

两条请求均应返回 HTTP 200 和纯文本 `pong`。Ctrl+C 停止服务。
前端 Vite 已将 `/api` 代理到 8080；当前没有新增前端请求或页面。

macOS/Linux 在 `services` 执行 `sh mvnw -pl asp-core spring-boot:run`。

## 打包运行

在 `services` 执行：

```powershell
./mvnw.cmd verify
java -jar asp-core/target/asp-core-0.1.0-SNAPSHOT.jar
```

当前没有业务测试，`verify` 仅验证编译和打包，不能据此宣称业务测试或覆盖率达标。
Windows 上执行 `clean verify` 前先停止本项目的运行实例：运行中的 JAR 或日志会被进程占用，
导致 Maven 无法清理或替换文件。终端启动用 Ctrl+C 停止；后台运行须核对进程归属再停止。
后台日志放在 `services/.run/`（已忽略），不要放在构建目录 `target/`。
`ASP_SERVER_PORT` 可覆盖默认端口 8080；改变端口时需要同步开发代理配置。
也可用 `java -jar asp-core/target/asp-core-0.1.0-SNAPSHOT.jar --server.port=8081` 临时换端口。

打包后可在仓库根执行 `docker build -t asp-core:local services/asp-core`；Docker 构建与容器启动以实测结果为准。
当前直接连接 asp-core，网关仍待实现，后续业务接口应按架构经网关访问。
