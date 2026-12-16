# stats-service

独立 HTTP 服务模块，默认监听回环地址的 8086 端口，健康检查入口为 `/actuator/health`。
配置样例见 `src/main/resources/application.yml`；构建、本地启动、依赖与路由说明见 [服务总览](../README.md)。

从仓库根执行 `docker build -f services/stats-service/Dockerfile -t scholaris/stats-service:local services` 构建运行镜像。
容器监听地址由 `ASP_STATS_BIND` 设置，端口由 `ASP_STATS_PORT` 设置。

## C2-01 统计快照

在数据面按 [ETL 环境说明](../../data-plane/README.md) 配置 MySQL。从 `data-plane` 执行
`python -m etl.stats_snapshot --output stats-snapshots`。一次事务读取未删除、未归并的主成果及署名关系。
正式卷排除模拟成果。隔离演示用 `--mock` 和单独目录。每个卷只运行一个发布进程。
服务按 [通用启动说明](../README.md) 配置认证环境，把 `ASP_STATS_DIRECTORY` 指向同一卷，授予服务账号只读权限。

每次执行都生成不可变的全量事实文件。清单记录当前和上一版 SHA-256，服务校验后按请求范围计算结果。
未发布返回 `not_generated`，发布中为 `refreshing`，刷新失败为 `refresh_failed`。有可用旧版时保留原时间和口径。
正常发布后无匹配结果为 `ready` 和 `no_data`。保留历史文件以支持原快照翻页，备份时包含清单和文件。

| GET 路径 | 例子 |
| --- | --- |
| `/api/v1/stats/overview` | `?field=AI&yearFrom=2020&yearTo=2022` |
| `/api/v1/stats/rankings` | `?field=AI&type=paper&page=1&size=20` |
| `/api/v1/stats/trends` | `?field=AI` |

排名后续页携带第一页的 `snapshot.meta.snapshotId`，保持筛选条件和生效页长。默认 20，超过 100 截断回显。
无效快照、缺少续页标识、非正分页参数和逆序年份返回 400。详见[联调样例](../../tests/e2e/fixtures/c2-01.json)。
