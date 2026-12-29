# 部署与运维

> 本地开发、隔离联调与单台 ECS 演示环境共用本手册。命令从仓库根目录执行。编排和脚本入口见[基础设施目录](../../infra/README.md)。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 建立本地与云端部署基线：中间件编排、初始化顺序、健康检查、备份恢复与故障排查 |
| v1.1 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 补本地 Compose 实跑结果与 Flyway 一次性基线服务；同步 ES 模板、索引、别名与同义词查询期口径 |
| v1.2 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 明确 36 表为业务表基线，不含 `flyway_schema_history`；同步最终复核计数 |
| v1.3 | 2026-12-29 | 吴昌骏 | 补齐第二阶段全栈、单 ECS 部署、离线检查与 HTTP 巡检 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-30 | 吴昌骏 | 建立部署与运维基线；补本地 Compose、ES/IK/Pinyin、MySQL 3307 端口与 Flyway 执行规则 |
| 2026-11-30 | 吴昌骏 | 补本地实跑：五个核心容器健康、36 表/267 列/30 CHECK、三份 ES 模板与索引、Flyway BASELINE 1；版本升 v1.1 |
| 2026-11-30 | 吴昌骏 | 明确业务表与 Flyway 历史表分计；版本升 v1.2 |
| 2026-12-29 | 吴昌骏 | 区分开发迁移与全栈空卷初始化，更新构建、发布、备份恢复和巡检命令 |

## 1. 环境与拓扑

| 环境 | 入口 | 组件和用途 |
| --- | --- | --- |
| 本地开发 | [开发编排](../../infra/compose/docker-compose.dev.yml) | 五个核心中间件、一次性 Flyway 和可选 Kibana。适合单独启动业务模块 |
| 隔离联调 | [全栈编排](../../infra/compose/stage2/compose.yaml) | 14 个服务，Web 仅绑定本机回环地址。使用独立的项目名、密钥和数据卷 |
| 一期云端 | [单 ECS 编排](../../infra/deploy/docker-compose.yml) | 14 个服务，Nginx 对外提供 HTTP 与 HTTPS，数据库、检索、缓存和消息队列只在容器网络内访问 |

两套全栈均含 Web、网关、六个业务服务、ETL、统计发布器、MySQL、ES、Redis 和 RabbitMQ。开发编排中的 S3Mock、Kibana 和 Flyway 独立于全栈。首阶段历史环境见[隔离验收](../../infra/compose/acceptance/README.md)。

开发编排的宿主机端口如下。

| 服务 | 本地端口 | 说明 |
| --- | --- | --- |
| MySQL | 3307 | 避开本机 MySQL80 的 3306；容器内仍为 3306 |
| Elasticsearch | 9200 | HTTP；单节点，安全认证关闭，仅本地 |
| Kibana | 5601 | 连接本地 ES |
| Redis | 6379 | 无密码，仅本地 |
| RabbitMQ | 5672 / 15672 | AMQP / 管理台 |
| S3Mock | 9000 / 9001 | S3 API / HTTPS |

## 2. 配置

开发编排使用根目录 `.env`，联调使用 `.stage2.local/runtime.env`，ECS 使用 `infra/deploy/.env`。各环境单独维护 `ASP_*` 变量。以下配置仅适用于开发编排。

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
# 按本地实际情况修改；至少确认 ASP_DB_PORT 与 ASP_DB_PASSWORD
```

关键变量：

| 变量 | 本地默认 | 用途 |
| --- | --- | --- |
| `ASP_DB_HOST` / `ASP_DB_PORT` | `localhost` / `3307` | MySQL 连接 |
| `ASP_DB_NAME` / `ASP_DB_USER` / `ASP_DB_PASSWORD` | `asp` / `asp` / `asp_dev_password` | 业务库与账号 |
| `ASP_ES_ENDPOINT` | `http://localhost:9200` | ES 连接 |
| `ASP_REDIS_HOST` / `ASP_REDIS_PORT` | `localhost` / `6379` | 缓存 |
| `ASP_MQ_HOST` / `ASP_MQ_PORT` | `localhost` / `5672` | RabbitMQ |
| `ASP_OSS_ENDPOINT` | `http://localhost:9000` | S3Mock / OBS |
| `ASP_OSS_BUCKET_RAW` | `asp-raw-snapshot` | 原始快照桶 |

保管好环境文件和对应数据卷。仓库、日志和制品只保留样例配置，不包含实际凭证、私钥或展开后的 Compose 配置。

## 3. 本地启动

