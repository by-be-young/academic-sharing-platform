# stats-service

独立 HTTP 服务模块，默认监听回环地址的 8086 端口，健康检查入口为 `/actuator/health`。
配置样例见 `src/main/resources/application.yml`；构建、本地启动、依赖与路由说明见 [服务总览](../README.md)。

从仓库根执行 `docker build -f services/stats-service/Dockerfile -t scholaris/stats-service:local services` 构建运行镜像。
容器监听地址由 `ASP_STATS_BIND` 设置，端口由 `ASP_STATS_PORT` 设置。

## C2-02 网络与预测

责任人：雷俊杰；2026-12-17。基线为 A 组二阶段 `05ecd7bf796ce2b1115a0181891b01102e7836c7`，任务分支 `codex/c2-02-scholar-network`。行为依据 [SPEC-STAT-001 R8～R9](../../specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md)，字段以 [stats OpenAPI](../../contracts/openapi/stats.openapi.yaml) 为准。

| operationId | GET 路径 | 查询参数 |
| --- | --- | --- |
| `getScholarNetwork` | `/api/v1/stats/network/{scholarId}` | `field` 必填；`yearFrom/yearTo/institutionId/snapshotId` 可选 |
| `getNetworkPath` | `/api/v1/stats/network/{scholarId}/path` | `targetScholarId` 必填；`field/institutionId/snapshotId` 可选 |
| `getNetworkCentrality` | `/api/v1/stats/network/{scholarId}/centrality` | `field/institutionId/snapshotId` 可选 |
| `getFieldForecast` | `/api/v1/stats/fields/{fieldCode}/forecast` | `yearFrom/yearTo/snapshotId` 可选 |

四项操作新增可选 `snapshotId`、预测回显可空快照标识、路径与中心度补充 422 声明，已由雷俊杰在本次任务会话确认“按最小提案修改并实现”。省略标识时使用当前事实派生快照；指定时直接读原快照，继承其完整年份、领域、机构范围，显式条件冲突或标识缺失返回 400。路径/中心度不另加年份参数，预测不另加机构参数。客户端生成入口按计划落地，聚合 YAML/JSON 已同步。

### 图与预测规则

先按成果年份、领域和全部历史署名机构筛选成果，再以这些成果的共同作者建无向完整图。成果 ID、同一成果的作者 ID 均去重；每项唯一有效主成果对每对作者贡献一次边权，删除/合并别名不参与。多机构作者保留全部署名机构。BFS 以边数求最短路径，同长结果按学者 ID 稳定选择；同节点路径只含自身，断开分量返回 `no_path` 与空 `scholarIds`，范围外节点返回 404。

中心度为 `degree/(calculationNodeCount-1)`，分母包含筛选后所有分量及孤立节点；单节点为 0。三项图接口均对超过 500 节点或 5,000 边返回 HTTP 422 / 业务码 42201，精确等于上限可用，计算过程中不截断。

年度历史仅取有年份的有效成果，在首末观测年之间连续计数，中间无成果年计 0；未知年份不补成 0，不向观测区间外填充年份以凑训练样本。最后 3 年为验证，其余至少 5 年为训练；验证每一期仅使用此前 3 期实际值的均值，基线为上一期实际值。请求时按 UTC 当前年 Y 截断，历史与回测排除 Y 及以后年度，领域趋势仍展示实际收录数。通过 `MAE <= baselineMae` 才从历史末年逐年递推三期均值，仅返回 Y、Y+1。例如 2026 年使用 2023～2025 实绩均值预测 2026，再用 2024、2025 实绩及未舍入的 2026 预测值求均值预测 2027。历史止于更早年份时，中间推算值仅用于递推。评估按 UTC 年区分保存，方法版本为 `moving_average_3-v2`；不足 8 期为 `insufficient_data`，误差更高为 `prediction_unavailable`，两者 `forecast: []`。相等边界依据本次任务说明执行。

### 输入快照与评估记录

`AnalysisSnapshots` 是本任务的分析输入端口，默认文件实现按内容与范围产生快照标识，保存不可变输入与原始元信息，校验和验证后读取，临时文件落盘后原子发布。指定旧标识时不访问当前事实，服务重启后仍能恢复原图；损坏或存储故障返回 503。`ForecastAudit` 将训练/验证完整年份和值、状态、两个 MAE、范围、方法版本 `moving_average_3-v2`、口径版本、数据时间与评估时间写为 JSON；未通过及样本不足也保留，同一快照、方法、范围和 UTC 评估年保留一份确定性评估。评估记录保存失败返回 503。

| 环境变量 | 默认相对服务工作目录 | 内容 |
| --- | --- | --- |
| `ASP_STATS_ANALYSIS_SNAPSHOT_DIR` | `./data/analysis-snapshots` | 不可变分析输入；部署时挂载持久卷并纳入备份 |
| `ASP_STATS_FORECAST_AUDIT_DIR` | `./data/forecast-evaluations` | 预测评估证据；与输入快照一并保留 |

