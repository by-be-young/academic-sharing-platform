# gateway

独立 HTTP 服务模块，默认监听回环地址的 8080 端口，健康检查入口为 `/actuator/health`。
配置样例见 `src/main/resources/application.yml`；构建、本地启动、依赖与路由说明见 [服务总览](../README.md)。

导入认证配置后，启动必须提供 `ASP_AUTH_JWT_SECRET` 与 `ASP_SERVICE_TOKEN`，与认证服务保持一致；`ASP_AUTH_URL` 指向认证服务。网关本地校验 JWT 签名、声明和时限，再经服务凭据调用认证域实时校验会话、账号状态、token_version 和有效权限。

客户端身份头在过滤器中清理，发往下游的请求仅带白名单头及重新生成的 `X-ASP-Account-Id`、`X-ASP-Permissions`、`X-ASP-Service-Token`。业务服务独立校验 Bearer 令牌和实时状态。四类权限入口及对象归属辅助校验见 commons 的 AccessPolicy。

运行 `./mvnw.cmd -B -pl auth-service,gateway -am verify` 验证伪造头清理、身份注入、越权 403 和认证依赖故障时拒绝访问。

从仓库根执行 `docker build -f services/gateway/Dockerfile -t scholaris/gateway:local services` 构建运行镜像。
容器监听地址由 `ASP_GATEWAY_BIND` 设置，端口由 `ASP_GATEWAY_PORT` 设置。
