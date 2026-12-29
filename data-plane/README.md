# Python 数据面

C1-03 已实现可安装的合成采集工程：六态执行状态机、分片日志及游标、同域跨进程共享配额、退避重试、停止确认、失败重开和离线回执重放。采集器仅从本地合成 JSON 读取，不执行网络请求。C1-04 增加清洗/去重/分流、MySQL 事务归并与 Outbox 发布适配，运行方式见本文末节；生产 OBS 适配与调度平台仍由后续任务交付。C2-03 增加 12 个带标识合成来源的万级采集、增量游标、来源登记校验与本地离线投影质量报告入口，见文末“C2-03 万级合成数据采集与质量报告”。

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

修订：2026-12-07，雷俊杰，新增 C1-09 管理命令与重试回执协议对齐，已提交评审。

署名修订：2026-12-07，雷俊杰，按补充说明中指令明确 C1-09 本阶段负责人为雷俊杰、审核人吴昌骏；原默认署名记录保留，当前署名以本条为准，已提交评审。

发布修订：2026-12-07，雷俊杰，已完成 C1-09 提交前检查，留痕评审已通过并授权提交推送；审核人吴昌骏，复核记录见交接单与 PR，实际发布结果见交接记录。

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

实现/验证边界见 [C2-03 交接](../docs/10-过程记录/交接/C2-03-20261217-A组交接.md)。

## C1-05 成果索引投影

从仓库根执行。使用现有 MySQL 基线和包含 IK 插件、种子词典的 Elasticsearch 8.15.3。连接配置沿用 `ASP_ETL_MYSQL_*`、`ASP_ETL_MQ_*` 与 `ASP_ES_*`，RabbitMQ 使用部署提供的 exchange。

```powershell
python -m pip install -e "./data-plane[test,mysql,mq]"
python -m etl.index rebuild --version 1
python -m etl.index consume
```

在另一个进程运行 `python -m etl publish` 投递已提交的 Outbox。消费队列是 `asp.search.output.ingested`，治理事件消费队列是 `asp.search.governance.applied`，永久失败和重试耗尽分别进入 `asp.search.output.ingested.dead` 与 `asp.search.governance.applied.dead`；`consume` 同时消费两类队列并按受影响成果重读事实、更新检索投影与引用。消费者用事实版本作为 ES 外部版本，成果标识作为文档 ID。事实授权公开后才投影详情，私有和已删除成果只保留用于版本比较的隐藏标记。已有 C1-04 归并默认不将 `is_public` 置为真，验收时使用明确标记可公开的合成事实。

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

## C2-03 万级合成数据采集与质量报告

`data-plane/bulk` 串联 C1-03 采集引擎、C1-04 清洗/去重/归并唯一入口与 C1-05 `OutputIndex` 契约，在带明确标识的合成数据上完成万级四类成果入库、增量更新、重复抓取幂等、失败重试、来源登记与索引投影。合成清单为 [c2-03-synthetic-catalog.json](./config/c2-03-synthetic-catalog.json)，包含 4 类成果 × A/B/C 共 12 个来源，域名均为 `.invalid`，记录保留 `synthetic=true`、`SYNTHETIC ` 标题前缀和 `is_simulated=1`；不把合成数据写成真实来源或许可。来源登记校验位于 `etl.merge.registration`，要求 `robots_allowed=true`、非空 `license` 与 `attribution`，有效间隔取 `max(Crawl-delay, 配置间隔（缺省 10 秒）, 硬下限 2 秒)`，存储速率不超过 1 req/s、并发不超过 2。

从仓库根执行（PowerShell 先设置 `$env:PYTHONPATH = "data-plane"`；bash 可用单行 `PYTHONPATH=data-plane python -m bulk --work-dir build/c2-03`）：

```powershell
$env:PYTHONPATH = "data-plane"
python -m bulk --work-dir build/c2-03
python -m pytest tests/bulk -q
```

