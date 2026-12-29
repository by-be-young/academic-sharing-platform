# admin-service

B 组 C2-07，负责人邹恒洲，审核人 吴昌骏。默认监听 `127.0.0.1:8085`，通过网关访问 `/api/v1/admin`。

## 实现与范围

| 操作 | 实现 |
| --- | --- |
| createCollectionTask/listCollectionTasks/getCollectionTask | 来源准入、权限与对象作用域、202/Location/Retry-After、任务与 Outbox/24 小时幂等受理记录原子保存 |
| actOnCollectionTask | stop/reopen、条件版本、独立 accepted/completed 回执、attempt 隔离；同键重放与换键非法迁移分开 |
| listSourceRegistrations/validateSourceRegistration | 只读登记、三项准入及状态/许可版本校验 |
| listGovernanceItems/previewGovernance/executeGovernance | 队列、依据、保存动作/目标/操作人、快照摘要、版本和影响清单复验、并发只执行一次、脱敏审计 |
| listAuditEvents | data:govern 入口权限、对象范围过滤、traceId/actorId/objectType/objectId/result/from/to、180 天边界、倒序分页 |

身份逐请求调用 getCurrentUser。grantPermission、revokePermission 要求 permission:configure、非本人目标账号和 Idempotency-Key。四码为 collection:manage、claim:review、data:govern、permission:configure。权限库事务保存角色、授权和审计。管理工作集按相同审计 ID 保存脱敏查询副本，查询账号变更须同时具备治理和配置权限。

管理工作集默认使用本地文件。配置 ASP_ADMIN_JDBC_URL 时使用管理快照表。每天 UTC 02:00 将达到 ASP_AUDIT_RETENTION_DAYS（默认 180，正整数）的记录移至工作集 archivedAudits。查询只返回保留期内记录，数据库原始审计持续保留。

真实治理配置 ASP_GOV_PYTHON 为安装 data-plane 及 mysql 扩展的 Python 3.12 解释器路径，ASP_DATA_PLANE 为 data-plane 绝对路径，并向进程提供 ASP_ETL_MYSQL_HOST、PORT、USER、PASSWORD、DATABASE（均使用 ASP_ETL_MYSQL_ 前缀）。[内部命令](../../contracts/governance-command.md)按管理队列授权范围匹配治理项 ID、成果 ID、版本及证据。管理队列通过既有工作集或 ASP_ADMIN_FIXTURE 装入，目标成果也需在授权范围内。来源记录需先完成成果映射。未配置命令时默认拒绝，ASP_ADMIN_ISOLATED_GOVERNANCE=true 仅供模拟。

版本或快照变化使预览失效。同键同载荷在 24 小时内返回首次结果，换键重复执行返回 409。merge 事务提交事实、审计、动作和 Outbox，管理端独立保存回执。管理端持久化中断时沿用原键及预览重试。测试入口见 [C2-07 验收记录](../../docs/06-测试/C2-07管理权限治理与审计测试报告.md)。

## 构建与验证

工作目录 `services/`，JDK 25：

```powershell
.\mvnw.cmd -B -ntp -pl admin-service -am verify
java -jar admin-service/target/admin-service-0.1.0-SNAPSHOT.jar
```

JUnit 使用实际文件事务和认证契约替身；JaCoCo 对 `application`、`domain` 两包设置 80% 行覆盖率门禁。报告位于 `admin-service/target/surefire-reports/`、`admin-service/target/site/jacoco/index.html`。测试实际响应生成在 `admin-service/target/page-examples/`；交付副本见 [examples](./examples/README.md)。

仓库根执行 Python 验证：

```powershell
python -m pytest tests/unit/collector tests/collector -q
$env:ASP_ADMIN_LIVE='1'
python -m pytest tests/collector/test_admin_live.py -q --basetemp=build/admin-live
```

实进程验证启动独立 Java 服务、临时身份契约服务与 Python collector，走 HTTP→Outbox→离线命令文件→采集回执→HTTP，覆盖六态、部分成功、停止/重开和治理/审计。所有数据位于隔离测试目录，不连接共享中间件或正式来源。

## 配置与消息

| 环境变量 | 用途/默认值 |
| --- | --- |
| ASP_SERVER_ADDRESS / ASP_SERVER_PORT | `127.0.0.1` / `8085` |
| ASP_AUTH_BASE_URL | 认证服务地址，默认 `http://127.0.0.1:8081`；认证前置 C1-02 在当前基线仅有启动骨架 |
| ASP_ADMIN_STATE | 本地隔离工作集路径，默认工作目录下 `build/admin/state.json` |
| ASP_ADMIN_FIXTURE | 可选合成种子配置路径；空工作集首次加载，例如本模块 `examples/synthetic-state.json` |
| ASP_ADMIN_ISOLATED_GOVERNANCE | 默认 false；true 仅推进合成管理模型 |
| ASP_ADMIN_TRANSPORT | `disabled` 默认拒绝任务受理；`spool` 离线合成；`rabbit` 实际消息传输 |
| ASP_ADMIN_COMMANDS_FILE / ASP_ADMIN_RECEIPTS_FILE | spool 的命令输出/回执输入文件；原子发布回执文件后消费 |
| ASP_ADMIN_POLL_MS | 消息轮询间隔，默认 1000 毫秒 |
| ASP_ADMIN_MQ_HOST / ASP_ADMIN_MQ_PORT / ASP_ADMIN_MQ_VHOST | RabbitMQ 地址、端口、虚拟主机，默认本机/5672/根虚拟主机 |
| ASP_ADMIN_MQ_USERNAME / ASP_ADMIN_MQ_PASSWORD | 部署注入凭据；不写日志或仓库 |
| ASP_ADMIN_MQ_EXCHANGE / ASP_ADMIN_MQ_RECEIPTS_QUEUE | 部署预建 exchange 与 admin 回执队列；不自动创建共享拓扑 |

Rabbit 模式受理前检查连接及 exchange，投递使用持久消息、mandatory 和 publisher confirm；确认后删除 Outbox。回执事务提交后 ACK，永久格式/版本冲突交部署死信路由，依赖故障保留重试。运维需预设回执队列、绑定与死信策略。本次实际联通使用 spool，Rabbit 路由仍属 C1-10 验收。

Python [AdminCommandAdapter](../../data-plane/collector/admin_adapter.py) 消费 `collection.task.requested/stop`，同步 attempt/version、保存命令幂等记录；仅适配现有合成来源的两个分片。collector 任务回执的 `retryable=true` 表示进入 RETRYING，重试耗尽发 false 进入 FAILED。分片回执不代替任务粗进度，不改写 resultStatus 或下游就绪状态。

通用启动顺序与 `/health/live`、`/health/ready` 见 [services README](../README.md)。

## 版本与修订

| 版本 | 日期 | 修改人 | 说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-12-07 | 吴昌骏 | C1-09 管理闭环、隔离运行边界、配置与验证入口；本次按仓库默认署名约定记录，已提交评审 |
| v1.1 | 2026-12-07 | 雷俊杰 / 吴昌骏 | 按补充说明中指令更正当前负责人及审核人；已提交评审，验证结果沿用本次实测 |
| v1.2 | 2026-12-07 | 雷俊杰 / 吴昌骏 | 负责人确认完成提交前检查，留痕评审已通过并授权发布分支；审核人登记为吴昌骏，复核结论按团队 PR 记录 |
| v2.0 | 2026-12-16 | 邹恒洲 | C2-07 权限、治理命令、归档与验证入口 |
