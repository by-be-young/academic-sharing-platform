# C1-10 验证证据索引

> 重验完成于 2026-12-10（跨 12-09 夜间）。六条最小链路全部经真实网关通过；本索引只登记实际执行的命令与输出。

## 构建与测试

| 范围 | 命令 / 环境 | 实际输出 | 限制 |
| --- | --- | --- | --- |
| 前端类型 | `npm run typecheck --workspace @asp/web` | vue-tsc 退出成功 | 仅类型检查 |
| 前端构建 | `npm run build --workspace @asp/web` | Vite 构建成功（3.31s） | 未对接运行中的全栈服务 |
| 前端测试 | `npx vitest run`（apps/web） | 5 个文件、17 项通过 | 不代替真实网关请求 |
| 数据面 | python:3.12-slim 容器：`python -m pytest tests -q`（PYTHONPATH 含 pydeps 与 data-plane） | 46 passed in 2.42s | 单测；真实 MySQL/Outbox 流程另由 E2E 覆盖 |
| Java 聚合验证 | Temurin JDK 25；Maven 3.9.9 缓存；`maven-build-net`（MTU 1400）；`mvn -B -ntp verify` | 10 模块 `BUILD SUCCESS`；commons 5、gateway 2、auth-service 12、scholar-service 33、search-service 29、output-service 8、admin-service 8，共 97 项 | asp-core、stats-service 无测试源；在线 resolver 完成缓存来源校验 |
| 隔离 Compose | `docker compose -p scholaris-c110 -f infra/compose/docker-compose.dev.yml --env-file .env.example ps` | MySQL、Redis、RabbitMQ、S3Mock、Elasticsearch 均 healthy；ES API `green` | Flyway 已完成并正常退出 |
| 文档门禁 | `npm run check:docs` | 检查 729 个文本文件、78 份提示词；发现 0 个问题 | 静态文档检查 |
| 补丁空白检查 | `git diff --check`、`git diff --cached --check` | 无空白错误，退出成功 | 覆盖工作区与暂存区 |

## 六链路 E2E（集成容器 c110-integration，全部经网关 8080）

| 链路 | 命令 / 方式 | 实际输出 | 数据库 / ES / 事件证据 |
| --- | --- | --- | --- |
| 认证与越权 | 合成账号登录、`/me`、伪造 `X-ASP-Identity`/`X-ASP-Permissions` 头、申请人访问管理列表 | 登录 200、`/me` 200 身份正确；伪造头 401；越权 403 | `sys_audit_log` `auth.login` 27 条 |
| 认领申请与审核 | `java tests/e2e/ClaimChain.java 900003 c110-claim-idem-003 c110-applicant2 9000004`（此前一轮 900002/c110-claim-idem-002/c110-applicant/9000003；集成容器内以仓库挂载点为工作目录） | 两轮各 11/11 PASS：上传 201、提交 201、幂等重放 200 同 claim、批准 200；复测 claimId=1796833131141002 | `clm_claim_request` 4 行、`clm_claim_material` 4、`clm_claim_review` 3、`clm_portal_grant` 3（900001/900002/900003 active）、`clm_idempotency` 3；已认领学者第二份申请批准 409 |
| 采集任务六态 | `java tests/e2e/CollectionChain.java` 四阶段（集成容器内以仓库挂载点为工作目录）；FAILED/stop 回执经 RabbitMQ 管理 API 注入（注入时 collector 停），终态保护经 collector 真实 ack | phase1-4 全过：创建 202+幂等重放、SUCCESS complete/fetched=3、终态 stop 409、FAILED→reopen PENDING attempt2→SUCCESS、stop accepted→STOPPED、A 注入 stop 后仍 SUCCESS | `col_task` A=1796831335039001 success/complete att1、B=1796832346960001 success/complete att2、C=1796832347051003 stopped att1（processed=3 为编排产物）；`col_task_log` 3 行 shard-1 SUCCESS cursor=3；审计 create3/started3/finished2/failed1/reopen1/stop1/stopped1 |
| ETL 入库与 Outbox | collector 合成快照→MQ finished→etl-merge worker 真实 MySQL 事务写事实+Outbox→relay 发布 | `etl_merge_history` 6；`out_output` 11（种子 5+模拟 6，`is_simulated=1`） | `evt_consumed` etl-merge 2；`evt_outbox` 回写 published_at |
| 索引投影与检索 | search-service 消费 output.ingested→回查 MySQL 补全→真实 ES（external_gte 版本守卫） | ES `asp_outputs` count=6、green；网关检索 total≥6 随归并递增 | `evt_consumed` search-indexer 6；admin 22 |
| 门户与详情 | `docker run --network container:c110-integration node:20-alpine node scripts/check-c1-06.mjs` | 6 条全 PASS：门户、四类详情、相关成果、来源完整度、匿名 403、缺失 404 | 真实隔离 MySQL 样本 |

## 口径与限制（如实注明）

- 全部数据为合成数据（`is_simulated=1`、`ASP_ETL_ALLOW_SIMULATED=true`）；ES 单节点 replicas=0。
- FAILED 路径经 MQ 注入回执验证；collector 真实 stop→ack 经终态保护用例验证。任务 C 的数据在 collector 重启后处理排队指令而归并，属测试编排产物。
- RETRYING 态由 C1-03 状态机单测与持久化迁移守卫覆盖，本轮 E2E 未触发。
- `clm_idempotency` 与 5 张辅助表仅存在于隔离库 `asp_c110_20261209`，未增加生产迁移；并入正式 schema 待数据库负责人确认。
- admin API 表面与 openapi 契约字段差异未对齐（超出最小闭环范围）。
- 隔离库未清空共享库；所有跨服务请求经网关，未绕过服务端权限。