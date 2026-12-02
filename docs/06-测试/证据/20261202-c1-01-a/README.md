# C1-01 A 组 · 2026-12-02 复测证据

| 项 | 记录 |
| --- | --- |
| 执行批次 | 2026-12-02 17:12–17:14（UTC+08:00） |
| 运行环境 | Windows、JDK 25、Node 24、Vite 6.4.3、Docker Desktop 与本地 Compose |
| 执行与基线 | 用户委托 Codex 执行；在 `develop` 基线 `88c622a` 上验证 C1-01 A 组工作区变更 |
| 中间件及数据 | Compose 使用 MySQL 8.0.45、Elasticsearch 8.15.3、Redis、RabbitMQ、S3Mock；MySQL schema 版本为 1，探测使用 `SELECT 1` 和 ES 集群健康接口 |

| 验收项 | 命令或操作 | 预期与实测 | 证据 |
| --- | --- | --- | --- |
| 指定模块及全量 Maven 构建 | 在 `services/` 执行 `.\mvnw.cmd -pl 'gateway,auth-service,scholar-service' -am verify` 和 `.\mvnw.cmd verify` | 两次均为 `BUILD SUCCESS`、退出码 0，全量包含七个新模块与原 `asp-core` | [指定模块](./maven-selected-01.txt)、[全量](./maven-all-02.txt) |
| 五个核心容器及 Flyway | 从仓库根按[启动说明](../../../../services/README.md#1-启动中间件)执行 Compose `config`、`up --wait`、`run --rm flyway` 和 `ps` | 四条命令均退出 0；五个容器均为 `healthy`，Flyway 报告 schema 版本 1 且无需迁移 | [输出](./compose-01.txt)、[原始截图](./compose-01.png) |
| 服务存活与 Web 冒烟 | 启动七个新模块、`asp-core` 和 Vite，执行 `node services/smoke-local.mjs` | 七个服务存活 200；原两个探针返回 `pong`；网关 JSON ping 200，正文与响应头均为 `c1-retest-20261202`；Vite 转发的 MySQL、ES 两支均为 UP | [输出](./web-gateway-01.txt)、[原始截图](./web-gateway-01.png) |
| 失败路径 | 冒烟检查访问未匹配路径和未实现路由，随后停止本批启动的学者服务并复测 ping 和就绪端点 | 两处 404 均返回统一信封与单一追踪 ID；网关 ping 为 502/`50201`，Web 就绪为 503 且 `scholar=DOWN`、`search=UP` | [输出](./web-gateway-01.txt) |
| 前端与文档门禁 | `npm run typecheck`、`npm run build`、`npm run check:docs`、`npm run test:docs` | 四项均退出 0；文档扫描当批为 535 个文本文件、69 份提示词、0 个问题，门禁测试 3/3 | [类型检查](./frontend-typecheck-01.txt)、[前端构建](./frontend-build-02.txt)、[文档检查](./docs-check-01.txt)、[文档测试](./docs-test-02.txt) |

Maven 归档包含命令、Reactor Summary、完成时间及退出码，完整原始输出与原始长截图保留于本地 `build/test-evidence/c1-01-20261202-1712/raw/`。Compose 与 Web 截图为本次原始日志视图，归档副本与本地原图的 SHA-256 一致。
