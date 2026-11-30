# services/ — Java 业务服务（Maven 多模块）

> 当前已有 `asp-core` 最小启动工程，仅提供 HTTP ping；下表业务模块仍为规划。
> ArchUnit、数据库与全栈部署入口在代码阶段落地。先读本目录 AGENTS 与根现状导航。

## 当前可运行入口

需要 JDK 25。在仓库根执行 `cd services`，Windows 用 `./mvnw.cmd -pl asp-core spring-boot:run`，
macOS/Linux 用 `sh mvnw -pl asp-core spring-boot:run`。默认端口 8080。
访问 `http://localhost:8080/ping` 返回 `pong`。打包使用 `./mvnw.cmd verify`。
详细说明与验证范围见 [asp-core/README.md](./asp-core/README.md)。
Maven 聚合目前仅包含 asp-core；其他业务目录不参与构建，不提供数据库迁移或业务测试。

| 模块 | 职责 | 依赖的存储 |
| --- | --- | --- |
| `commons/` | 共享内核：统一响应、异常体系、TraceId、审计、工具类 | — |
| `gateway/` | 统一入口：路由、鉴权校验、限流、CORS、TraceId 注入 | Redis |
| `auth-service/` | 用户、角色、权限、JWT 签发与刷新、令牌黑名单 | MySQL, Redis |
| `scholar-service/` | 学者档案、机构、门户、**认领申请与审核** | MySQL, Redis |
| `output-service/` | 学术成果（论文/专利/项目/获奖）、成果-学者关系、纠错 | MySQL |
| `search-service/` | 检索、分面过滤、排序打分、搜索联想、检索日志 | ES, Redis |
| `stats-service/` | 排行榜、机构/领域统计、合作网络、热点时序、推荐 | ES, MySQL（只读） |
| `admin-service/` | 采集任务管理、数据源配置、治理工作台、审计日志 | MySQL, Redis |

## 分层与依赖（ArchUnit 强制校验）

```text
api  →  application  →  domain  ←  infrastructure
```

- `api`：Controller + DTO，**不含业务逻辑**
- `application`：用例编排、事务边界、事件发布
- `domain`：实体、值对象、领域服务、仓储接口 —— **零框架依赖**（不得 import Spring/JPA/ES Client）
- `infrastructure`：仓储实现、MQ、ES、外部客户端、配置

## 约定

- 表名前缀按服务域隔离：`sch_` `out_` `clm_` `col_` `sys_` `sta_`，**禁止跨服务直接访问对方表**
- 服务间只通过 `contracts/` 契约通信，禁止共享 `infrastructure` 代码
- 数据库变更分层执行：`infra/db/migration` 是全库基线（当前 `V1__baseline.sql`）；服务只在自己的 `src/main/resources/db/migration/` 追加本域前缀表的增量，不重复创建基线表
- 每个服务必须提供 `README.md`（职责、依赖、启动方式、环境变量）与 `Dockerfile`
- 一致性：写业务表与 `msg_outbox` 在同一本地事务内（见设计文档 ADR-004）

## 部署节奏

一期按 [ADR-003](../docs/01-项目框架与架构设计.md#adr-003-服务划分粒度逻辑微服务--渐进拆分) 计划部署为 `asp-gateway` + `asp-core`（上述业务模块聚合）两个进程；二期按模块边界拆分为独立 Deployment。
