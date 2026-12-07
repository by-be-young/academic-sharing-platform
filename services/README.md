# services/ — Java 业务服务（Maven 多模块）

七个服务模块均提供独立启动入口和健康检查。各业务域的职责见下表。

## 当前可运行入口

需要 JDK 25、Node.js 20 或更新版本及 Docker Compose。先在仓库根启动中间件。
```sh
docker compose -f infra/compose/docker-compose.dev.yml build elasticsearch
docker compose -f infra/compose/docker-compose.dev.yml up -d --no-build --wait --wait-timeout 180
docker compose -f infra/compose/docker-compose.dev.yml ps -a
```

MySQL、Elasticsearch、Redis、RabbitMQ、S3Mock 均应显示 healthy。Flyway 执行基线迁移后正常退出。
如果本机 Docker 镜像源对 S3Mock 返回 403，可用官方注册表下载，再使用 Compose 中的镜像名。

```sh
docker pull registry-1.docker.io/adobe/s3mock:latest
docker tag registry-1.docker.io/adobe/s3mock:latest adobe/s3mock:latest
```

进入 `services`，执行 `./mvnw.cmd -B verify`。macOS/Linux 使用 `sh mvnw -B verify`。
构建成功后，先在各启动终端配置相同的 `ASP_AUTH_JWT_SECRET` 与 `ASP_SERVICE_TOKEN`。认证终端另设 `ASP_AUTH_ALLOWED_ORIGINS`，详见 [认证配置](./auth-service/README.md)。密钥取独立生成的至少 32 字节随机值。
在三个终端分别从 `services` 启动。

```sh
java -jar auth-service/target/auth-service-0.1.0-SNAPSHOT.jar
java -jar scholar-service/target/scholar-service-0.1.0-SNAPSHOT.jar
java -jar gateway/target/gateway-0.1.0-SNAPSHOT.jar
```

从仓库根执行 `npm ci` 和 `npm run dev`，再开一个终端运行 `node scripts/check-c1-01.mjs`。
脚本通过 Vite 开发代理验证网关路由、HTTP 200、统一错误和追踪 ID，并检查学者服务对 MySQL、Elasticsearch 的实际连接。
`GET /api/v1/ping` 默认返回 `pong`，指定 `Accept: application/json` 可获得含 `traceId` 的统一 JSON 响应。

| 模块 | 默认端口 | 网关路径 |
| --- | ---: | --- |
| gateway | 8080 | Web 统一入口 |
| auth-service | 8081 | `/api/v1/auth/**` |
| scholar-service | 8082 | 探针、学者、认领、申诉和认领材料 |
| search-service | 8083 | `/api/v1/search/**` |
| output-service | 8084 | `/api/v1/outputs/**` |
| admin-service | 8085 | `/api/v1/admin/**` 中除认领及申诉以外的路径 |
| stats-service | 8086 | `/api/v1/stats/**` |

七个服务均可通过各自可执行 JAR 独立运行，默认监听回环地址，健康入口是 `/actuator/health`。

## 已实现的只读接口

| 接口 | 服务 | 说明 |
| --- | --- | --- |
| `GET /api/v1/scholars/{id}` | scholar-service | 学者门户：档案、研究领域、四类成果计数与 `panelStatus`；样例见 [页面 03](./scholar-service/docs/页面03-学者门户-接口说明.md) |
| `GET /api/v1/outputs/{id}` | output-service | 四类成果详情（论文/专利/项目/获奖）与署名、机构、领域、公开来源；样例见 [页面 04](./output-service/docs/页面04-成果详情-接口说明.md) |
| `GET /api/v1/outputs/{id}/related` | output-service | 相关成果，最多 10 条，`basis=publicTitleAndKeywords` |
| `GET /api/v1/outputs/{id}/source-completeness` | output-service | 来源数量与缺失字段，`ruleVersion` 标识口径版本 |

样本数据脚本：`services/output-service/docs/sample-data.sql`（标识取 900xxx 段，可重复执行）。

默认端口被占用时，可设置对应的 `ASP_<服务>_PORT`，并在网关的启动终端设置 `ASP_<服务>_URL` 指向新端口。
Vite 的网关地址由 `ASP_GATEWAY_URL` 覆盖，验收脚本可通过 `ASP_WEB_URL` 和 `ASP_SCHOLAR_URL` 指定实际入口。
Vite 可用 `npm run dev --workspace @asp/web -- --host 127.0.0.1 --port 15173 --strictPort` 指定端口。

网关返回 502 时，检查路由地址及下游健康入口。学者服务的 `db` 为 DOWN 时，检查 `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD` 与 Compose 配置是否匹配。
`elasticsearch` 为 DOWN 时，检查 `ASP_ES_ENDPOINT` 和 ES 集群健康状态。独立运行原有 `asp-core` 时同样默认占用 8080。参见 [asp-core 启动说明](./asp-core/README.md)。

| 模块 | 职责 | 依赖的存储 |
| --- | --- | --- |
| `commons/` | 共享内核：统一响应、异常体系、TraceId、审计、工具类 | — |
| `gateway/` | 统一入口：路由、鉴权校验、可信身份与 TraceId 注入 | 认证服务 HTTP |
| `auth-service/` | 账号、有效角色与权限聚合、JWT、刷新会话、限流与审计 | MySQL, Redis |
| `scholar-service/` | 学者档案、机构、门户、**认领申请与审核** | MySQL, Redis |
| `output-service/` | 学术成果（论文/专利/项目/获奖）、成果-学者关系、纠错 | MySQL |
| `search-service/` | 检索、分面过滤、排序打分、搜索联想、检索日志 | ES, Redis |
| `stats-service/` | 排行榜、机构/领域统计、合作网络、热点时序、推荐 | ES, MySQL（只读） |
| `admin-service/` | 采集任务管理、数据源配置、治理工作台、审计日志 | MySQL, Redis |

## 分层与依赖

```text
api  →  application  →  domain  ←  infrastructure
```

- `api`：Controller + DTO，**不含业务逻辑**
- `application`：用例编排、事务边界、事件发布
- `domain`：实体、值对象、领域服务、仓储接口 —— **零框架依赖**（不得 import Spring/JPA/ES Client）
- `infrastructure`：仓储实现、MQ、ES、外部客户端、配置

## 约定

- 表名前缀按服务域隔离：`sch_` `out_` `clm_` `col_` `sys_` `sta_`，**禁止跨服务直接访问对方表**
- 服务间只通过 `contracts/` 契约通信，禁止共享 `infrastructure` 代码
- 数据库变更分层执行：`infra/db/migration` 是全库基线（当前 `V1__baseline.sql`）；服务只在自己的 `src/main/resources/db/migration/` 追加本域前缀表的增量，不重复创建基线表
- 每个服务必须提供 `README.md`（职责、依赖、启动方式、环境变量）与 `Dockerfile`
- 一致性：写业务表与 `msg_outbox` 在同一本地事务内（见设计文档 ADR-004）
