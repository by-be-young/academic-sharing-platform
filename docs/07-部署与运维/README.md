# 部署与运维

> 适用范围：本地开发、课程演示环境与云端部署的共同基线。当前仓库已提供本地中间件编排；业务服务、K8s 清单、Terraform 与 CodeArts 流水线随代码阶段落地，不在本文件宣称已运行。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 建立本地与云端部署基线：中间件编排、初始化顺序、健康检查、备份恢复与故障排查 |
| v1.1 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 补本地 Compose 实跑结果与 Flyway 一次性基线服务；同步 ES 模板、索引、别名与同义词查询期口径 |
| v1.2 | 2026-11-30 | 吴昌骏 / 吴昌骏 | 明确 36 表为业务表基线，不含 `flyway_schema_history`；同步最终复核计数 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-30 | 吴昌骏 | 建立部署与运维基线；补本地 Compose、ES/IK/Pinyin、MySQL 3307 端口与 Flyway 执行规则 |
| 2026-11-30 | 吴昌骏 | 补本地实跑：五个核心容器健康、36 表/267 列/30 CHECK、三份 ES 模板与索引、Flyway BASELINE 1；版本升 v1.1 |
| 2026-11-30 | 吴昌骏 | 明确业务表与 Flyway 历史表分计；版本升 v1.2 |

## 1. 环境与拓扑

平台采用**组件等价、配置驱动**的两套环境：本地用于开发与课程演示，云端用于最终部署。切换环境只改配置，不改代码。

| 能力 | 本地开发 | 云端目标 | 当前状态 |
| --- | --- | --- | --- |
| 容器编排 | Docker Compose | 华为云 CCE（K8s） | 本地编排已提供；CCE 清单待代码阶段 |
| 关系库 | MySQL 8.0.45，宿主端口 3307 | RDS for MySQL 8.0 | 本地容器已运行并健康；36 张业务表已建；RDS 待开通 |
| 检索 | Elasticsearch 8.15.3 + IK + Pinyin | CSS（Elasticsearch 8.x） | 本地容器已运行并健康；插件、模板、索引与别名已验证；CSS 待开通 |
| 缓存 | Redis 7 | DCS for Redis | 本地容器已运行并健康 |
| 消息队列 | RabbitMQ 3.13 | DMS for RabbitMQ | 本地容器已运行并健康 |
| 对象存储 | S3 兼容（S3Mock） | OBS | 本地容器已运行并健康；OBS 待开通 |
| 可视化调试 | Kibana 8.15.3 | CSS 控制台 / Kibana | 可选 profile `observability`；本地未启动，不影响核心链路 |
| 镜像仓库 | 本地 Docker | SWR | 待代码阶段 |

端口约定：

| 服务 | 本地端口 | 说明 |
| --- | --- | --- |
| MySQL | 3307 | 避开本机 MySQL80 的 3306；容器内仍为 3306 |
| Elasticsearch | 9200 | HTTP；单节点，安全认证关闭，仅本地 |
| Kibana | 5601 | 连接本地 ES |
| Redis | 6379 | 无密码，仅本地 |
| RabbitMQ | 5672 / 15672 | AMQP / 管理台 |
| S3Mock | 9000 / 9001 | S3 API / HTTPS |

## 2. 配置

所有凭证从 `.env` 注入，统一 `ASP_*` 命名。仓库只保留 `.env.example`，`.env` 不入库。

