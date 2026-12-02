# data-plane/ — Python 数据面（采集 / 处理 / 分析）

> 采集侧已落地 Python 工程配置、六态状态机、域名限速与分片回执（C1-03）；ETL 与分析模块仍按规划推进。
> 先读本目录 AGENTS，按相关 SPEC/契约实现，不将下列设计清单中尚未落地的部分当作已实现能力。

数据面与业务面**物理隔离**：通过 OBS 快照 + 消息队列与 `services/` 交互，不通过 HTTP 互调，保证可重放、可重试、可观测。

| 模块 | 职责 | 关键子目录 |
| --- | --- | --- |
| `commons/` | 共享：Pydantic Settings 配置、结构化日志、OBS/MySQL/ES/MQ 客户端、数据契约模型、幂等工具 | `config/` `io/` `models/` |
| `collector/` | 多源采集、调度、限速、快照落 OBS、任务状态机 | `spiders/` `pipelines/` `scheduler/` `sources/` |
| `etl/` | 清洗 → 去重 → 消歧 → 归并 → 写事实库 → 建索引 → 数据质量门禁 | `clean/` `dedup/` `disambig/` `merge/` `index/` `dq/` |
| `analytics/` | 离线统计、共现网络、主题模型、推荐 | `rankings/` `cooccurrence/` `topics/` `recommend/` |

## 合规红线（强制）

1. 新数据源必须在 `collector/sources/` 注册，且必须声明 `robots_allowed`、`license`、`rate_limit`；任一缺失 → 任务**拒绝启动**；
2. 单域名 ≤ 1 req/s、并发 ≤ 2，遵守 `Crawl-delay`；
3. 禁止采集收费数据库、需登录站点、验证码站点；禁止采集个人隐私字段；
4. 每条记录必须保留 `source_code`、`source_url`、`fetched_at`，支持追溯与下架。

## 工程约定

- `jobs/` 下每个任务入口必须**幂等**且可独立执行（幂等键 = `taskId + shardId`）；
- 数据结构一律用 Pydantic v2 建模，与 `contracts/schemas/` 对齐；
- **唯一**允许写业务库的入口是 `etl/merge`，其他模块只读；
- 每个模块配 `Dockerfile`，可独立调度（本地 APScheduler / 云端 K8s CronJob）；
- 核心算法（清洗、去重消歧）单元测试行覆盖率 **≥ 80%**，夹具取 `data/samples/`。
## 启动与测试（采集侧已落地）

从仓库根执行：

```bash
python -m pip install -e "./data-plane[test]"
python -m pytest tests/unit/collector tests/collector
```

已落地模块：

| 模块 | 职责 |
| --- | --- |
| collector/state_machine.py | 六态状态机、esultStatus、计数口径、分片回执幂等与旧回执丢弃 |
| collector/ratelimit.py | 按域名共享的令牌与并发控制，遵守 1 req/s、并发 2 与 Crawl-delay |
| collector/replay.py | 合成来源回放，产出可序列化回执样本 |

合成来源：data/synthetic/collector_seed.json（固定分片序列，含重复回执与旧轮次回执）。
本模块不访问真实站点，不写入业务库；ETL 与唯一写入口在 C1-04 落地。