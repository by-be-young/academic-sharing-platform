---
id: PRM-CODEGEN-006
category: codegen
purpose: "建立仅提供 ping 的 Java 后端启动工程"
version: "1.0.0"
model: "未提供精确模型标识"
owner: "吴昌骏、林绍宁"
created: "2026-10-11"
lastEvaluated: "2026-10-13"
effectScore: 5
inputs: ["services/AGENTS.md", "services/README.md", "docs/项目现状与开发导航.md"]
outputs: ["services/pom.xml", "services/asp-core", "Maven Wrapper", "任务与验证记录"]
relatedSpec: "不适用；用户明确授权的非业务连通性骨架"
notes: |
  不引入数据库、鉴权或业务模块；必须实际启动验证 HTTP，不能以编译代替连通性。
  本轮按规范化后的文档可复用性评分，依据见 prompts/_evaluation/提示词文档规范化与评审报告.md；不新增运行或人工统计。
taskId: "TASK-backend-001"
group: "共同维护"
stage: "非业务后端骨架"
baseline: "dd343eae4500237fe05412dc3c061e077fa495b1"
---

# 后端连通性骨架

> **版本** v1.0 | **日期** 2026-10-11 | **负责人** 吴昌骏、林绍宁 | **评审状态** 已通过
> **上游依据**：用户本次请求、根 AGENTS、服务目录规范。
> **下游文档**：TASK-backend-001、AI 使用日志与交接。
> 本轮文档规范化与评分已初步验收通过（2026-10-13）；实测与业务决策的缺项按评审报告继续补齐。

## 1. 使用场景

用于搭建仅提供 HTTP ping 的 Java 启动骨架，不引入数据库、鉴权、采集或业务空壳。技术连通性不代表业务链路或中间件健康。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `services/AGENTS.md`、`services/README.md` | 服务目录边界与当前模块 |
| 2 | 现状导航、`services/pom.xml` | 实际 JDK、Spring Boot 与 Wrapper 配置 |
| 3 | `services/asp-core/README.md` 与 ping 契约 | 启动方式和响应判据 |
| 4 | 当前进程、端口及运行日志位置 | 避免影响已有服务或把 target 变成运行日志目录 |

本次历史基线为 `dd343eae4500237fe05412dc3c061e077fa495b1`；新任务应另核对实际基线，不复用历史端口状态。

## 3. 提示词正文

```text
你是 Java 后端工程维护者，搭建能够启动并 ping 通的非业务骨架。

【必读文件】
- services/AGENTS.md、services/README.md
- services/pom.xml、services/asp-core/README.md
- contracts/openapi/core.openapi.yaml
- docs/项目现状与开发导航.md

【约束】
1. 按项目 POM 的 java.version 与 Spring Boot 版本配置运行时，统一使用 Maven Wrapper；当前 develop 已升级为 JDK 25。
2. asp-core 提供 GET /ping 与 GET /api/v1/ping，均返回纯文本 pong。
3. 不接数据库、缓存、消息队列、鉴权或业务模块；不把 ping 当成业务健康检查。
4. 必须实际构建、启动并检查状态码、响应体及未知路径，不能只用编译证明连通。
5. 保留必要中文注释；运行日志在 services/.run，不放 target，临时测试实例结束后清理。
6. 使用终端执行工具运行命令，不用电脑控制工具操控终端界面。
7. Git 操作只依据当前明确授权，不将历史发布请求当作后续任务授权。

【输出格式】
最小工程和 Wrapper、真实启动/HTTP 检查、运行与停止入口、明确未实现的业务范围。

【检查点】
已存在进程占用端口或构建文件时，先核对进程归属和任务授权；新增业务接口或状态规则交负责人确认。
```

## 4. 输出格式要求

目标为 `services/asp-core/`、Maven Wrapper 及非业务 ping 契约。Windows 在 `services` 执行 `./mvnw.cmd verify` 和 `./mvnw.cmd -pl asp-core spring-boot:run`；其他平台使用 `sh mvnw`。JDK 版本按 `services/pom.xml`（当前为 25），检查两个 GET 返回、未知路径和方法约束；本轮只复核现有证据，不新启动实例。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 已有进程占用端口或 target 文件 | 实际进程归属与停止权限，不盲目 kill |
| 新增数据库、鉴权、业务接口 | 对应需求、SPEC 与契约负责人 |
| 提交或推送 | 当前任务明确授权和分支流程 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 编译当连通性 | verify 成功但未检查 HTTP | 真实启动后核对响应和状态码 |
| 日志锁住构建输出 | target/server.log 阻止 clean | 日志迁至 services/.run，构建前核对旧实例 |
| ping 被误称业务健康 | 声称数据库/ES 已可用 | 仅描述 HTTP 探针范围 |
| 遗留测试实例 | 额外端口长期占用 | 记录临时实例并在测试后停止 |

## 7. 评估记录

| 评估日期 | 使用场景 | 一次通过率 | 人工修正量 | 返工轮次 | effectScore | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-10-11 | Java ping 骨架及 PowerShell 复测 | 未统计 | 未统计 | 未统计 | 原记录未评分 | verify 与实际 HTTP 验证完成；Wrapper/JAR 两种启动累计八项检查，日志位置已修正 |

历史执行和发布见 `docs/10-过程记录/交接/TASK-backend-001-20261011-交接.md`；不把当时 8080/18080 实例状态作为现在的事实。

### 本轮评审

| 评估日期 | 使用场景 | 一次通过率 | 人工修正量 | 返工轮次 | effectScore | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-10-13 | 模板规范化与复用性评审 | 未重新实测 | 未统计 | 未统计 | 5 | 范围限于 ping，已有 Wrapper/JAR 构建与八项 HTTP 检查证据，问题修正与接续明确。 |

评分依据与验收清单见[评审报告](../_evaluation/提示词文档规范化与评审报告.md)。历史统计保持原值，本轮不推算一次通过率、人工修正量或业务覆盖率。
