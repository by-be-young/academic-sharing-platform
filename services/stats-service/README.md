# stats-service

独立 HTTP 服务模块，默认监听回环地址的 8086 端口，健康检查入口为 `/actuator/health`。
配置样例见 `src/main/resources/application.yml`；构建、本地启动、依赖与路由说明见 [服务总览](../README.md)。

从仓库根执行 `docker build -f services/stats-service/Dockerfile -t scholaris/stats-service:local services` 构建运行镜像。
容器监听地址由 `ASP_STATS_BIND` 设置，端口由 `ASP_STATS_PORT` 设置。

## C2-01、C2-02 本地验证

在 services 目录用 JDK 25 执行以下命令。单测使用隔离的 H2 和临时快照目录，覆盖率见 stats-service/target/site/jacoco/index.html。

~~~powershell
.\mvnw.cmd -B -ntp -pl stats-service -am verify
~~~

### 发布与查询

事实供给端在只读 MySQL 一致性副本配置 ASP_DB_URL、ASP_DB_USER、ASP_DB_PASSWORD，连接使用 UTC。副本采用 V1 基线。发布进程只需读取成果、署名、领域、机构、学者及有效授权投影，禁止指向其他服务的生产私库。ASP_STATS_MOCK 默认 false，仅包含公开、未删除、未归并的真实主成果。演示数据使用 true 和独立目录。ASP_STATS_VERSION 默认 metric-v1。

~~~powershell
$jar = 'stats-service/target/stats-service-0.1.0-SNAPSHOT.jar'
$env:ASP_STATS_DIR = 'build/stats'
java "-Dloader.main=com.asp.stats.infrastructure.PublishStats" -cp $jar org.springframework.boot.loader.launch.PropertiesLauncher
~~~

每次刷新执行一次发布命令，同一目录只运行一个写入进程。全量快照以 SHA-256 命名，current.json 指向当前和上一代。刷新期间保留旧结果，校验失败回退，未生成返回空快照。重启读取清单。快照卷需要支持原子重命名，备份时连同清单一起保存。

在另一个 services 终端按服务总览配置 ASP_AUTH_JWT_SECRET 和 ASP_SERVICE_TOKEN，将 ASP_STATS_DIR 指向同一目录。服务只读该目录。容器部署时挂载到可读路径。

~~~powershell
java -jar stats-service/target/stats-service-0.1.0-SNAPSHOT.jar
~~~

请求与响应见[基础统计报告](../../docs/06-测试/C2-01统计接口测试报告.md)、[网络与预测报告](../../docs/06-测试/C2-02统计接口测试报告.md)。
