# Java 服务本地启动

`services/pom.xml` 使用 JDK 25，聚合七个可启动模块、公共 HTTP 组件 `commons` 和原有 [asp-core](./asp-core/README.md)。以下联调使用 Docker Compose v2 或更高版本、JDK 25、Node ≥ 20 与 npm。Web、网关和服务在宿主机运行，中间件运行在 Compose 中。

## 1. 启动中间件

在仓库根目录启动 Compose。

```powershell
docker compose -f infra/compose/docker-compose.dev.yml up -d --wait --wait-timeout 240 mysql elasticsearch redis rabbitmq s3mock
docker compose -f infra/compose/docker-compose.dev.yml run --rm flyway
docker compose -f infra/compose/docker-compose.dev.yml ps
```

预期五个核心容器均为 `healthy`，Flyway 输出 schema 版本 `1`。S3 兼容存储使用当前 Compose 的 S3Mock。首次运行需要获取镜像并构建含 IK/Pinyin 的 Elasticsearch 镜像。

默认配置可直接联调。自定义中间件配置时，可加 `--env-file .env`，并在启动 Java 进程的终端同样设置相关 `ASP_*` 环境变量。Compose 的 env 文件只在 Compose 内生效。宿主 MySQL 映射端口由 `ASP_DB_DEV_PORT` 控制，改动后同步调整 JDBC URL 端口。

## 2. 构建与启动服务

在 `services/` 目录执行指定验收构建，随后构建全量模块。

```powershell
.\mvnw.cmd -pl 'gateway,auth-service,scholar-service' -am verify
.\mvnw.cmd verify
```

macOS/Linux 用 `sh mvnw` 替换 `.\mvnw.cmd`。构建后从 `services/` 开四个终端，依次运行以下命令，每个终端运行一条。

```powershell
java -jar scholar-service/target/scholar-service-0.1.0-SNAPSHOT.jar
java -jar search-service/target/search-service-0.1.0-SNAPSHOT.jar
java -jar auth-service/target/auth-service-0.1.0-SNAPSHOT.jar
java -jar gateway/target/gateway-0.1.0-SNAPSHOT.jar
```

| 模块 | 默认端口 | 网关转发路径（均以 `/api/v1` 为前缀） | 就绪检查 |
| --- | --- | --- | --- |
| [gateway](./gateway/README.md) | 8080 | 外部入口 | 学者服务、检索服务均就绪 |
| [auth-service](./auth-service/README.md) | 8081 | `/auth/**` | 服务进程 |
| [scholar-service](./scholar-service/README.md) | 8082 | `/ping`、`/scholars/**`、`/claims/**`、`/claim-evidence/**`、`/claim-appeals/**`、`/admin/claims/**`、`/admin/claim-appeals/**` | MySQL 执行 `SELECT 1` |
| [search-service](./search-service/README.md) | 8083 | `/search/**` | Elasticsearch 集群为 green 或 yellow |
| [output-service](./output-service/README.md) | 8084 | `/outputs/**` | 服务进程 |
| [admin-service](./admin-service/README.md) | 8085 | `/admin/collection/**`、`/admin/governance/**`、`/admin/audit`、`/admin/accounts/**` | 服务进程 |
| [stats-service](./stats-service/README.md) | 8086 | `/stats/**` | 服务进程 |

成果、管理和统计模块可按各自 README 独立启动。七个模块都提供 `GET /health/live` 和 `GET /health/ready`。有依赖不可用时就绪接口返回 HTTP 503 和组件状态。默认监听 `127.0.0.1`。`asp-core` 也默认占用 8080，同时启动时为它单独设置 `ASP_SERVER_PORT`。

