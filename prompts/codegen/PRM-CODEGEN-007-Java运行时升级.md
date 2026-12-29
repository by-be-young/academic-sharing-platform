---
id: PRM-CODEGEN-007
category: codegen
purpose: 将 Java 服务运行时升级到指定的最新 LTS 版本并同步构建、容器与文档入口
version: 1.0.0
model: Copilot SDK in VS Code / 按工具类别记录模型标识
owner: 张曹远臻
created: 2026-10-13
lastEvaluated: 2026-11-03
effectScore: 4
inputs: [用户目标版本, services/pom.xml, services/README.md, services/asp-core/Dockerfile]
outputs: [Java 运行时配置、容器基础镜像、相关文档与验证记录]
relatedSpec: 不适用；仅升级现有技术运行时
notes: 保持 Spring Boot 与业务行为不变；必须用目标 JDK 执行 Maven 编译验证。
---

# Java 运行时升级

> **版本** v1.0 | **日期** 2026-10-13 | **评审状态** 已评审

## 实际任务提示词

upgrade java runtime to the latest LTS version in auto-execution mode.

## 执行边界

- 目标为当前最新 LTS Java 25。
- 仅修改现有 Java 运行时、为 Java 25 所需的 Spring Boot 兼容维护版本、容器基础镜像和对应入口文档。
- 不引入业务依赖，不改变 ping 接口行为。
- 用 Maven Wrapper 在目标 JDK 下执行测试编译与测试；当前工程没有测试用例。

## 2026-11-03 本轮评估

| 评估人 | 评估模型 | effectScore | 依据 |
| --- | --- | --- | --- |
| 林绍宁（Agent辅助，按授权直接评分） | 6.1sol | 4/5 | 目标Java25与现有骨架一致，历史Maven验证有记录；不是业务测试或覆盖率验收。 |

历史评分占位和未统计的人工修正量保留原记录；本表为当前评分，不补造一次通过率或未运行的测量。
