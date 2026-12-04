# Python 数据面 Agent 约束

先读根 `AGENTS.md`、`data-plane/README.md`、相关 collector/etl/stats SPEC 与架构 §8。
路径相对仓库根；C1-03 已建立 Python 合成采集工程，安装、测试及回放命令见 README；真实来源与生产 MQ/OBS 仍需独立验收。

- 数据源必须注册 robots_allowed/license/rate_limit，准入由人确认；不能实际绕过登录/验证码。
- 单域名 ≤ 1 req/s、并发 ≤ 2，遵守 Crawl-delay；任务幂等键 taskId + shardId。
- 写业务库唯一入口 `data-plane/etl/merge`；索引为派生视图，不改成直接双写。
- 阈值/消歧权重/统计口径依据已批准 SPEC，新增取舍交人决定。
- Python type hints；模块和关键函数有简洁中文职责说明，样本可重放、不得带隐私。
- 清洗/消歧/排序/统计四类至少三类覆盖率 ≥ 80%，必须有真实测试报告。
- 本任务落实工程与测试入口后更新现状导航；不上传 data/raw 原始大文件。