```powershell
Copy-Item .env.example .env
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

生产环境把上述值改为云端内网地址，凭证由 CCE 密钥或 KMS 注入；不得把 `.env`、真实密码或 AK/SK 写入仓库、日志或文档。

## 3. 本地启动

前置：Docker Desktop 已启动，`docker info` 能返回 ServerVersion；Node ≥ 20、JDK 25、Python 3.13 按 `docs/09-协作规范/01-新人入门与本地环境.md` 安装。

```powershell
docker compose -f infra/compose/docker-compose.dev.yml --env-file .env up -d --build
docker compose -f infra/compose/docker-compose.dev.yml ps
```

首次启动会拉取镜像并构建带 IK/Pinyin 的 Elasticsearch 镜像。构建失败时先看 `docker compose logs elasticsearch`，不要跳过插件直接启动裸 ES。

## 4. 初始化顺序

### 4.1 MySQL 基线

Compose 的 MySQL 在**数据卷为空**时自动执行 `infra/db/migration/V1__baseline.sql`。数据卷已存在时不会重复执行；需要重建时使用 `down -v`，确认本地数据可丢弃后再执行。

使用本机 MySQL 时，手工执行基线：

```powershell
mysql -h 127.0.0.1 -P 3306 -u root -p -e "CREATE DATABASE IF NOT EXISTS asp CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
mysql -h 127.0.0.1 -P 3306 -u root -p asp -e "source infra/db/migration/V1__baseline.sql"
```

Flyway 口径：`infra/db/migration` 是**全库基线**的唯一事实源；Compose 的 `flyway` 一次性服务在 MySQL 健康后以 `baselineOnMigrate=true`、`baselineVersion=1` 建立 `flyway_schema_history` 的 BASELINE 记录。空数据卷由 MySQL 入口先执行 `V1__baseline.sql`，再由 Flyway 记录基线，不重复执行；已有历史时只校验。各服务只在自己的迁移目录追加**本服务拥有的表**的增量脚本，不重复创建基线中的表。服务启动时校验 `flyway_schema_history` 与基线版本一致；跨服务 DDL 变更由数据库负责人合并到基线并在评审中逐行审查。当前仓库只有 `V1__baseline.sql`，服务级增量目录随代码阶段建立。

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

本地使用 `adobe/s3mock` 提供 S3 兼容 API：MinIO 社区版已停止发布预编译二进制与 Docker 镜像，继续依赖旧镜像会把环境固定在无维护版本。S3Mock 启动时按 `ASP_OSS_BUCKET_RAW` 创建桶，端口映射为宿主 `9000`（HTTP）。云端仍使用 OBS，访问方式与 AK/SK 不变。

```powershell
Invoke-RestMethod http://localhost:9000/
```

返回桶列表 XML 即表示 S3 API 可用。S3Mock 不校验 AK/SK，本地 `.env` 中的 `ASP_OSS_ACCESS_KEY` / `ASP_OSS_SECRET_KEY` 只供云端或真实 S3 使用。

### 4.4 消息队列

RabbitMQ 使用默认 vhost `/`，启动时创建 `asp` 用户。交换机、队列与绑定由服务启动时的声明式配置创建，不在管理台手工维护。管理台地址 `http://localhost:15672`。

## 5. 健康检查与验收

```powershell
docker compose -f infra/compose/docker-compose.dev.yml ps
Invoke-RestMethod http://localhost:9200/_cluster/health
Invoke-RestMethod http://localhost:9200/_cat/plugins?v
Invoke-RestMethod http://localhost:9200/_cat/indices?v
```

通过标准：

- MySQL `mysqladmin ping` 成功，`asp` 库可连接，`information_schema` 统计为 36 张业务表、267 列、30 CHECK（不含 `flyway_schema_history`）；
- `flyway_schema_history` 存在 `version=1, type=BASELINE, success=1`；
- ES `status` 为 `green` 或单节点副本导致的 `yellow`，主分片全部 `active`；
- `_cat/plugins` 同时列出 `analysis-ik` 与 `analysis-pinyin`；
- 三份索引模板写入成功，`asp_outputs_v1`、`asp_scholars_v1`、`asp_institutions_v1` 创建成功，读别名指向对应索引；
- 写入 `asp_outputs_v1` 后经 `asp_outputs` 别名可检索，查询期同义词与 Pinyin 分析返回预期结果；
- Kibana `api/status` 返回 `available`（Kibana 未启动时此项不纳入核心链路验收）；
- Redis `PING` 返回 `PONG`；
- RabbitMQ `rabbitmq-diagnostics ping` 成功；
- S3Mock `http://localhost:9000/` 返回桶列表，`asp-raw-snapshot` 存在。

实际执行记录见 [部署验证记录](./部署验证记录.md)。

## 6. 日志与故障排查

