# Java 服务 Agent 约束

先读根 `AGENTS.md`、`services/README.md`、本任务 SPEC/契约与架构 §5.3。
路径相对仓库根；当前尚无 Maven 工程，先确认目标服务与依赖，不照抄规划命令。

- 分层 api → application → domain ← infrastructure；domain 无 Spring/JPA/ES 依赖。
- 服务间只经 contracts；禁止跨服务直连数据库或共享 infrastructure。
- 事务边界在 application；Outbox/幂等按已批准规范实现。
- DDL/迁移人工逐行复核；接口变化先改契约/SPEC，由接口负责人确认。
- JDK/Maven 工程落地后补真实构建/测试入口，中文注释说明类与关键方法职责。
- 不为规划服务新增空壳依赖；只在任务范围内实现并交接。
