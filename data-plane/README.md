# Python 数据面

C1-03 已实现可安装的合成采集工程：六态执行状态机、分片日志及游标、同域跨进程共享配额、退避重试、停止确认、失败重开和离线回执重放。采集器仅从本地合成 JSON 读取，不执行网络请求。C1-04 增加清洗/去重/分流、MySQL 事务归并与 Outbox 发布适配，运行方式见本文末节；生产 OBS 适配与调度平台仍由后续任务交付。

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

数据面写业务库的唯一入口是 etl/merge。采集执行日志和合成 ETL 闭环使用隔离 SQLite 文件。

## C1-09 管理命令与回执适配

`collector.admin_adapter.AdminCommandAdapter` 消费冻结 `collection.task.requested/stop`，校验来源配置版本、持久保存命令幂等记录、对齐 admin attempt/version 并保留其 operationId。仅用于当前合成来源，分片为已登记的两个页面；不直接访问 admin 私有状态或业务库。自动重试发 `collection.task.failed(retryable=true)`，重试耗尽或不可重试发 false；回放与管理端分别映射到 RETRYING/FAILED。

仓库根执行 `python -m pytest tests/collector/test_admin_adapter.py tests/collector/test_admin_contract_examples.py -q`。先按 [admin-service](../services/admin-service/README.md) 完成 Maven verify，设置 `ASP_ADMIN_LIVE=1` 后执行 `python -m pytest tests/collector/test_admin_live.py -q --basetemp=build/admin-live`，可运行 Java HTTP→离线命令→Python 执行→回执→HTTP 的六态实进程验证。认证为契约替身，消息为离线文件；真实 JWT、MQ 与治理事实写入另行集成。详见 [C1-09 交接](../docs/10-过程记录/交接/C1-09-20261207-交接.md)。

修订：2026-12-07，雷俊杰，新增 C1-09 管理命令与重试回执协议对齐，未评审。

署名修订：2026-12-07，雷俊杰，按用户补充指令明确 C1-09 本阶段负责人为雷俊杰、审核人吴昌骏；原默认署名记录保留，当前署名以本条为准，未评审。

发布修订：2026-12-07，雷俊杰，已确认完成 C1-09 提交前检查，留痕评审已通过并授权提交推送；非作者审核人为吴昌骏，待审核，实际发布结果见交接记录。

## C1-04 成果清洗、归并与 Outbox

`etl/clean` 依据 SPEC-ETL-001 对论文、专利、项目、获奖字段做纯函数归一；`etl/dedup` 实现精确主键、候选标题 Jaro-Winkler 与固定 v1 SHA-256 内容指纹；`etl/disambig` 按配置权重对作者匹配或送审；`etl/merge` 是唯一事实写入口。低置信度、缺失来源身份、ORCID/标识冲突与主领域冲突持久进入 `gov_governance_item`，不自动合并。

从仓库根执行：

```powershell
python -m pip install -e "./data-plane[mysql,mq]"
python -m etl demo --db build/etl/demo.sqlite3
python -m pytest tests/unit/etl tests/etl tests/events --cov=etl --cov-fail-under=80 --cov-report=term-missing --cov-report=xml:build/reports/etl-coverage.xml --junitxml=build/reports/etl-junit.xml
python -m pytest tests/etl/test_mysql.py -q
python -m etl publish
```

- demo 只读 [四类合成样本](./samples/etl-four-types.json) 并写显式隔离文件。重复执行复用 `taskId + shardId`，不增加事实或 Outbox。
- 生产数据库连接凭证仅从 `ASP_ETL_MYSQL_*` 环境读取；只访问已存在的 MySQL 8.0 基线，不创建数据库、DDL 或迁移。事实、扩展/关联、来源、审计、治理、幂等标记与 Outbox 同事务提交。
- `etl publish` 从已提交的 Outbox 逐条发布到部署预设 RabbitMQ 路由，等待 publisher confirm 后标记 `published_at`；确认前故障保留记录供相同 eventId 重投。凭证来自 `ASP_ETL_MQ_*`。`tests/events` 用持久本地投影视图验证事件幂等和旧版本拒绝，不冒充搜索服务。
- `tests/etl/test_mysql.py` 默认跳过。设置 `ASP_ETL_NATIVE_MYSQL=1` 后，它启动临时原生 MySQL 实例、加载既有 `infra/db/migration/V1__baseline.sql` 并关闭临时实例，不连接共享数据库。
- 新增成果和后续更新均沿用当前契约允许的 `output.ingested`，更新使用 `change=updated`。ETL-003 §2.5 P2 要求发 `output.corrected`，但现有 AsyncAPI 限定该事件 producer 为 `output-service`；本次按已选定口径登记冲突并沿用 `output.ingested`，未改契约。
- 基线未建专利类型、卷期、页码、项目分类和获奖颁奖单位列；其来源原值保留在归一审计快照，按缺失语义置空，不擅自扩列。没有发布的领域字典对应记录回滚并明确失败，未知领域入事实并创建治理通知。
- 本次完成四类最小事务与离线幂等分流；MinHash/LSH 百万级候选召回、授权来源的 OBS 执行编排、RabbitMQ 真实路由联通与 ETL 性能门槛需在相应基础设施可用时继续实测。

## C2-03 万级合成采集与增量