`stats-publisher` 从事实库生成统计发布文件，`FileStatsFacts` 从 `ASP_STATS_DIRECTORY`（默认 `./data/publications`）读取清单与快照。服务每次读取清单状态，按摘要、文件大小、修改时间和文件标识复用最近一份已验证的不可变事实。并发请求共用一次流式解析，切换文件时重新校验 SHA-256。分析范围和评估记录分别写入上表两个目录。容器运行账号须能读取发布文件并写入这两个目录。已发布但筛选无节点时，网络返回 `dataStatus=no_data` 和空图。快照未生成、清单损坏和预测历史不足分别以 `not_generated`、`refresh_failed` 和 `insufficient_data` 表示。

### 样例与验证

[页面 06 响应样例](./06-responses.json)来自 `StatsHttpTest` 的模拟事实 HTTP 捕获，含四项成功、`no_path`、样本不足、MAE 失败、400/404/422；[预测评估样例](./06-forecast-evaluation.json)对应其中同一快照的 5/3 切分。页面说明见[页面 06](../../docs/05-构件设计/ui/pages/06-统计分析页.md)。样例数据带 `isMock: true`，本轮不新增前端页面。

```bash
# services/，JDK 25；Wrapper 不可用时使用安装好的 Maven 3.9+
mvn -B -pl stats-service -am verify -DskipTests=false
# 仓库根，需 PyYAML/jsonschema/pytest
python -m pytest tests/contract/test_c2_02_contracts.py -q -p no:cacheprovider
node scripts/build-api-bundle.mjs --check
python scripts/check-api-drafts.py
python scripts/check-api-decisions.py
npm run check:docs
```

2026-12-17 实测：统计服务 34 项、commons 5 项全部通过；契约样例/HTTP 捕获 3 项通过，契约边界 101 项通过。JaCoCo 行覆盖率：`ScholarGraph` 100%、`ForecastEvaluator` 100%、`StatsService` 96.9%。报告位于 `target/site/jacoco`，真实 HTTP 捕获位于 `target/c2-02-live-responses.json`。Windows Wrapper 在本机解析 Maven 缓存路径时失败，本次使用安装好的 Maven 执行；JUnit 临时目录清理需沙箱外权限，已实际复跑通过。

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-12-17 | 雷俊杰 | C2-02 四项接口、算法、快照与评估记录、页面样例及验证入口 |
| 2026-12-29 | 吴昌骏 | 同步 SPEC-STAT-001 v0.14 预测窗口、递推、流式读取与相同事实复用规则 |

## C2-01 统计快照

在数据面按 [ETL 环境说明](../../data-plane/README.md) 配置 MySQL。从 `data-plane` 执行
`python -m etl.stats_snapshot --output publications`。一次事务读取未删除、未归并且 `is_public=1` 的主成果及署名关系，`dataAsOf` 取有效公开成果的 `MAX(updated_at)`。共享发布卷由 `stats-publisher` 周期刷新，二阶段本地默认间隔 60 秒，公网默认间隔 300 秒；四项分析接口的 `snapshotId` 统一为 C2-01 发布快照 `publication.id`，分析快照登记只保存范围元信息，事实始终读取不可变发布卷。
正式卷排除模拟成果（`is_simulated` 分卷，正式卷只发布非模拟成果）。隔离演示用 `--mock` 和单独目录。每个卷只运行一个发布进程。
服务按 [通用启动说明](../README.md) 配置认证环境，把 `ASP_STATS_DIRECTORY` 指向同一卷，授予服务账号只读权限。

每次执行都重查全量事实。除生成时刻外内容相同且原文件通过摘要校验时，沿用原文件、生成时刻与上一版本引用，避免重复写满磁盘。任何事实变化都会发布新的不可变全量文件。清单记录当前和上一版 SHA-256，服务校验后按请求范围计算结果。
未发布返回 `not_generated`，发布中为 `refreshing`，刷新失败为 `refresh_failed`。有可用旧版时保留原时间和口径。
正常发布后无匹配结果为 `ready` 和 `no_data`。保留历史文件以支持原快照翻页，备份时包含清单和文件。

| GET 路径 | 例子 |
| --- | --- |
| `/api/v1/stats/overview` | `?field=AI&yearFrom=2020&yearTo=2022` |
| `/api/v1/stats/rankings` | `?field=AI&type=paper&page=1&size=20` |
| `/api/v1/stats/trends` | `?field=AI` |

排名后续页携带第一页的 `snapshot.meta.snapshotId`，保持筛选条件和生效页长。默认 20，超过 100 截断回显。
无效快照、缺少续页标识、非正分页参数和逆序年份返回 400。详见[联调样例](../../tests/e2e/fixtures/c2-01.json)。