安装 Docker Compose v2 或更高版本。在引擎启动前，可用 `python infra/docker/check_compose.py` 检查三套编排的配置、Dockerfile、模块和挂载路径。启动容器需要 Docker 引擎可用。

### 3.1 开发中间件

```powershell
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env up -d --build
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env ps
```

首次启动会拉取镜像并构建带 IK/Pinyin 的 Elasticsearch 镜像。构建失败时先看 `docker compose -f infra/compose/docker-compose.dev.yml --env-file .env logs elasticsearch` 和构建输出，确认插件包与 ES 版本一致。

### 3.2 全栈联调

使用 JDK 25、Node 24、Python 3.12 和 Docker，版本与[持续集成工作流](../../.github/workflows/stage2.yml)对齐。Windows PowerShell 首次构建和启动如下。

```powershell
npm ci
npm run build
Push-Location services
.\mvnw.cmd -B -ntp package -DskipTests
Pop-Location
python scripts/stage2.py init
python scripts/stage2.py config
python scripts/stage2.py build
python scripts/stage2.py up
python scripts/stage2.py ps
python infra/monitoring/probe.py --stage2
```

Linux 在 `npm ci` 后执行 `make build`、`make up`，再运行同一巡检命令。打包步骤跳过 Java 单测，完整验证见[持续集成工作流](../../.github/workflows/stage2.yml)。

