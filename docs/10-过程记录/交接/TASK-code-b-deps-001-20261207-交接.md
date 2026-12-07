# B 组检索服务依赖残余修复 · 交接

| 字段 | 内容 |
| --- | --- |
| 任务 / 小组 | C1-06 前置：修复 C1-05 合入后的依赖残余 / B |
| 状态 | 本地修复完成，验证通过；待推送与 PR 合入 `group-b/stage-code` |
| 负责人 | 刘正阳 |
| 审核人 | TODO |
| 基线 | a9c8057d（`group-b/stage-code`，含 C1-01～C1-05） |
| 分支 | `fix/backend/c1-06-deps` |
| 目标 / 允许范围 | 只对齐 `search-service` 的产物名与统一响应、追踪接入；不改检索语义、排序、分面、别名与索引映射，不改契约与 DDL |
| 提示词 | [PRM-CODEGEN-012](../../../prompts/codegen/PRM-CODEGEN-012-B组检索服务依赖对齐.md) |

## 改了什么

| 文件 | 改动 | 原因 |
| --- | --- | --- |
| `services/search-service/pom.xml` | `artifactId` 由 `asp-search-service` 改为 `search-service` | 产物名与 `Dockerfile` 的 `COPY search-service/target/search-service-0.1.0-SNAPSHOT.jar` 对齐；其余六个模块同名同构 |
| `services/search-service/src/main/java/com/asp/search/web/SearchController.java` | 改用 `HttpBaseline.traceId(request)` 取追踪号，成功与 400 均用 `ApiResponse` 信封返回 | 此前自造 `trace-<uuid>`，忽略网关透传的 `X-Trace-Id`；400 响应缺 `details` 字段，与统一错误结构不一致 |
| `services/search-service/src/test/java/com/asp/search/web/SearchControllerTest.java` | 新增「沿用 X-Trace-Id」「缺失时由过滤器补值」「400 含空 details」用例 | 把上述行为固定成可回归的断言 |
| `services/search-service/README.md` | 用例数由 26 更新为 29，补 `ProjectionConsumerTest` | 文档与实际测试一致 |
| `services/search-service/docs/样本查询与结果.md` | 产物名、端口 8082→8083、追踪号示例、400 响应体 | 原示例沿用旧产物名与旧端口 |

## 验证及输出

```powershell
cd services
.\mvnw.cmd -B -pl search-service -am verify      # BUILD SUCCESS；search-service 29 用例，0 失败
```

本机三进程实跑（`ASP_AUTH_JWT_SECRET`、`ASP_SERVICE_TOKEN` 均取 32 位以上临时值）：

```text
GET /api/v1/search/outputs?type=paper   X-Trace-Id: c1-05-sample-001
→ 200，响应头 X-Trace-Id: c1-05-sample-001
→ {"code":0,"message":"ok","data":{...},"traceId":"c1-05-sample-001"}

GET /api/v1/search/outputs              X-Trace-Id: c1-05-sample-002
→ 400，{"code":40001,"message":"参数不合法: 40001","details":[],"traceId":"c1-05-sample-002"}
```

## 阻塞与缺口

- 真实 ES 与 MySQL 未接入，沿用 C1-05（内存 `OutputIndex`）、C1-04（SQLite 写入口）既有缺口，不在本次修复范围。
- Docker 守护进程未启动，容器构建未实跑；只核对了产物名与 `Dockerfile` 一致（构建产物为 `search-service-0.1.0-SNAPSHOT.jar`）。
- 服务启动依赖 `ASP_AUTH_JWT_SECRET`（≥32 字节）与 `ASP_SERVICE_TOKEN`（≥32 字符），文档已写明，C1-10 的 Compose 需注入。

## 下一步

1. 推送 `fix/backend/c1-06-deps`，向 `group-b/stage-code` 开 PR；
2. 审核人核对 `git diff --diff-filter=D --name-only origin/group-b/stage-code HEAD` 为空（本次无删除）；
3. 合入后再从 `group-b/stage-code` 拉 C1-06 分支开工。

## 第二轮：真实 ES 下发现并修复的别名脚本缺陷

五容器起来后按 C1-05 交付物实际执行 `scripts/switch-alias.ps1` 与 `scripts/rollback-alias.ps1`，发现两个缺陷：

| 缺陷 | 现象 | 修复 |
| --- | --- | --- |
| 首次切换失败 | 集群上尚无 `asp_outputs` 别名时，`Invoke-RestMethod /_alias/asp_outputs` 返回 404；脚本顶部的 `$ErrorActionPreference = "Stop"` 使其成为终止错误，`-ErrorAction SilentlyContinue` 无法吞掉，脚本直接退出，别名建不出来 | 改为 `try/catch` 并显式 `-ErrorAction Stop`，把 404 视为“别名尚不存在” |
| 退出码与契约不符 | 非法物理名、目标索引缺失时用 `Write-Error` 报错，在 `Stop` 偏好下先抛终止错误，实际退出码恒为 1，声明的 2/3 从未生效 | 改用 `[Console]::Error.WriteLine` + `exit 2/3`，与脚本头部约定一致 |

修复后在真实 ES 上的执行记录：

```text
首次切换  switch-alias -Target asp_outputs_v1   → Alias asp_outputs -> asp_outputs_v1 done. Previous:
切换      switch-alias -Target asp_outputs_v2   → done. Previous: asp_outputs_v1
别名查询  GET /asp_outputs/_doc/1               → v2 doc
回滚      rollback-alias -Target asp_outputs_v1 → Alias asp_outputs rolled back to asp_outputs_v1
回滚校验  GET /asp_outputs/_doc/1               → v1 doc
失败路径  switch-alias -Target asp_outputs_v9   → exit 3，别名仍指向 asp_outputs_v1
失败路径  switch-alias -Target bad_name         → exit 2，别名不变
失败路径  rollback-alias -Target asp_outputs_v9 → exit 3，别名不变
```

测试索引与别名在验证后已删除，ES 恢复为空集群。

注意：`services/search-service/scripts/*.ps1` 默认受执行策略限制，需 `powershell -ExecutionPolicy Bypass -File ...` 或先 `Set-ExecutionPolicy -Scope Process Bypass`。
