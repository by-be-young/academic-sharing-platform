# stats-service

独立 HTTP 服务模块，默认监听回环地址的 8086 端口，健康检查入口为 `/actuator/health`。
配置样例见 `src/main/resources/application.yml`；构建、本地启动、依赖与路由说明见 [服务总览](../README.md)。

从仓库根执行 `docker build -f services/stats-service/Dockerfile -t scholaris/stats-service:local services` 构建运行镜像。
容器监听地址由 `ASP_STATS_BIND` 设置，端口由 `ASP_STATS_PORT` 设置。
