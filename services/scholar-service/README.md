# scholar-service

提供门户只读接口、API ping 和 MySQL 就绪检查，以及门户认领申请、材料上传和受控读取、原单补件、人工审核与资格授予。申请和审核详情分别按本人对象与 `claim:review` 权限返回快照。公共日志记录请求方法、状态、耗时和追踪标识，业务审计留存操作者、对象、动作及状态变化。默认监听 `127.0.0.1:8082`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。

## 启动

使用 JDK 25。MySQL 先执行 [V1 全库基线](../../infra/db/migration/README.md)，再由数据库维护者对同一库执行 [V2 认领增量](db/migration/V2__claim_workflow.sql) 与 [成果服务 V3 门户成果字段增量](../output-service/db/migration/V3__portal_output_fields.sql)。V2 增加认领幂等记录、账号并发锁和最终材料列表标记；V3 保存门户成果维护契约中的独立姓名、日期精度及扩展字段。应用启动沿用现有数据库就绪探针。

从 `services/` 目录运行。

```powershell
.\mvnw.cmd -pl scholar-service -am verify
java -jar scholar-service/target/scholar-service-0.1.0-SNAPSHOT.jar
```

| 配置 | 说明 |
| --- | --- |
| `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT` | 默认 `127.0.0.1:8082` |
| `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD` | 应用数据库连接，与本地 Compose 或运行环境一致 |
| `ASP_ES_ENDPOINT`、`ASP_ES_USER`、`ASP_ES_PASSWORD` | 成果检索读别名连接与 `asp_scholars` 认领状态投影更新 |
| `ASP_AUTH_SERVICE_URL` | 认证服务 origin，默认 `http://127.0.0.1:8081`。逐请求调用 `GET /api/v1/auth/me` |
| `ASP_CLAIM_PRIVATE_DIR` | 加密材料文件目录，默认 `./claim-evidence.local`。由服务账号独占，部署时挂载持久卷 |
| `ASP_CLAIM_PRIVATE_KEY` | Base64 编码的随机 32 字节密钥，由运行环境注入。用于申请快照、幂等响应和材料本体，相关操作在密钥缺失时返回 503 |

网关转发及探针见 [Java 服务启动说明](../README.md)。页面对接见 [03、05、08 响应样例](examples/README.md)。

## 学者门户

- `GET /api/v1/scholars/{id}` 返回基础档案及研究领域、成果计数两个面板。领域时间取档案版本，计数时间取该学者已发布公开成果的最新事实时间，空索引或缺少时间字段时取读别名指向的索引创建时间。读失败时保留同档案版本和有效授权下已读到的值，状态为 `stale` 并沿用旧时间。首次读取失败为 `unavailable`，值和时间均为 `null`。成功时可以返回空列表或零。
- `GET /api/v1/scholars/{id}/outputs`、`/timeline` 按类型和页码浏览公开成果。成果用 `asp_outputs` 读别名，作者认领状态批量读取本域当前有效授权。
- `GET /api/v1/scholars/{id}/completeness` 返回本人门户维护提示。未关联成果来自当前有效授权对应的已核验认领佐证，关联和来源检查读取 MySQL 当前事实。缺失字段、未关联成果与缺来源项逐项返回。受限门户与维护入口每次检查未撤销授权，账号由认证服务实时回查。页面只向网关发送常规 API 凭证。

## 门户与成果维护

`PATCH /api/v1/scholars/{id}`、`PUT /visibility`、`POST /outputs`、`PATCH /outputs/{outputId}` 与 `DELETE /outputs/{outputId}` 提供门户资料、整体可见性及成果维护。删除路径通过查询参数传入成果 `version`。五项写操作均要求有效门户资格及 `Idempotency-Key`，成果修改与解除还校验本人署名关系。共同成果使用同一成果版本，旧版本返回 `40901`。

门户版本取 `updated_at` 的 UTC 微秒数，资料与可见性共享该版本。成果版本使用 `out_output.version`。成功变更、前后值审计与幂等回执同事务提交，版本拒绝只写拒绝原因。解除关联保留成果、来源证据和其他作者。来源引用按数据源与源内标识复用，替换关联后仍保留旧证据。

可见性采用契约中的 `portalInformation` 与 `claimEvidence` 两类。门户展示整体公开或受限，认领材料固定授权可见。页面 03 的维护入口提供资料与可见性表单和完善提示跳转。

2026-12-16 的 C2-05 指令确认沿用现有骨架，由同一事务写 `out_*` 与审计。该任务决定及运行证据见 [C2-05 交接](../../docs/10-过程记录/交接/C2-05-20261216-B组交接.md)。

契约与集成验证见 [C1-06 交接](../../docs/10-过程记录/交接/C1-06-20261206-交接.md)。

## 申请与审核

- 材料实际类型由内容签名识别。应用按十进制校验单件 5,000,000 字节、最终关联材料总计 20,000,000 字节。技术超限返回 `41301`，其他实际格式返回 `41501`。
- 空材料申请在待补件状态。补件使用 `POST /api/v1/claims/{id}/evidence`，提交最终材料列表与版本，沿用原单和七天期限。满足材料条件后进入人工审核。驳回后提交新申请并通过 `previousApplicationId` 关联历史。
- 审核比较版本并强制自审回避。拒绝通过三项核对未齐的批准请求。通过决定、审核轨迹、资格、审计与对应 Outbox 记录在一个事务提交。账号与学者各自最多一个有效资格。
- 未绑定材料仅上传者可读，24 小时到期。已绑定材料的 90 天从审核决定或无审核终结时点起算。曾绑定的材料保留原归属，不能复用至其他申请。本地维护任务清理到期对象和元数据。生产运行须把私有卷副本和备份纳入同一保留策略。

`claim.reviewed` 与 `claim.approved` 按事件契约持久化到 Outbox。提交事件的冻结契约要求单一成果类型，含一种已知佐证成果类型的申请会写入 `claim.submitted`。所有提交都写业务审计。消息发布、云 OBS 和备份生命周期由部署联调验证。

认领审核或申诉通过后，服务将该学者的 `asp_scholars` 投影 `claim_status` 即时更新为 `claimed`，确保学者目录与成果检索中的认领徽章和门户详情一致。投影更新失败不回滚已提交的认领事务；后台维护任务按有效授权与投影中已认领文档对账，自动修复同步失败、历史认领或授权撤销造成的差异。对账初始延迟与周期可由 `asp.claim.projection-initial-ms`、`asp.claim.projection-sync-ms` 调整，默认 15 秒与 10 秒。

## 验证

默认测试在 H2 MySQL 模式运行服务和认证契约替身。验证真实 MySQL 时，准备一个以 `c108_test_` 开头的独立本机空库，将 JDBC URL、账号、密码分别置入 `ASP_C108_TEST_MYSQL_URL`、`ASP_C108_TEST_MYSQL_USER`、`ASP_C108_TEST_MYSQL_PASSWORD`，然后执行同一 Maven 命令。学者服务测试会在该空库执行完整 V1、V2 与 V3，并验证命名幂等锁和 `Retry-After`。

JUnit 结果见 `target/surefire-reports/`，JaCoCo 结果见 `target/site/jacoco/`。通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。