| 现象 | 首查 | 处理 |
| --- | --- | --- |
| `docker info` 连不上 | Docker Desktop 是否启动 | 启动 Docker Desktop，等待引擎就绪后重试 |
| ES 启动即退出 | `docker compose logs elasticsearch` | 检查插件 URL、JVM 内存、`synonyms.txt` 挂载路径 |
| ES `yellow` | `_cat/shards` | 单节点副本为 1 时属预期；本地把副本设为 0，生产保持副本 |
| `unknown tokenizer [ik_max_word]` | `_cat/plugins` | IK 未安装或版本不匹配；重建 ES 镜像 |
| `unknown analyzer [pinyin]` | `_cat/plugins` | Pinyin 未安装或版本不匹配；重建 ES 镜像 |
| MySQL `Access denied` | `.env` 与容器初始化日志 | 确认 `ASP_DB_USER`、`ASP_DB_PASSWORD`；数据卷已初始化时改密码需进容器执行 `ALTER USER` |
| 端口占用 | `Get-NetTCPConnection -LocalPort 3307` | 改 `ASP_DB_DEV_PORT` 或停止占用进程，不要停本机 MySQL80 |
| S3Mock 启动失败 | `docker compose logs s3mock` | 检查 9000/9001 端口占用与初始桶变量 |
| Kibana 连不上 ES | `docker compose logs kibana` | 确认 `ELASTICSEARCH_HOSTS` 与 ES 健康状态 |

日志保留：本地 `docker compose logs --since 30m <service>`；云端由 CCE 日志与 Loki 收集。日志中不得输出密码、令牌、完整连接串或个人信息。

## 7. 备份与恢复

| 对象 | 频率 | 保留 | 恢复演练 |
| --- | --- | --- | --- |
| MySQL 全量 | 每日 1 次 | 7 个日备份 + 4 个周备份 | 每阶段一次，恢复到临时实例并校验表数、行数与关键约束 |
| ES 索引 | 随 MySQL 重建，不单独作为事实源 | 版本化物理索引保留最近两版 | 通过重建脚本从 MySQL 重建，校验文档数与抽样字段 |
| S3 原始快照 | 随采集批次 | 按数据源许可与保留策略 | 抽取对象校验哈希 |
| 配置与密钥 | 变更时 | 版本化管理 | 在临时环境按 `.env.example` 重建 |

RPO ≤ 24h、RTO ≤ 4h。恢复步骤：停止写入 → 恢复 MySQL 到临时实例 → 校验基线表与迁移历史 → 切连接 → 重建 ES 索引并切读别名 → 抽样验证检索与门户 → 恢复写入。未完成恢复演练前，不把备份标记为可用。

## 8. 云端部署顺序

1. 开通 VPC、RDS、CSS、DCS、OBS、DMS、CCE 与 SWR，记录内网地址与安全组；
2. 在 RDS 执行 `infra/db/migration/V1__baseline.sql`，校验 36 张业务表、267 列、30 CHECK；
3. 在 CSS 安装 IK 与 Pinyin，上传 `data/seeds/synonyms.txt`，写入三份索引模板；
4. 构建服务镜像并推送 SWR，按依赖顺序部署：网关 → 认证/用户 → 采集/ETL → 检索/门户 → 认领/治理 → 统计；
5. 配置 readiness/liveness、资源限额、HPA 与日志采集；
6. 执行冒烟、契约、性能与恢复演练，结果写入 `docs/06-测试/验收报告-核心链路.md`。

当前 CCE 清单、Terraform 与 CodeArts 流水线按计划落地，不能把上述顺序写成已执行。

## 9. 安全与合规

- 本地 ES 关闭 Security 仅用于开发；云端 CSS 必须开启认证与 TLS，凭证走 KMS。
- 数据库账号按服务拆分，业务服务不使用 root；迁移账号与运行账号分离。
- 采集侧遵守单域名 ≤ 1 req/s、并发 ≤ 2、`Crawl-delay` 与 `robots`；密钥只从 `ASP_*` 读取。
- 备份文件加密存储，恢复演练使用脱敏样本；不得把生产数据复制到本地。

## 10. 前端静态资源发布

前端按内容哈希分包，发布须保留旧版本分片并原子替换 `apps/web/dist`，旧页签的导航失败由前端恢复模块兜底；流程与边界见[前端静态资源发布与恢复](前端静态资源发布与恢复.md)。
