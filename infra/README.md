# infra/ — 基础设施与部署

> 当前已落地：`compose/docker-compose.dev.yml` 本地中间件编排、`db/migration/V1__baseline.sql` 全库基线、`compose/elasticsearch/Dockerfile` 带 IK/Pinyin 的 ES 镜像。五个核心容器已在本地实跑健康；K8s、Terraform、CodeArts 与监控配置仍为规划目录，不写成已运行。

本地与云端拓扑**组件等价、配置驱动**：切换环境只改配置，不改代码。

| 目录 | 内容 | 当前状态 |
| --- | --- | --- |
| `compose/` | `docker-compose.dev.yml` + ES Dockerfile | 已落地：MySQL 3307、Flyway 基线、ES 8.15.3（IK + Pinyin）、Redis、RabbitMQ、S3Mock；Kibana 为 `observability` profile |
| `db/migration/` | 全库基线迁移 | 已落地：`V1__baseline.sql` 36 表基线；Compose 一次性 Flyway 建立 BASELINE 1 |
| `docker/` | 基础镜像与通用 Dockerfile 片段 | 规划；服务镜像随代码阶段建立 |
| `k8s/` | K8s / CCE 清单（Deployment / Service / Ingress / ConfigMap / CronJob / HPA） | 规划；一期先本地 Compose，二期上 CCE |
| `terraform/` | 华为云资源 IaC（VPC / RDS / CSS / DCS / OBS / CCE / SWR / DMS） | 规划；资源开通后落代码 |
| `codearts/` | CodeArts 流水线定义与说明（Repo → Check → Build → Test → Deploy） | 规划 |
| `monitoring/` | Prometheus / Grafana / Loki 配置与看板 | 规划；本地暂不启用 |

## 云-本地组件对照

| 能力 | 云端（华为云） | 本地等价 |
| --- | --- | --- |
| 容器编排 | CCE (K8s) | Docker Compose |
| 关系库 | RDS for MySQL 8.0 | `mysql:8.0.45`，宿主 3307 |
| 检索 | CSS（Elasticsearch 8.x） | `elasticsearch:8.15.3` + IK + Pinyin |
| 缓存 | DCS for Redis | `redis:7` |
| 对象存储 | OBS | S3Mock（S3 兼容 API） |
| 消息队列 | DMS for RabbitMQ | `rabbitmq:3.13` |
| 镜像仓库 | SWR | 本地构建 / 本地 registry |

> 本地对象存储使用 S3Mock，原因是 MinIO 社区版已停止发布预编译二进制与 Docker 镜像；云端 OBS 不变，业务代码只依赖 S3 API。详见 `docs/07-部署与运维/README.md` §4.3。

## 约定

- **无密钥入库**：所有凭证通过 `.env`（本地）/ CCE 密钥或 KMS（云端）注入，命名 `ASP_*`；
- **不做手工改配置**：云端资源变更必须落到 `terraform/`，K8s 变更必须落到 `k8s/`；
- 每个 Deployment 必须配置 `readinessProbe` / `livenessProbe` / `resources.limits`；
- 采集合规参数（限速、并发、User-Agent）通过 ConfigMap 注入，便于审计；
- 本地编排只用于开发与演示，不承载生产流量；ES 关闭 Security，云端必须开启认证与 TLS。

## 启动与验证

```powershell
Copy-Item .env.example .env
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env up -d --build
docker compose -f infra/compose/docker-compose.dev.yml ps
docker compose -f infra/compose/docker-compose.dev.yml ps -a flyway
```

`flyway` 为 `Exited (0)` 表示 BASELINE 1 已建立。详细初始化、ES 模板、索引别名与故障排查见 [`docs/07-部署与运维/README.md`](../docs/07-部署与运维/README.md)。
