# 本地开发中间件

本页介绍 `docker-compose.dev.yml`，仅启动中间件。需要同时运行前端、网关、业务服务和数据面时，使用[第二阶段全栈](../../docs/07-部署与运维/README.md#32-全栈联调)。首阶段复现使用[隔离验收编排](acceptance/README.md)。

## 启动

在仓库根执行：

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env up -d --build
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env ps
```

MySQL 数据卷为空时自动执行 `infra/db/migration/V1__baseline.sql` 建立 36 表基线；MySQL 健康后一次性 `flyway` 服务建立 `flyway_schema_history` 的 BASELINE 1，随后执行 [V3 管理状态表迁移](../db/migration/V3__admin_governance_state.sql)。MySQL 映射到宿主机 `3307`，避免与本机 MySQL80 的 `3306` 冲突；如使用本机 MySQL，把 `.env` 的 `ASP_DB_PORT` 改为 `3306`。

## 服务与端口

| 服务 | 宿主端口 | 用途 | 健康检查 |
| --- | --- | --- | --- |
| MySQL 8.0.45 | 3307 | 业务事实库 | `mysqladmin ping` |
| Flyway 10 | — | 记录基线、执行增量 | `flyway_schema_history` |
| Elasticsearch 8.15.3 + IK + Pinyin | 9200 | 检索与分词 | `/_cluster/health` |
| Kibana 8.15.3 | 5601 | 索引与查询调试；`observability` profile | `api/status` |
| Redis 7 | 6379 | 缓存、限流、幂等 | `redis-cli ping` |
| RabbitMQ 3.13 | 5672 / 15672 | 事件与任务消息 | `rabbitmq-diagnostics ping` |
| S3Mock | 9000 / 9001 | 原始快照、S3 兼容对象存储 | `http://localhost:9000/` |

## 初始化检查

```powershell
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env ps
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env ps -a flyway
curl.exe http://localhost:9200/_cluster/health
curl.exe http://localhost:9200/_cat/plugins
curl.exe http://localhost:9000/
```

`/_cat/plugins` 应同时出现 `analysis-ik` 与 `analysis-pinyin`；`flyway` 容器应为 `Exited (0)`。ES 模板写入见 `docs/07-部署与运维/README.md`。

## 停止与重置

```powershell
# 停止，保留数据卷
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env down

# 删除容器与数据卷，重新执行基线（会丢失本地数据）
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env down -v
```

## 约定

- 所有凭证从 `.env` 注入，`ASP_*` 命名；本文件中的默认值仅用于本地开发。
- 镜像版本与插件版本必须成对升级；升级 ES 时同步替换 `elasticsearch/` 下的 IK/Pinyin 8.15.3 zip，并修改 Dockerfile 的 ES 基础镜像版本。
- 本机已运行的 MySQL80 不会被子 compose 停止；两套数据库互不影响。
- ECS 使用[单机部署编排](../deploy/docker-compose.yml)，操作步骤见[运维手册](../../docs/07-部署与运维/README.md#8-云端部署顺序)。

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-12-29 | 吴昌骏 | 补充联调与验收入口，统一开发环境配置文件和迁移说明 |
