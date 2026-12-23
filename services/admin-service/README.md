# admin-service

基于代码第一阶段 C1-09 A 组管理闭环，负责人雷俊杰，审核人吴昌骏。默认监听 `127.0.0.1:8085`，通过网关访问 `/api/v1/admin`。

## 实现与范围

| 操作 | 实现 |
| --- | --- |
| createCollectionTask/listCollectionTasks/getCollectionTask | 来源准入、权限与对象作用域、202/Location/Retry-After、任务与 Outbox/24 小时幂等受理记录原子保存 |
| actOnCollectionTask | stop/reopen、条件版本、独立 accepted/completed 回执、attempt 隔离；同键重放与换键非法迁移分开 |
| listSourceRegistrations/validateSourceRegistration | 只读登记、三项准入及状态/许可版本校验 |
| listGovernanceItems/previewGovernance/executeGovernance | 队列、依据、保存动作/目标/操作人、快照摘要、版本和影响清单复验、并发只执行一次、脱敏审计 |
| listAuditEvents | data:govern 入口权限、对象范围过滤、traceId/actorId/objectType/objectId/result/from/to、180 天边界、倒序分页 |

身份逐请求调用冻结 `getCurrentUser`，不读取调用方的身份头；会话失效、撤权、依赖不可用时拒绝访问。四类权限码由枚举限制，治理权限不能替代采集、认领或权限配置权限。授撤权由 permission:configure 操作，禁止修改自身。沿用已有 JDBC 角色映射与事务审计；复合角色撤销时拆出仍需保留的权限。查看账号权限审计还需配置权限。

管理工作集支持本地 JSON 或 ASP_ADMIN_JDBC_URL 私表。治理项与操作人范围从工作集读取，业务事实由同机 Python merge 命令处理。启动前安装数据面依赖，ASP_ADMIN_ETL_DIR 指向 data-plane，ASP_ADMIN_PYTHON 指定 Python 解释器。数据面沿用 ASP_ETL_MYSQL_*，仅隔离验收设置 ASP_ADMIN_ETL_SQLITE。未配置命令时默认拒绝，ASP_ADMIN_ISOLATED_GOVERNANCE 只推进合成状态。

治理项须与 gov_governance_item 的 output 对象、版本与 evidence_ref 一致。merge 指向作用域内同类型成果，逻辑归并源成果。correct 从 ASP_ADMIN_CORRECTIONS 指定的受控 JSON 按证据引用读取已审核标题，证据须显式包含 `approved: true`、与当前成果一致的 `version` 和匹配的 `outputId`，例如 `{"ref":{"outputId":"1","title":"新标题","approved":true,"version":1}}`。restore 用原审计 ID 作证据，仅在当前事实仍等于原动作执行后值时恢复。search 影响按成果 `is_public` 计，非公开成果不写 output.ingested Outbox。事务覆盖成果、治理项、动作、审计和 output.ingested Outbox。管理工作集独立提交，中断后用相同键与预览重试可回查动作。

预览作废由数据版本或快照变化决定，没有增加时间 TTL。相同主体/操作/键/载荷在 24 小时内重放原结果与 traceId；换键再执行已处理治理项返回 409。审计保存结构化业务快照，密钥、个人信息及自由文本替换为 `[REDACTED]`；原始对象快照只保存比较摘要。ASP_ADMIN_AUDIT_DAYS 默认 180，UTC 零点及查询时将到期记录移入 archivedAudits，权限表历史原位保留、按相同窗口查询。ASP_ADMIN_MASK_FIELDS 为额外隐藏的快照键名，以逗号分隔。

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
| v1.0 | 2026-12-07 | 吴昌骏 | C1-09 管理闭环、隔离运行边界、配置与验证入口；本次按仓库默认署名约定记录，未评审 |
| v1.1 | 2026-12-07 | 雷俊杰 / 吴昌骏 | 按用户补充指令更正当前负责人及审核人；未评审，验证结果沿用本次实测 |
| v1.2 | 2026-12-07 | 雷俊杰 / 吴昌骏 | 负责人确认完成提交前检查，留痕评审已通过并授权发布分支；审核人登记为吴昌骏，审核结论待填写 |
| v1.3 | 2026-12-18 | 张曹远臻 | C2-07 事务治理、权限审计与归档配置 |
| v1.4 | 2026-12-23 | 吴昌骏 | 整合修复：纠错证据校验 approved/version，search 影响按公开状态计算，治理响应改临时文件输出 |
