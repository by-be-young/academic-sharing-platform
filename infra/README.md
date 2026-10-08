# infra/ — 基础设施与部署

> 本页是目标规划；当前 Compose/Docker/K8s 与 CodeArts 流水线尚未落地，
> 不将 make up、迁移或自动部署当现有入口。文档检查的本地/CI 命令见 scripts/README.md。

本地与云端拓扑**组件等价、配置驱动**：切换环境只改配置，不改代码。

| 目录 | 内容 | 说明 |
| --- | --- | --- |
| `compose/` | `docker-compose.yml` | 本地一键全栈：MySQL / Elasticsearch / Redis / RabbitMQ / MinIO / Kibana / Prometheus |
| `docker/` | 基础镜像与通用 Dockerfile 片段 | 统一多阶段构建、非 root 用户、健康检查 |
| `k8s/` | K8s / CCE 清单（Deployment / Service / Ingress / ConfigMap / CronJob / HPA） | 一期可先用 ECS + Compose，二期上 CCE |
| `terraform/` | 华为云资源 IaC（VPC / RDS / CSS / DCS / OBS / CCE / SWR / DMS） | 环境可重建，避免"手工点出来的环境" |
| `codearts/` | CodeArts 流水线定义与说明（Repo → Check → Build → Test → Deploy） | 对应任务书全流程要求 |
| `monitoring/` | Prometheus / Grafana / Loki 配置与看板 | 指标、日志、追踪与告警规则 |

## 云-本地组件对照

| 能力 | 云端（华为云） | 本地等价 |
| --- | --- | --- |
| 容器编排 | CCE (K8s) | Docker Compose |
| 关系库 | RDS for MySQL 8.0 | `mysql:8.0` |
| 检索 | CSS（Elasticsearch 8.x） | `elasticsearch:8.x` |
| 缓存 | DCS for Redis | `redis:7` |
| 对象存储 | OBS | MinIO（S3 兼容） |
| 消息队列 | DMS for RabbitMQ | `rabbitmq:3.13` |
| 镜像仓库 | SWR | 本地构建 / 本地 registry |

## 约定

- **无密钥入库**：所有凭证通过 `.env`（本地）/ CCE 密钥或 KMS（云端）注入，命名 `ASP_*`；
- **不做手工改配置**：云端资源变更必须落到 `terraform/`，K8s 变更必须落到 `k8s/`；
- 每个 Deployment 必须配置 `readinessProbe` / `livenessProbe` / `resources.limits`；
- 采集合规参数（限速、并发、User-Agent）通过 ConfigMap 注入，便于审计。