[联调脚本](../../scripts/stage2.py)首次执行 `init` 时生成配置，再次执行保留原值。`build` 按[构建清单](../../infra/compose/stage2/Dockerfile.dockerignore)收集 JAR、前端产物、数据面源码和映射。默认访问 [本机首页](http://127.0.0.1:18080/)。自定义 `ASP_WEB_PORT` 时，给巡检命令追加实际入口地址。查看最近日志用 `python scripts/stage2.py logs`，停止并保留卷用 `python scripts/stage2.py down`。

## 4. 初始化顺序

### 4.1 MySQL 基线

Compose 的 MySQL 在**数据卷为空**时自动执行 `infra/db/migration/V1__baseline.sql`。数据卷已存在时不会重复执行；需要重建时使用 `down -v`，确认本地数据可丢弃后再执行。

使用本机 MySQL 时，手工执行基线：

```powershell
mysql -h 127.0.0.1 -P 3306 -u root -p -e "CREATE DATABASE IF NOT EXISTS asp CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
mysql -h 127.0.0.1 -P 3306 -u root -p asp -e "source infra/db/migration/V1__baseline.sql"
```

开发编排挂载 [infra/db/migration](../../infra/db/migration/README.md)。MySQL 就绪后，一次性 `flyway` 服务对已有基线的库记录 BASELINE 1，随后执行尚未应用的增量，包括创建 `adm_governance_state` 的 V3。检查容器退出码和迁移历史。

```powershell
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env ps -a flyway
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env exec mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -u"$MYSQL_USER" "$MYSQL_DATABASE" -e "SELECT version,type,success FROM flyway_schema_history ORDER BY installed_rank"'
```

联调和 ECS 的 MySQL 空卷按挂载名 01～04 依次执行 V1 基线、学者服务 V2、管理状态 V3、成果服务 V3。两份 V3 分属不同目录。全栈使用容器初始化脚本，已有卷重启不会重放。升级已有库前先备份，对照[迁移说明](../../infra/db/migration/README.md)核实已执行脚本。

### 4.2 Elasticsearch 模板与索引

```powershell
$es = "http://localhost:9200"
Invoke-RestMethod -Method Put -Uri "$es/_index_template/asp_outputs" -ContentType "application/json" -InFile "docs/05-构件设计/database/es/mappings/asp_outputs.template.json"
Invoke-RestMethod -Method Put -Uri "$es/_index_template/asp_scholars" -ContentType "application/json" -InFile "docs/05-构件设计/database/es/mappings/asp_scholars.template.json"
Invoke-RestMethod -Method Put -Uri "$es/_index_template/asp_institutions" -ContentType "application/json" -InFile "docs/05-构件设计/database/es/mappings/asp_institutions.template.json"
```

模板使用 `synonyms_path: analysis/synonyms.txt`，本地文件由 Compose 挂载到 ES 配置目录。同义词 `synonym_graph` 只挂在查询分析器；修改 `data/seeds/synonyms.txt` 后刷新三个索引的搜索分析器：

```powershell
Invoke-RestMethod -Method Post -Uri "$es/asp_outputs_v1/_reload_search_analyzers"
Invoke-RestMethod -Method Post -Uri "$es/asp_scholars_v1/_reload_search_analyzers"
Invoke-RestMethod -Method Post -Uri "$es/asp_institutions_v1/_reload_search_analyzers"
```

首次建立物理索引与读别名。模板已内置 `asp_outputs`、`asp_scholars`、`asp_institutions` 三个读别名，索引创建时自动生效，无需再单独 `_aliases` 写入：

```powershell
Invoke-RestMethod -Method Put -Uri "$es/asp_outputs_v1" -ContentType "application/json" -Body '{"settings":{"number_of_replicas":0}}'
Invoke-RestMethod -Method Put -Uri "$es/asp_scholars_v1" -ContentType "application/json" -Body '{"settings":{"number_of_replicas":0}}'
Invoke-RestMethod -Method Put -Uri "$es/asp_institutions_v1" -ContentType "application/json" -Body '{"settings":{"number_of_replicas":0}}'
Invoke-RestMethod -Uri "$es/_cat/aliases?v"
```

单节点本地把副本设为 0；生产环境按模板的副本数创建。索引名带版本，查询只走读别名，切换流程见 `docs/01-项目框架与架构设计.md` §8.5。若索引已存在，切换别名用 `_aliases` 的 `remove` + `add`，不在原索引上改 Mapping。

### 4.3 对象存储

开发环境使用 `adobe/s3mock` 提供 S3 兼容 API。S3Mock 启动时按 `ASP_OSS_BUCKET_RAW` 创建桶，宿主 HTTP 端口为 `9000`。

```powershell
Invoke-RestMethod http://localhost:9000/
```

返回桶列表 XML 即表示 S3 API 可用。S3Mock 不校验 AK/SK，本地 `.env` 中的 `ASP_OSS_ACCESS_KEY` / `ASP_OSS_SECRET_KEY` 只供云端或真实 S3 使用。

### 4.4 消息队列

RabbitMQ 使用默认 vhost `/`，启动时创建 `asp` 用户。交换机、队列与绑定由服务启动时的声明式配置创建，不在管理台手工维护。管理台地址 `http://localhost:15672`。

## 5. 健康检查与验收

### 5.1 开发中间件

```powershell
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env ps
Invoke-RestMethod http://localhost:9200/_cluster/health
Invoke-RestMethod http://localhost:9200/_cat/plugins?v
Invoke-RestMethod http://localhost:9200/_cat/indices?v
```

通过标准如下。

- MySQL `mysqladmin ping` 成功，业务库可连接。36 张业务表、267 列、30 CHECK 是 V1 基线统计，增量表及 `flyway_schema_history` 单独核对；
- `flyway` 容器退出码为 0，迁移历史含 BASELINE 1 和成功的 V3，`adm_governance_state` 存在；
- ES `status` 为 `green` 或单节点副本导致的 `yellow`，主分片全部 `active`；
- `_cat/plugins` 同时列出 `analysis-ik` 与 `analysis-pinyin`；
- 三份索引模板写入成功，`asp_outputs_v1`、`asp_scholars_v1`、`asp_institutions_v1` 创建成功，读别名指向对应索引；
- 写入 `asp_outputs_v1` 后经 `asp_outputs` 别名可检索，查询期同义词与 Pinyin 分析返回预期结果；
- Kibana `api/status` 返回 `available`（Kibana 未启动时此项不纳入核心链路验收）；
- Redis `PING` 返回 `PONG`；
- RabbitMQ `rabbitmq-diagnostics ping` 成功；
- S3Mock `http://localhost:9000/` 返回桶列表，`asp-raw-snapshot` 存在。

开发环境的历史结果见[部署验证记录](./部署验证记录.md)。

### 5.2 全栈入口

`python infra/monitoring/probe.py` 依次检查首页 HTML 和[网关探针](../../contracts/openapi/core.openapi.yaml)的纯文本 `pong`，两项均须返回 HTTP 200。可传入带协议的站点地址，HTTPS 使用系统信任链。联调参数 `--stage2` 还检查合成数据统计概览，要求 `code=0` 且状态为 `not_generated` 或 `ready`。空库可通过连通性检查，数据完整性另行验收。

每项输出路径与结果，连接超时、非 200 或响应内容不符均返回非零。脚本按次执行，持续巡检通过主机定时任务执行。

### 5.3 持续巡检与资源告警

[容器巡检](../../infra/monitoring/containers.py)通过 Compose 配置获取预期服务，核对缺失、退出、健康检查失败及统计缺失。使用 `docker stats` 采集 CPU 和内存占比，CPU 的 100% 对应一个逻辑核。检查失败返回非零，标准错误输出 `ALERT`。各主机可用 `--cpu`、`--memory` 设定告警百分比，达到阈值即告警。未设阈值时仍检查状态并报告资源使用。

```bash
python infra/monitoring/containers.py stage2
python infra/monitoring/containers.py ecs --cpu 180 --memory 90
```

第二条为阈值示例。Linux 主机可在运维账号的 crontab 中配置下列任务。预先设置 `ASP_ROOT` 为仓库根目录、`ASP_PUBLIC_ORIGIN` 为可信 HTTPS 入口、`ASP_BACKUP_DIR` 为仓库外的加密存储目录。账号需有 Docker 权限，Python 3.12 可通过 `python3` 调用。三项任务独立运行，通过 `flock` 避免同一任务重叠。标准输出进入系统日志，异常可按 `user.err` 与任务标签筛选。

```cron
*/5 * * * * cd "$ASP_ROOT" && flock -n .stage-http.lock sh -c 'python3 infra/monitoring/probe.py "$ASP_PUBLIC_ORIGIN" || logger -p user.err -t scholaris-http "HTTP probe failed"' 2>&1 | logger -t scholaris-http
*/5 * * * * cd "$ASP_ROOT" && flock -n .stage-monitor.lock sh -c 'python3 infra/monitoring/containers.py ecs --cpu 180 --memory 90 || logger -p user.err -t scholaris-monitor "Container alert"' 2>&1 | logger -t scholaris-monitor
0 2 * * * cd "$ASP_ROOT" && flock -n .stage-backup.lock sh -c 'python3 infra/deploy/backup.py ecs "$ASP_BACKUP_DIR" || logger -p user.err -t scholaris-backup "Backup failed"' 2>&1 | logger -t scholaris-backup
```

定时任务按主机时区执行。先单次运行确认返回码和日志，再启用计划。可用 `journalctl -t scholaris-monitor -p err` 查看异常。该配置使用主机日志，外部通知需由现有运维平台订阅。

## 6. 日志与故障排查

| 现象 | 首查 | 处理 |
| --- | --- | --- |
| `docker info` 连不上 | Docker Desktop 是否启动 | 启动 Docker Desktop，等待引擎就绪后重试 |
| ES 启动即退出 | `docker compose -f infra/compose/docker-compose.dev.yml --env-file .env logs elasticsearch` | 检查插件压缩包、JVM 内存、`synonyms.txt` 挂载路径 |
| ES `yellow` | `_cat/shards` | 单节点副本为 1 时属预期；本地把副本设为 0，生产保持副本 |
| `unknown tokenizer [ik_max_word]` | `_cat/plugins` | IK 未安装或版本不匹配；重建 ES 镜像 |
| `unknown analyzer [pinyin]` | `_cat/plugins` | Pinyin 未安装或版本不匹配；重建 ES 镜像 |
| MySQL `Access denied` | `.env` 与容器初始化日志 | 确认 `ASP_DB_USER`、`ASP_DB_PASSWORD`；数据卷已初始化时改密码需进容器执行 `ALTER USER` |
| 端口占用 | `Get-NetTCPConnection -LocalPort 3307` | 改 `ASP_DB_DEV_PORT` 或停止占用进程，不要停本机 MySQL80 |
| S3Mock 启动失败 | `docker compose -f infra/compose/docker-compose.dev.yml --env-file .env logs s3mock` | 检查 9000/9001 端口占用与初始桶变量 |
| Kibana 连不上 ES | `docker compose -f infra/compose/docker-compose.dev.yml --env-file .env logs kibana` | 确认 `ELASTICSEARCH_HOSTS` 与 ES 健康状态 |

日志保留：开发环境使用 `docker compose -f infra/compose/docker-compose.dev.yml --env-file .env logs --since 30m <service>`；ECS 使用 Docker `local` 日志驱动，每个容器最多保留 3 个 10 MB 日志文件。日志中不得输出密码、令牌、完整连接串或个人信息。

## 7. 备份与恢复

| 对象 | 频率 | 保留 | 恢复演练 |
| --- | --- | --- | --- |
| MySQL 全量 | 每日 1 次 | 7 个日备份 + 4 个周备份 | 每阶段一次，恢复到临时实例并校验表数、行数与关键约束 |
| ES 索引 | 随 MySQL 重建，不单独作为事实源 | 版本化物理索引保留最近两版 | 通过重建脚本从 MySQL 重建，校验文档数与抽样字段 |
| S3 原始快照 | 随采集批次 | 按数据源许可与保留策略 | 抽取对象校验哈希 |
| 配置与密钥 | 变更时 | 版本化管理 | 在临时环境按 `.env.example` 重建 |

RPO ≤ 24h、RTO ≤ 4h。恢复步骤：停止写入 → 恢复 MySQL 到临时实例 → 校验基线表与迁移历史 → 切连接 → 重建 ES 索引并切读别名 → 抽样验证检索与门户 → 恢复写入。未完成恢复演练前，不把备份标记为可用。

联调项目可用 `python scripts/stage2.py backup` 生成 `.stage2.local/asp.sql`，再次备份会替换该文件。用 `python scripts/stage2.py restore` 在独立的 `scholaris-stage2-drill` 项目恢复，核对表与抽样数据。确认演练卷可以删除后执行 `python scripts/stage2.py stop-drill`。SQL 备份不包含认领材料和统计卷，需分别保管。

### 7.1 定期备份与验证

[备份脚本](../../infra/deploy/backup.py)用容器内业务账号执行一致性逻辑导出，覆盖 MySQL 中的业务事实、事件、来源和配置表。运行 `python3 infra/deploy/backup.py ecs "$ASP_BACKUP_DIR"`，联调环境将 `ecs` 改为 `stage2`。脚本按项目分目录，使用 UTC 日期和 ISO 周命名。备份目录须支持硬链接，限制为运维账号访问。当天与当周共用同一份 SQL，同一周期再次成功执行后更新快照，失败或空文件不替换旧备份。仅在成功后轮换，保留最近 7 个有备份的日期和 4 个有备份的周。另行检查最近备份时间、异机副本、部署配置、口径版本与独立卷。

[隔离恢复演练记录](../06-测试/备份恢复演练记录-20261226.md)提供完整复跑命令、逐表核对和 ES 双索引重建结果。演练只连接新建的合成库，定期归档文件仍需在独立环境抽样恢复。

## 8. 云端部署顺序

1. 在 Linux ECS 准备 Docker、Compose 和 OpenSSL。首次环境初始化可使用 [bootstrap-ecs.sh](../../infra/deploy/bootstrap-ecs.sh)。部署目录需要同一提交的源码、服务 JAR 和 `apps/web/dist`，制品构建命令见 §3.2。
2. 首次从 [ECS 样例](../../infra/deploy/.env.example) 创建 `infra/deploy/.env`，填写 HTTPS 站点源 `ASP_PUBLIC_ORIGIN`、端口和独立密钥。将配套证书链与私钥放入 `infra/deploy/certs/`，文件名为 `fullchain.pem` 和 `privkey.pem`。部署脚本在任一文件缺失时会重新生成一对自签证书，公网入口应预先配齐可信证书。
3. 确认已备份存量数据并核对同名项目的容器后，执行 `bash infra/deploy/deploy.sh`。脚本校验配置、构建镜像、移除该项目孤立容器并等待健康检查及网关就绪。
4. 执行 `bash infra/deploy/smoke.sh` 检查本机 HTTPS 入口、首页、网关和公开检索。该脚本使用回环地址并跳过证书校验。使用可信证书的站点另从外部运行 `python infra/monitoring/probe.py "$ASP_PUBLIC_ORIGIN"`，执行前在该终端设置站点源。
5. 仅更新静态资源时按[前端发布与恢复](./前端静态资源发布与恢复.md)保留旧分片。

当前 ECS 使用本机镜像和 Compose。CCE、Terraform、SWR 与托管数据库属于扩容方案，接入条件见[基础设施目录](../../infra/README.md#后续扩容)。

## 9. 安全与合规

- 开发环境的 ES 端口仅供本机使用。ECS 演示环境关闭 ES 内置认证，端口仅在容器网络可达。后续接入 CSS 时启用认证与 TLS，凭证走 KMS。
- 联调和 ECS 演示环境各自使用名为 `asp` 的业务账号，凭证独立。生产部署按服务拆分账号，分离迁移与运行权限。
- 采集侧遵守单域名 ≤ 1 req/s、并发 ≤ 2、`Crawl-delay` 与 `robots`；密钥只从 `ASP_*` 读取。
- 备份文件加密存储，恢复演练使用脱敏样本；不得把生产数据复制到本地。

## 10. 前端静态资源发布

前端按内容哈希分包，发布须保留旧版本分片并原子替换 `apps/web/dist`，旧页签的导航失败由前端恢复模块兜底；流程与边界见[前端静态资源发布与恢复](前端静态资源发布与恢复.md)。
