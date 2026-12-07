# scholar-service

提供门户只读接口、API ping 和 MySQL 就绪检查。默认监听 `127.0.0.1:8082`，可设置 `ASP_SERVER_ADDRESS`、`ASP_SERVER_PORT`。
MySQL 使用 `ASP_DB_URL`、`ASP_DB_USER`、`ASP_DB_PASSWORD`。

从 `services/` 目录打包并启动：

```powershell
.\mvnw.cmd -pl scholar-service -am package
java -jar scholar-service/target/scholar-service-0.1.0-SNAPSHOT.jar
```

通用启动顺序与 `/health/live`、`/health/ready` 验收见 [services README](../README.md)。

## 学者门户

- `GET /api/v1/scholars/{id}` 返回基础档案及研究领域、成果计数两个面板。领域时间取档案版本，计数时间取该学者已发布公开成果的最新事实时间，空索引或缺少时间字段时取读别名指向的索引创建时间。读失败时保留同档案版本和有效授权下已读到的值，状态为 `stale` 并沿用旧时间。首次读取失败为 `unavailable`，值和时间均为 `null`。成功时可以返回空列表或零。
- `GET /api/v1/scholars/{id}/outputs`、`/timeline` 按类型和页码浏览公开成果。成果用 `asp_outputs` 读别名，作者认领状态批量读取本域当前有效授权。ES 连接通过 `ASP_ES_ENDPOINT`、`ASP_ES_USER`、`ASP_ES_PASSWORD` 配置。
- `GET /api/v1/scholars/{id}/completeness` 返回本人门户维护提示。未关联成果来自当前有效授权对应的已核验认领佐证，只报告实际仍公开且缺少署名关联的成果。受限门户与维护入口每次读取未撤销授权，受信身份沿用 C1-02 的网关注入及 `ASP_AUTH_SERVICE_KEY`。页面只向网关发送常规 API 凭证。

契约与集成验证见 [C1-06 交接](../../docs/10-过程记录/交接/C1-06-20261206-交接.md)。
