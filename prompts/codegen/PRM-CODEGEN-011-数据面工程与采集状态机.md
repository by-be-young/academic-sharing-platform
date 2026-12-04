---
id: PRM-CODEGEN-011
category: codegen
purpose: "C1-03 可安装 Python 数据面、合成来源与采集回执重放"
version: "1.0.0"
model: "Codex（GPT-6）"
owner: 雷俊杰
reviewer: TODO
created: "2026-12-04"
lastEvaluated: "2026-12-04"
effectScore: 4
inputs: ["SPEC-COLL-001 v0.5", "SPEC-COLL-002 v0.5", "contracts/events/scholaris.asyncapi.yaml", "C1-03 第一阶段分工"]
outputs: ["data-plane/", "tests/unit/collector/", "tests/collector/", "C1-03 交接记录"]
relatedSpec: "specs/collector/SPEC-COLL-001-数据源接入与合规准入.md；specs/collector/SPEC-COLL-002-采集任务状态机与限速重试.md"
notes: "安装成功，80 个测试通过，总行覆盖率 97%；补充同版本异内容及成功终态非法重开拒绝。生产 MQ/OBS 与跨主机配额另行集成。"
taskId: C1-03
group: A
stage: 代码编写第一阶段
baseline: 85eaa176bce98dff3a13ba71e364bd2c21c98496
---

# 数据面工程与采集状态机

## 实际任务提示词

```text
我的任务是建立 Python 数据面工程与合成来源，落采集任务六态、分片回执、共享限速、停止与重开，输出可重放的采集回执样本；主要交付物为data-plane/pyproject.toml、包结构、配置样例；六态状态机、限速器、分片回执、停止/重开实现；单元测试与可重放回执样本；完成标志为1) python -m pip install -e "./data-plane[test]" 成功；2) pytest tests/unit/collector tests/collector 通过；3) 六态转换、停止重开、重复回执和超限速有自动化用例；4) 不访问真实收费库，不绕过验证码、登录或 robots。
我的前置依赖为1) gateway/auth-service/scholar-service 的 Maven verify 通过；2) GET /api/v1/ping 返回 200、traceId 和统一响应结构；3) 五个核心容器健康，服务能连 MySQL 与 ES；4) 启动说明按实际命令可复现。
请在当前分支帮我完成这些任务
```

## 本次署名补充指令

```text
本次任务执行者是姓名为雷俊杰，审核人请安装仓库要求填写为TODO，并告知哪些地方需要审核
```

执行者：雷俊杰。审核人：TODO。审核状态：待非作者审核；本次按用户明确要求保留 TODO。审核范围见 [C1-03 交接清单](../../docs/10-过程记录/交接/C1-03-20261204-交接.md#5-待审核清单)。

## 提交与推送授权

```text
请帮我将本次修改提交并推送
```

本次实现、测试、样本和记录一起提交，并推送当前分支 `codex/c1-03-dataplane-collector` 至 origin。审核人仍为 TODO，审核状态保持待非作者审核。已提交并推送 `acf79cce04ddb089edd5ad33dbb326120d92dfa9`。

## 合入 A 组基线授权

```text
请帮我合并至A组基线分支
```

目标为 `origin/group-a/stage-code`，通过 PR 保留合并记录。本次授权涵盖合并前记录更新、提交与推送；人工审核仍为 TODO，不编造审核人或审核结论。合并时保留来源分支与原提交，实际结果以 PR 与远端引用为准。

## 执行边界与检查点

保持当前分支；按后续明确授权提交与推送，不改契约、DDL 或 ETL。使用已生效准入、状态迁移、退避参数和事件字段；停止在途与终态分开，重开递增 attempt，成功分片跨 attempt 复用。SQLite 仅用于本地 collector 执行日志、离线回执与共享限速，生产 MQ/OBS/admin 由后续集成接入。分片序号为本地日志字段，不向禁止附加属性的事件载荷添加 seq。

遇到新业务规则或契约冲突：STOP: 等待责任人确认依赖决策；独立测试继续。实际验证结果回填交接与评估，不将历史环境证据记作本次通过。

## 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 依据与局限 |
| --- | --- | --- | --- | --- |
| 2026-12-04 | C1-03 合成采集实现 | 用户纠正执行者为雷俊杰，审核人标 TODO；非作者复核未执行 | 4 | 可编辑安装成功、80 个测试通过、总行覆盖率 97%；自检补齐未来 attempt、追踪不匹配、同版本异内容、重试期间超时及成功终态非法重开边界；生产传输适配另行集成 |

团队认领人、组别及非作者复核以共享台账实际记录为准，本次未代签。主要失效模式为把 collector 执行投影当 admin 权威状态、向冻结分片回执添加 seq、在重开后重跑成功分片，以及将各进程独立计数误写为共享限速；分别以模块边界、契约校验、重开用例和独立子进程配额测试规避。