| 环境变量 | 用途 |
| --- | --- |
| `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT` | 对应 Java 进程的监听地址与端口 |
| `ASP_AUTH_SERVICE_URL`、`ASP_SCHOLAR_SERVICE_URL`、`ASP_SEARCH_SERVICE_URL`、`ASP_OUTPUT_SERVICE_URL`、`ASP_ADMIN_SERVICE_URL`、`ASP_STATS_SERVICE_URL` | 网关使用的完整上游 origin，默认按表连接本机 |
| `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD` | 学者服务的 JDBC 地址及应用账号，默认匹配本地 Compose |
| `ASP_ES_ENDPOINT`、`ASP_ES_USER`、`ASP_ES_PASSWORD` | 检索与门户读取公开 ES 投影的地址及可选基本认证，默认连接本地 9200 |
| `ASP_OUTPUT_REFERENCES`、`ASP_OUTPUT_COMPLETENESS_RULE_VERSION` | 成果服务使用的公开参考快照路径及来源完整度规则版本 |
| `ASP_GATEWAY_URL`、`ASP_WEB_URL` | 分别为 Vite 的网关地址、冒烟脚本的 Web 地址 |

网关去除请求中的 `X-User-*` 与转发身份头，请求日志包含方法、HTTP 状态、耗时和 `traceId`。`X-Trace-Id` 接受 1～64 位 ASCII 字母、数字、短横线、下划线；空值或不合法时生成新值。框架错误提供 `code/message/details/traceId`，连接失败映射 HTTP 502，网关等待上游响应超时映射 HTTP 503。路由表为后续鉴权与限流保留统一入口，本阶段业务操作由后续任务实现。

## 3. 运行联合冒烟检查

首次启动前端时，在仓库根目录用 `npm ci` 安装依赖。启动 Vite 后另开终端运行冒烟。

```powershell
npm run dev --workspace @asp/web -- --host 127.0.0.1 --strictPort
```

从仓库根目录验证网关及经 Vite 的完整链路。

```powershell
curl.exe -i -H "Accept: application/json" -H "X-Trace-Id: c1-01-local" http://127.0.0.1:8080/api/v1/ping
node services/smoke-local.mjs
```

`curl.exe` 在 macOS/Linux 对应 `curl`。显式请求 JSON 时，ping 返回 HTTP 200、`X-Trace-Id: c1-01-local` 和 `{"code":0,"message":"OK","data":"pong","traceId":"c1-01-local"}`。默认请求返回冻结探针约定的 `text/plain` 和 `pong`。脚本经 Vite 验证 JSON 和纯文本 ping、网关和下游的 404 错误信封，并用一次 Web → 网关的就绪请求触发学者服务的 MySQL 检查与检索服务的 ES 检查。

Windows 复测的命令输出及截图见 [C1-01 复测证据](../docs/06-测试/证据/20261202-c1-01-a/README.md)。

## 故障定位

- 网关或 Vite 返回连接失败时，先检查前一步进程是否已监听。分别访问 `http://127.0.0.1:8080/health/live` 和 `http://127.0.0.1:8082/health/live`。
- 网关就绪返回 503 时，查看响应中的 `scholar` 和 `search`，再分别访问对应服务的 `/health/ready`。核对应用账号、宿主映射端口和 Elasticsearch 集群状态。
- Compose 等待超时时，使用 `docker compose -f infra/compose/docker-compose.dev.yml ps -a` 和 `docker compose -f infra/compose/docker-compose.dev.yml logs --tail 80 <服务名>` 定位失败容器。
- 默认端口冲突时，先确认占用进程，再设置对应服务的 `ASP_SERVER_PORT`，同步调整网关上游或 Vite 目标。联调结束可用 Ctrl+C 停止宿主进程，再在仓库根执行 `docker compose -f infra/compose/docker-compose.dev.yml down` 保留数据卷。

Java 后续业务层按 `api → application → domain ← infrastructure` 划分。跨服务通过契约通信。数据库基线与增量迁移规则见 [infra/db/migration](../infra/db/migration/README.md)，生产部署边界见[架构设计](../docs/01-项目框架与架构设计.md)。
