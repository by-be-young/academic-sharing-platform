# TASK-backend-001 · 后端连通性骨架

> **上游依据**：用户明确要求“帮我搭一下后端 能ping通就行 不涉及具体业务功能”。
> **下游文档**：现状导航、后端 README、交接与 AI 日志。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-10-11 | 吴昌骏 | 初版 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-10-11 | 吴昌骏 | 建立文档 |

## 范围

| 项 | 内容 |
| --- | --- |
| 状态 | 已通过；构建与 HTTP 验证通过，用户已授权提交并推送共同维护分支；发布以 Git 记录为准 |
| 阶段 / 小组 | 工程基础 / 共同维护，不计 A/B 独立对照 |
| 执行者 / 模块责任人 | Codex 受用户委托执行；人工模块责任人沿用团队安排，姓名留空 |
| 发布分支 / 实现基线 | integration/backend-bootstrap / dd343eae4500237fe05412dc3c061e077fa495b1；不直推 develop/master，不合并 |
| 独立对照项 / 冻结点 | 不适用；本次仅共同工程骨架，无 A/B 冻结 |
| 范围 | services 启动与构建；非业务 ping 契约；根/现状入口；任务、提示词、评估与日志 |
| 提示词 | PRM-CODEGEN-006，先登记再实现 |
| SPEC / 人工检查点 | 不涉及核心业务 SPEC、业务规则、DDL 或权限决策；用户已授权非业务搭建，成果仍待人工 PR 评审 |

## 验收与验证

- JDK 21 可通过 Maven Wrapper 构建可执行 JAR；不依赖数据库或其他中间件。
- 实际启动后 GET /ping 与 /api/v1/ping 返回 HTTP 200、text/plain、pong。
- 未定义路径返回 404，不引入业务功能。
- 文档检查与 diff --check 通过；不报告业务覆盖率。

实际验证：在 services 执行 `./mvnw.cmd -B -ntp verify`，两个 reactor 项均 SUCCESS。
启动 `asp-core/target/asp-core-0.1.0-SNAPSHOT.jar` 后，两个 ping 路径均为 200、text/plain;charset=UTF-8、pong；
`/not-a-route` 为 404。未运行 Docker、前端代理、macOS/Linux 或业务测试。
首次 Maven 缓存写入及首次 Java 回环连接受沙箱限制，获工具批准后在沙箱外成功执行，无需改业务代码。

## 改动与接续

工程：services/pom.xml、services/asp-core、services/mvnw*、services/.mvn/wrapper。
接口：contracts/openapi/core.openapi.yaml。
同步服务/契约入口、README、现状导航、任务索引、提示词清单与执行记录。
最终验证与接续见[交接单](../交接/TASK-backend-001-20261011-交接.md)。

## 同任务后续：Java 运行时升级

- 用户于 2026-10-13 授权将 Java runtime 升级到当前最新 LTS Java 25，并自动执行。
- 改动范围：`services/pom.xml`、`services/asp-core/Dockerfile`、Java 服务入口文档、项目导航、脚本环境说明与提示词登记。
- 保持 Spring Boot 3.x、Maven Wrapper 3.9.9、ping 契约和业务范围不变；为支持 Java 25 将 Spring Boot 3.3.13 升至兼容的 3.5.16。
- Java 21 基线 `./mvnw.cmd -B -ntp clean test-compile` 已通过；Java 25 目标验证与最终结果记录在交接单。

## 同任务后续复测

新增改动范围：.gitignore 的 services/.run/ 忽略规则与后端 README 的运行说明。
PowerShell 实测发现运行日志占用构建目录；核对并停止旧实例，clean verify 通过，运行日志迁至 .run 后恢复 8080。
JAR 和 Maven Wrapper 启动方式各 4 项 HTTP 检查，8/8 通过；18080 临时实例已停止，无应用逻辑修改。
实际进程、命令与限制见交接的复测段；状态仍为已评审、未提交/推送。

## 2026-10-27 目标 JDK 复测

- 当前配置已满足目标：Java 25、Spring Boot 3.5.16、Maven Wrapper 3.9.9；本轮未修改源码、依赖或接口契约。
- 初次使用本机默认 JDK 21 执行时因 `--release 25` 不受支持而失败；安装可信 Microsoft Build of OpenJDK 25 后重跑。
- `cd services; .\mvnw.cmd -B -ntp clean test-compile`、`clean test`、`verify` 均 BUILD SUCCESS；当前无测试源文件，Surefire 报告 No tests to run。
- 使用目标 JDK 启动打包 JAR 于临时端口后，`/ping` 与 `/api/v1/ping` 均返回 HTTP 200、`text/plain;charset=UTF-8`、`pong`；临时进程已停止。
- Java 25 运行时升级无需新增代码改动；容器镜像、POM、入口文档与历史升级记录已保持一致，仍待人工 PR 评审。
