# search-service

学者检索 `GET /api/v1/search/scholars` 从 `asp_scholars` 读别名查询已发布的公开档案。
必填姓名 `q`，可按 `institutionId`、`field` 过滤和分面，支持相关性或姓名排序。
请仅向该索引发布可公开的姓名、机构与领域。只含编号和认领状态的作者投影不能按姓名命中。
同名、分面、权限边界与停采查询的复现入口见 [C2-11 复核](../../docs/10-过程记录/交接/C2-11-A组阻塞项复核.md)。

通过 Elasticsearch 集群健康 API 检查就绪。默认监听 `127.0.0.1:8083`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
Elasticsearch 使用 `ASP_ES_ENDPOINT`，启用认证时填写 `ASP_ES_USER` 和 `ASP_ES_PASSWORD`。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl search-service -am package
java -jar search-service/target/search-service-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。

## 成果检索

`GET /api/v1/search/outputs` 按 [OpenAPI](../../contracts/openapi/search.openapi.yaml) 接收重复查询参数。同一字段内取并集，跨字段取交集，分面统计整组过滤结果。实体可见性由 ETL 的公开投影控制。

```powershell
curl.exe 'http://127.0.0.1:8083/api/v1/search/outputs?type=paper&type=patent&field=A&field=B&institutionId=11&institutionId=12&yearFrom=2024&yearTo=2024&facets=type&facets=field&facets=institutionId&facets=year&size=1'
```

响应的 `nextCursor` 用于后续页。追加 `cursor` 时省略 `page`，并保留原关键词、过滤条件及排序模式。读别名 `asp_outputs` 只用于打开 PIT，已有游标在别名切换后继续用原快照。PIT 空闲保活 2 分钟，游标最长有效 15 分钟。多实例部署时为各实例配置相同的高熵 `ASP_SEARCH_CURSOR_KEY`，使游标可跨实例验证。单实例未配置时使用进程随机密钥，重启后旧游标失效。

日期未知时，`relatedDate` 返回 `{"value":null,"precision":"unknown"}`。作者认领状态通过 `asp_scholars` 读别名按当前页去重、批量读取，使用已发布的 `claim_status`。部署时应先初始化该别名并发布公开成果作者的学者投影。投影缺失时，带作者的检索结果返回 `50301`。认领状态只用于展示，成果筛选、排序、分面和翻页仍使用原成果快照。

C1-05 的相关性采用标题加权的 Elasticsearch 文本匹配。引用量与时间排序分别使用对应字段，再按相关性和唯一成果标识打破并列。

索引初始化、消费、切换和本地联调命令见 [数据面 C1-05](../../data-plane/README.md#c1-05-成果索引投影)。