全链路默认在 `build/c2-03/` 生成 `report.md`、`report.json`、`duplicate-audit-sample.json`、`source-registration.json`、`collector-events.jsonl`、隔离事实库 `facts.sqlite3`、采集执行库 `collector/` 与离线投影库 `index/local-index.sqlite3`；`build/` 已在 `.gitignore` 忽略，不入库。重复执行同一命令复用执行库、事实库与投影索引，采集回执与 merge receipt 幂等重放，不增加重复事实或 Outbox。固定口径：

- **有效成果**：`deleted=0 AND merged_into IS NULL AND is_public=1`，按 `out_output.output_type` 分类；本合成报告全部成果均为公开合成数据，与统计发布、读取、分析共用同一分母；报告同时列四类成果数、采集源记录、来源引用、Outbox 与隐私正则扫描结果。
- **采集阶段重复源记录比例**：`out_source_ref 总数 - 关联的不同成果数` 除以固定的基础采集源记录数（任务回执 `fetched` 总和，11000）。该口径与 SRS 残余重复率分别统计，分母固定为基础采集源记录数。
- **SRS §7.3.4 残余重复率**：固定种子分层抽样（每类 250 条，合计 1000 条），按合成构造真值判定同一类型内 `external_id` 尾 6 位规范键是否重复。该真值不是人工逐条核验，报告与抽样文件均明确标注。
- **完整率**：按固定必填字段集合计算有效非空格子数 / 适用必填格子数（获奖 9 格，论文、专利、项目各 10 格）；不适用字段不进入分母，空值与占位符不算有效，不使用默认文本填充。
- **来源与许可分布**：来源表读取 `col_source` 登记状态、robots、许可、attribution 与有效速率；许可分布按 `out_source_ref` 和有效成果许可组合分别统计，归属标注覆盖率为 100% 检查项。
- **索引投影**：本机无可用 Docker/Elasticsearch 时，`etl.index.local.LocalElasticsearch` 复用 `OutputIndex` 重建、对账、别名与回滚契约，将投影写入隔离 SQLite；报告固定标注 `index_mode=offline-local-projection` 与 `real_elasticsearch_verified=false`，不冒充真实 ES 联调。
- **运行边界**：事实写入只经 `data-plane/etl/merge`（`Merger(formal=False, publish_synthetic=True)`）；运行使用隔离 SQLite 夹具与虚拟时钟，未在真实 MySQL 基线执行迁移或事务验证。

本次实测指标、复现命令、限制与验收核对见 [C2-03 B 组万级合成数据采集质量报告](../docs/06-测试/C2-03-B组万级合成数据采集质量报告.md) 与 [C2-03 交接](../docs/10-过程记录/交接/C2-03-20261217-B组交接.md)。

修订：2026-12-18，王立斌，新增 C2-03 万级合成数据采集、增量游标、来源登记与离线投影质量报告说明，已提交评审。

## C2-03 真实公开源（OpenAlex API）正式链路

在合成链路与合成隔离门禁保持不变的前提下，`data-plane/bulk` 新增真实公开元数据源正式链路：只读调用 OpenAlex Works API（`https://api.openalex.org/works`）的公开元数据字段，接入 `Source` 真实源分支、来源登记、robots 预检、同域限速、cursor 分页、免费公开 API 增量过滤 `from_publication_date`（`source_version` 仍取 `updated_date` 的 UTC 时间戳）与重复抓取幂等验证，经 `clean_batch(..., formal=True)` 与唯一入口 `Merger(formal=True, publish_real=...)` 写入隔离事实库，再由 `OutputIndex` + `LocalElasticsearch` 生成离线投影报告。真实源配置模板为 [c2-03-openalex.json](./config/c2-03-openalex.json)，顶层与来源均显式 `synthetic=false`，登记字段包含 `robots_allowed=true`、`license=CC0-1.0`、`attribution` 与 `rate_limit`（间隔 10 秒、并发 1；有效间隔仍取下限 `max(Crawl-delay, 配置间隔, 2 秒)`）。OpenAlex 免费公开 API 对 `from_updated_date`/`from_created_date` 返回 HTTP 403（付费 daily sync 计划），配置校验只允许 `from_publication_date`，不调用付费过滤也不绕过付费限制。

