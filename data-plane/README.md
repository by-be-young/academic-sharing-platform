# Python 数据面

C1-03 已实现可安装的合成采集工程：六态执行状态机、分片日志及游标、同域跨进程共享配额、退避重试、停止确认、失败重开和离线回执重放。仅从本地合成 JSON 读取，不执行网络请求。ETL、业务写库、生产 MQ/OBS 适配及调度平台由后续任务交付。

依据：[COLL-001](../specs/collector/SPEC-COLL-001-数据源接入与合规准入.md)、[COLL-002](../specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md)、[冻结事件契约](../contracts/events/scholaris.asyncapi.yaml)。本次结果与前置依赖实测见 [C1-03 交接](../docs/10-过程记录/交接/C1-03-20261204-交接.md)。

## 安装和验证

支持 Python ≥ 3.12，本次实测 3.12.7。推荐使用项目虚拟环境；从仓库根执行：

```powershell
python -m pip install -e "./data-plane[test]"
python -m pytest tests/unit/collector tests/collector
python -m pytest tests/unit/collector tests/collector --cov=collector --cov=commons --cov-report=term-missing --cov-report=xml:build/reports/collector-coverage.xml
```

根级测试共享夹具在 `tests/conftest.py`。核心逻辑在 `collector/scheduler`，来源准入在 `collector/sources`，本地执行日志在 `commons/storage.py`。不将采集覆盖率替代课程要求的清洗、消歧、排序和统计覆盖率。

## 运行和重放

从仓库根执行。虚拟时钟只适用于本地合成来源，快速推进到相同限速/退避时点；省略该选项时按真实等待时间运行。

```powershell
python -m collector demo --virtual-clock
python -m collector replay build/collector/synthetic-receipts.jsonl
python -m collector replay build/collector/synthetic-receipts.jsonl
```

重复运行 `demo` 复用同一任务及已落盘分片，重复 `replay` 的状态与计数保持一致。演示产生 2 条成功、1 条失败的部分成功结果；采集 SUCCESS 与 resultStatus=partial_success 分列，回放结果的 downstreamAvailable=false，下游索引完成由后续集成提供。

仓库自带 [合成回执](./samples/synthetic-receipts.jsonl) 和对应快照，无需先运行采集即可重放：

```powershell
python -m collector replay data-plane/samples/synthetic-receipts.jsonl --db build/collector/sample-replay.sqlite3
```

快照包含 synthetic=true、SYNTHETIC 标题、.invalid 来源 URL，以及 source_code/source_url/fetched_at。`validate_source(source, formal=True)` 拒绝合成数据进入正式链路；后续 ETL 接入必须保留此门禁。

## 配置与目录

[配置样例](./.env.example) 列出 ASP_COLLECTOR_* 环境变量；Settings 直接读取进程环境，不自动读取 .env。所有路径相对启动工作目录。源注册入口为 [synthetic-sources.json](./config/synthetic-sources.json)，只支持 access_method=synthetic，绑定 [固定输入与失败序列](./config/synthetic-pages.json)。

| 路径 | 职责 |
| --- | --- |
| commons/config.py | 统一配置：日志库、快照目录、注册表、默认重试 3 次及超时 1800 秒 |
| commons/storage.py | SQLite 事务及私有执行日志/本地回执；不访问 admin 私表 |
| collector/models.py | Pydantic v2 模型、UTC 时间和严格事件字段 |
| collector/sources/ | 合成源准入、有效参数与固定分页输入 |
| collector/scheduler/engine.py | 状态迁移、原子分片领取、游标、幂等动作与执行审计 |
| collector/scheduler/limiter.py | 按域名原子申请配额并登记在途租约 |
| collector/scheduler/worker.py | 单步采集，快照原子替换成功后确认分片 |
| collector/replay.py | 本地消费者夹具、持久化事件去重与旧 attempt/任务版本隔离 |

## 执行与集成边界

- 所有工作进程共用同一个 ASP_COLLECTOR_DB_PATH。SQLite 在本机事务内扣减域名配额，按更严的源配置、Crawl-delay、默认 10 秒与硬下限 2 秒执行，并发最多 2。不同机器部署时需接入统一的配额存储，本地文件不提供跨主机配额。
- 租约在分片结束或异常时释放。进程被强制终止时保留租约并停止继续放行；确认原进程退出后才可释放其租约并调用 Engine.unclaim 恢复分片。成功分片与游标持久化，重新创建 Engine 后继续未完成分片。不要让多个虚拟时钟演示进程共用真实运行的配额库。
- Engine.action 是离线控制夹具，幂等键绑定任务、主体、动作和版本；stop 阻止新领取，工作端排空后 acknowledge_stop 才进入 STOPPED。仅 FAILED 可 reopen，attempt 递增，成功分片按 taskId+shardId 复用，旧回执隔离。
- Execution.version 是本地演示投影顺序。生产权威状态与条件版本归 admin；MQ 接入需消费 requested/stop 事件并核对权威版本，本任务不提供管理 HTTP 接口或修改 col_task。
- Shard.seq 为本地分片序号；冻结分片回执不含 seq，因此回执保持契约原样。任务回执按 attempt/taskVersion 排序；分片按成功业务键及 eventId 去重，异内容拒绝并记录。事件与本地执行状态同事务保存，导出保留原 eventId，后续 MQ 发布可据此重放。
- 非法迁移被拒绝并记录；重试为 RUNNING→RETRYING→RUNNING，指数退避 base 2 秒、抖动及 300 秒上限；耗尽后 FAILED。进度以 30 秒或 10% 变化触发。

数据面写业务库的唯一入口仍是 etl/merge。本地 SQLite 为执行日志和演示消费者夹具，快照为本地文件，生产 OBS、MQ 和业务事务验证不在本次完成范围内。
