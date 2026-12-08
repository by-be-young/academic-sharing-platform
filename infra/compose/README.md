# 本地开发中间件

本目录提供本地一键启动的中间件编排，**不包含业务服务**。业务服务仍按 `services/`、`data-plane/` 各自入口启动。

C1-10 使用包含网关与业务服务的 [独占验收编排](acceptance/README.md)。其项目名、网络和数据卷独立于开发环境。

## 启动

在仓库根执行：

```powershell
Copy-Item .env.example .env
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env up -d
docker compose -f infra/compose/docker-compose.dev.yml ps
```

首次启动会自动执行 `infra/db/migration/V1__baseline.sql` 建立 36 表基线；MySQL 健康后一次性 `flyway` 服务建立 `flyway_schema_history` 的 BASELINE 1。MySQL 映射到宿主机 `3307`，避免与本机 MySQL80 的 `3306` 冲突；如使用本机 MySQL，把 `.env` 的 `ASP_DB_PORT` 改为 `3306`。

## 服务与端口

| 服务 | 宿主端口 | 用途 | 健康检查 |
| --- | --- | --- | --- |
| MySQL 8.0.45 | 3307 | 业务事实库 | 应用账号通过 TCP 执行 `SELECT 1` |
| Flyway 10.22 | — | 一次性基线历史 | `flyway_schema_history` |
| Elasticsearch 8.15.3 + IK + Pinyin | 9200 | 检索与分词 | `/_cluster/health` 至少为 yellow |
| Kibana 8.15.3 | 5601 | 索引与查询调试；`observability` profile | `api/status` |
| Redis 7 | 6379 | 缓存、限流、幂等 | `redis-cli ping` |
| RabbitMQ 3.13 | 5672 / 15672 | 事件与任务消息 | `rabbitmq-diagnostics ping` |
| S3Mock | 9000 / 9001 | 原始快照、S3 兼容对象存储 | `http://localhost:9000/` |

## 初始化检查

Web、网关与存储的联合启动和冒烟检查见 [services README](../../services/README.md)。

```powershell
docker compose -f infra/compose/docker-compose.dev.yml ps
docker compose -f infra/compose/docker-compose.dev.yml ps -a flyway
curl.exe http://localhost:9200/_cluster/health
curl.exe http://localhost:9200/_cat/plugins
curl.exe http://localhost:9000/
```

`/_cat/plugins` 应同时出现 `analysis-ik` 与 `analysis-pinyin`；`flyway` 容器应为 `Exited (0)`。ES 模板写入见 `docs/07-部署与运维/README.md`。

## 停止与重置

```powershell
# 停止，保留数据卷
docker compose -f infra/compose/docker-compose.dev.yml down

# 删除容器与数据卷，重新执行基线（会丢失本地数据）
docker compose -f infra/compose/docker-compose.dev.yml down -v
```

## 约定

- 所有凭证从 `.env` 注入，`ASP_*` 命名；本文件中的默认值仅用于本地开发。
- 镜像版本与插件版本必须成对升级；升级 ES 时同步替换 `elasticsearch/` 下的 IK/Pinyin 8.15.3 zip，并修改 Dockerfile 的 ES 基础镜像版本。
- 本机已运行的 MySQL80 不会被子 compose 停止；两套数据库互不影响。
- 生产环境不使用本编排，按 `docs/07-部署与运维/README.md` 的云端映射执行。