**人工准入门禁**：仓库内配置保持 `permission_status=pending` 且 `publish_real=false`。前者须由数据负责人/合规责任人人工复核许可后改为 `approved`，后者须在人工复核公开范围后才能开启；代码只做配置校验，不代替审批。默认配置直接运行会在来源登记阶段失败关闭，不发起任何网络请求。只在离线测试中以临时副本注入批准值，不修改仓库内配置。

从仓库根执行（PowerShell 先设置 `$env:PYTHONPATH = "data-plane"`；bash 可用单行 `PYTHONPATH=data-plane python -m bulk --mode openalex --work-dir build/c2-03-real`）：

```powershell
$env:PYTHONPATH = "data-plane"
python -m bulk --mode openalex --work-dir build/c2-03-real
python -m pytest tests/bulk/test_real_source.py -q
```

离线测试通过注入 HTTP transport 与虚拟时钟覆盖：真实源 `synthetic=false` 分支与 `http_json`/公网域名/相对 `mock_data_ref` 绑定、人工批准门禁、robots.txt 失败关闭（含拒绝抓取、抓取前未预检、Crawl-delay 超限、404 永久失败与 503 可重试）、cursor 分页与增量过滤、429/5xx 重试与 4xx/主机不一致/超大响应/坏载荷分类、公开元数据白名单映射（摘要倒排重建、日期精度保留、隐私模式清洗且不落原始响应）、正式 `Merger` 拒绝合成记录、`publish_real` 公开策略、基础/增量/重抓全链路与重跑幂等。`data-plane/samples/openalex-works-mock.json` 是明确标注 `synthetic=true`、`mock=true` 的空响应边界样本，不是真实 OpenAlex 数据，也不用于在线验证证据。

运行输出在 `build/c2-03-real/`（已被 `.gitignore` 忽略）：`report.md`、`report.json`、`source-registration.json`、`collector-events.jsonl`、`collector/robots-preflight-*.json`、隔离事实库与执行/投影库。报告固定标注 `synthetic=false`、`index_mode=offline-local-projection`、`real_elasticsearch_verified=false`，并按 `transport_mode=mock|http` 区分离线替身与实际 `urllib` 传输。真实源正式链路未修改 MySQL 基线 DDL、OpenAPI 契约与既有 SPEC，事实仍只经 `etl/merge` 写入隔离 SQLite 夹具。

**2026-12-18 在线有限只读烟测**：在 `build/` 生成临时批准副本（`permission_status=approved`、`per_page=5`、`max_pages=1`、`publish_real=false`），未改仓库内 `pending` 配置、未使用 API key。首次增量阶段因 `from_updated_date` 返回 HTTP 403（付费 daily sync 计划）失败；改为免费公开 API 的 `from_publication_date` 后重跑退出 0，`transport_mode=http`：3 个任务（基础/增量/重抓）全部 SUCCESS，robots 预检 3/3 通过，基础/增量/重抓各取 5 条；有效入库成果 3 条（paper 3），公开投影 0 条（符合 `publish_real=false`），完整率 29/30=96.6667%，重抓幂等 `true`，10 项验收全通过。基础 5 条中有 2 条、增量 5 条因既有作者消歧候选进入 `gov_governance_item` 治理队列而未直接生成成果，相关源记录保留在 `out_source_record`，不是静默丢失；真实 MySQL/Elasticsearch 仍未联调。烟测产物位于被忽略的 `build/c2-03-real-smoke/`，不替代生产规模或真实 ES 验收。

本次离线与在线实测及复现记录见 [C2-03 真实源接入交接](../docs/10-过程记录/交接/C2-03-20261218-真实源接入交接.md)。

修订：2026-12-18，王立斌，新增 C2-03 真实公开源（OpenAlex API）接入、人工准入门禁、正式链路、离线测试与在线有限只读烟测说明，已提交评审。
