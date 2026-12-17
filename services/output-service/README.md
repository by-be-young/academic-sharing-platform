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
- `GET /api/v1/outputs/{id}/related` 按公开标题和关键词提供至多 10 项推荐，与详情中的正式成果关联分开。
- `GET /api/v1/outputs/{id}/source-completeness` 返回登记来源数、来源引用数及缺项。`ASP_OUTPUT_COMPLETENESS_RULE_VERSION` 可随部署配置记录规则版本。当前缺项检查针对可用来源、公开 URL、许可与署名。
- `GET /api/v1/outputs/{id}/supplement` 提供事实来源链接，使用 `generated=false`。

`ASP_OUTPUT_REFERENCES` 指向数据面和成果服务共用的快照文件。启用后，数据面重建、回退、增量投影会更新快照。仅更新名称或认领展示状态时，可执行 `python -m etl.index.references --output <快照文件>` 重新发布。父目录须已存在，成果服务使用只读挂载。配置、复现和失败状态见 [C1-06 交接](../../docs/10-过程记录/交接/C1-06-20261206-交接.md)。
