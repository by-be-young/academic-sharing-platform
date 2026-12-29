# infra/ — 基础设施与部署

从仓库根执行命令。日常开发只需中间件，联调使用独立全栈，课程演示部署在单台 Linux ECS。各环境的项目名、配置文件和数据卷独立。

| 场景 | 编排与入口 | 运行范围 |
| --- | --- | --- |
| 本地中间件 | [开发编排](compose/docker-compose.dev.yml) · [启动与端口](compose/README.md) | MySQL、ES、Redis、RabbitMQ、S3Mock，另有一次性 Flyway 和可选 Kibana |
| 全栈联调 | [第二阶段编排](compose/stage2/compose.yaml) · [启动脚本](../scripts/stage2.py) | `scholaris-stage2`，14 个服务，默认入口 `http://127.0.0.1:18080` |
| ECS 演示 | [部署编排](deploy/docker-compose.yml) · [部署脚本](deploy/deploy.sh) | `scholaris`，14 个服务，Nginx 提供 HTTP 跳转和 HTTPS 入口 |
| 首阶段验收复现 | [隔离验收说明](compose/acceptance/README.md) | 使用固定的历史输入与独立卷 |

## 构建与检查

- [镜像与编排检查](docker/check_compose.py)读取三套现行编排的样例配置，检查 Dockerfile、Java 模块和挂载源。执行 `python infra/docker/check_compose.py`，无需启动 Docker 引擎。
- [离线检查](docker/check.sh)通过 `bash infra/docker/check.sh` 同时验证编排、监控和备份策略，[GitHub Actions](../.github/workflows/stage2.yml) 使用相同入口。
- [HTTP 巡检](monitoring/probe.py)从 Web 入口检查首页和网关。联调环境启动后执行 `python infra/monitoring/probe.py --stage2`，额外验证统计响应。
- [容器巡检](monitoring/containers.py)按服务清单核对运行状态、CPU 和内存。[定期备份](deploy/backup.py)保留 7 个日备与 4 个周备。配置方式见[运维手册](../docs/07-部署与运维/README.md#53-持续巡检与资源告警)。
- [迁移说明](db/migration/README.md)区分开发环境的 Flyway 迁移和全栈空卷初始化。已有卷升级前先备份。

## 后续扩容

一期由 Compose 管理容器。采用 CCE 或 Terraform 时再建立集群清单和云资源配置目录。迁移前需明确持久卷共享方式、服务发现、就绪与存活探针、资源限额，以及存量资源的归属和状态托管方式。监控平台与告警规则在接入指标采集后配置。

后续托管服务对应关系为 MySQL → RDS、Elasticsearch → CSS、Redis → DCS、RabbitMQ → DMS、对象存储 → OBS、镜像仓库 → SWR。云资源变更在 Terraform 中维护。CCE 的 Deployment 配置就绪探针、存活探针和资源限额，采集限速、并发和 User-Agent 通过 ConfigMap 注入。密钥单独管理。

启动、健康检查、备份恢复和发布步骤见[部署与运维](../docs/07-部署与运维/README.md)。

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-12-29 | 吴昌骏 | 区分开发、隔离联调与 ECS 部署，补充编排检查和巡检入口 |
