# output-service

提供成果只读接口与健康检查。默认监听 `127.0.0.1:8084`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
成果事实读取 `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD` 配置的 MySQL。健康检查验证进程存活。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl output-service -am package
java -jar output-service/target/output-service-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。

数据库先执行 [V1 全库基线](../../infra/db/migration/README.md)，再按负责域执行认领服务的 V2 与本服务的 [V3 门户成果字段增量](db/migration/V3__portal_output_fields.sql)。V3 为专利发明人姓名与授权日期精度、项目负责人姓名、获奖年份及非论文摘要/关键词保存契约原值；详情读取同步返回这些字段。迁移验证使用新建空库。

## 成果详情

- `GET /api/v1/outputs/{id}` 返回类型专属字段、作者与署名机构、领域及公开来源。响应头 `X-Resource-Version` 来自成果事实版本，返回主体按冻结 OpenAPI。
- `GET /api/v1/outputs/{id}/related` 对公开标题、关键词和领域计算 TF-IDF 余弦相似度，稳定排序后返回至多 10 项；空 `items` 表示 `no_related`，与详情中的正式成果关联分开。
- `GET /api/v1/outputs/{id}/source-completeness` 返回公开来源引用数、已准入来源数和 SPEC-ETL-001 SRC-COMP-1 的七项著录缺项。`ASP_OUTPUT_COMPLETENESS_RULE_VERSION` 可配置并随响应回显；完整度只说明来源与著录是否齐全，不是学术质量评分。
- `GET /api/v1/outputs/{id}/supplement` 从已存摘要中提取问题与贡献句，返回 `generated=true` 和可公开追溯的来源链接；没有可用来源时链接数组为空，不能将提取说明当作原始研究结论。
- `POST /api/v1/outputs/{id}/corrections` 返回 HTTP 201，并将纠错意见与审计同事务写入，成果事实保持不变。以账号、成果和 `Idempotency-Key` 绑定回执；相同载荷重放返回原受理编号，不同载荷返回契约冲突码 40902。

页面 04 的四项响应样例见 [04-responses.json](04-responses.json)。空推荐按冻结契约返回 `items: []`，页面将其呈现为 `no_related`，不新增未定义的响应字段。

`ASP_OUTPUT_REFERENCES` 指向数据面和成果服务共用的快照文件。快照须包含 `approvedSources`，完整度据此统计已准入来源；缺少该字段时读取失败，避免将旧快照误显示为零个已准入来源。数据面重建、回退、增量投影会更新快照。仅更新名称、认领展示状态或准入状态时，可执行 `python -m etl.index.references --output <快照文件>` 重新发布。父目录须已存在，成果服务使用只读挂载。配置、复现和失败状态见 [C1-06 交接](../../docs/10-过程记录/交接/C1-06-20261206-交接.md)。