仓库根执行，安装要求沿用上面的数据面依赖。新目录名称必须包含 `synthetic`，生产 MySQL 写入口拒绝此验收夹具。

```powershell
python -m etl.incremental run --work-dir build/c2-03-synthetic
python -m etl.incremental run --work-dir build/c2-03-synthetic
python -m etl.incremental report --work-dir build/c2-03-synthetic
```

默认四类各 2,500 条，1,000 条分页；连续执行初采、不同任务重复抓取和每类第 1 条版本 2 增量。首次页面各注入一次可重试故障，原 Worker 按配置退避；虚拟时钟只用于 `.invalid` 本地来源。来源登记、原始输入、采集快照/回执、事实库、Outbox、ETL 游标与质量 JSON 都保存在指定目录。重复执行使用稳定任务与分片键；修改数量或分页参数使用新目录。旧 C1-04 SQLite 夹具不用于该命令。

来源、许可与署名通过 `col_source`、`out_source_ref` 关联查询；`attribution` 在清洗后进入既有来源引用列，不加入 v1 内容指纹。事实写入始终经 `etl/merge`；隔离验收发布函数只公开 `is_simulated=1` 的本地事实。`synthetic-index.sqlite3` 是持久离线索引适配器，消费真实生成的 Outbox 并使用既有 OutputIndex 投影与外部版本语义；它不提供 ES 分词或检索性能验收。

真实 ES 复现要求全新独立的本机 ES 8.15.3，安装仓库 IK/Pinyin 插件及 `data/seeds/synonyms.txt`。该命令使用冻结 Mapping、版本化物理索引、读别名、逐条/计数对账，重放全部 Outbox；首跑拒绝覆盖已有成果索引。

```powershell
python -m etl.incremental index --work-dir build/c2-03-synthetic --es-url http://127.0.0.1:9200
```

`report` 只从事实、来源、索引和执行日志复算：初采重复率为 `(输入数−新建数)/输入数`，重复抓取命中率为 `UNCHANGED/输入数`；分别报告，避免把重投放大成新增数据。完整率沿用 SRC-COMP-1 七项，输出字段槽位分母、逐字段缺失和整条完整比例。非论文的摘要为空，报告保留这些缺项。

实现/验证边界见 [C2-03 交接](../docs/10-过程记录/交接/C2-03-20261217-交接.md)。

## C1-05 成果索引投影

从仓库根执行。使用现有 MySQL 基线和包含 IK 插件、种子词典的 Elasticsearch 8.15.3。连接配置沿用 `ASP_ETL_MYSQL_*`、`ASP_ETL_MQ_*` 与 `ASP_ES_*`，RabbitMQ 使用部署提供的 exchange。

```powershell
python -m pip install -e "./data-plane[test,mysql,mq]"
python -m etl.index rebuild --version 1
python -m etl.index consume
```

在另一个进程运行 `python -m etl publish` 投递已提交的 Outbox。消费队列是 `asp.search.output.ingested`，永久失败和重试耗尽进入 `asp.search.output.ingested.dead`。消费者用事实版本作为 ES 外部版本，成果标识作为文档 ID。事实授权公开后才投影详情，私有和已删除成果只保留用于版本比较的隐藏标记。已有 C1-04 归并默认不将 `is_public` 置为真，验收时使用明确标记可公开的合成事实。

C1-06 部署在 `etl.index` 和成果服务配置同一 `ASP_OUTPUT_REFERENCES` 文件。父目录由部署创建，数据面可写，成果服务只读。重建、回退及读取到同版本增量事件时，先原子发布参考快照，再开放索引切换或写入的结果。门户计数使用冻结 Mapping 中的 `updated_at` 取得发布事实的时间水位。独立刷新参考数据可用 `python -m etl.index.references --output <快照文件>`。

```powershell
python -m etl.index rebuild --version 2
python -m etl.index rollback --from-version 2 --to-version 1
```

重建复用冻结模板的 Mapping 和分析器。模板注册时由运维入口单独管理别名，防止新索引一建立即对外可读。新版本逐条对账并核对计数后原子切换，已建版本保留。若验证失败，查明原因后使用大于已建版本的新编号重试。切换响应不确定时读取真实指向并恢复原别名。回退前将切换之后的事实变化补到旧索引，再核对并切回。

回填和切换期间复用 ETL merge 锁，暂停事实归并与增量投影，线上读请求仍使用当前别名或已有 PIT。这是 C1-05 的小样本重建方式。保留旧索引至少 7 天以支持回退，清理前考虑活动 PIT。

执行隔离联调前，用 Maven `verify` 生成 search-service JAR，再将 `ASP_SEARCH_TEST_ES` 指向全新的独立 ES 实例。设置 `ASP_SEARCH_TEST_RABBIT=1` 并配置独立 RabbitMQ 的 `ASP_ETL_MQ_*`，可追加真实 Outbox 确认与死信验证。

```powershell
python -m pytest tests/etl/test_output_index.py tests/etl/test_output_search_live.py -q
```

同一份固定样本匹配成果 `101、102、103`。分面手算为类型 paper 2、patent 1，领域 A 2、B 2，机构 11 与 12 各 2，年份 2024 为 3。合成事实由测试创建在隔离 SQLite 中。测试保留独立 ES 的索引以便核查，复测使用新的隔离实例。
