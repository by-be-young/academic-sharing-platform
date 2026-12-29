---
id: PRM-CODEGEN-049
category: codegen
purpose: 按 F1-02 既有契约实现检索联想与公开合作者分页接口并补齐服务测试
version: 1.0.0
model: Codex GPT-6
owner: 雷俊杰
created: 2026-12-25
lastEvaluated: 2026-12-25
effectScore: 4
inputs: [docs/00-课程要求/04-代码编写/04-测试与修复第一阶段分工安排.md, contracts/openapi/search.openapi.yaml, contracts/openapi/scholar.openapi.yaml, specs/search/SPEC-SRCH-002-检索排序与分面规则.md, services/search-service, services/scholar-service]
outputs: [search-service suggestSearch 接口与测试, scholar-service listScholarCoauthors 接口与测试, F1-02 交接与验证记录]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 按既有 OpenAPI 和任务边界实现，不扩契约；本资产在实现后补存，不能作为实现前提示词登记的证据。真实 ES/数据库无本地样本时只验证空结果与资源缺失分支。
taskId: F1-02
group: 共同维护（本阶段取消 A/B 组划分）
stage: 测试与修复第一阶段
baseline: a954f03
---

# F1-02 检索联想与公开合作者接口

> 版本 v1.0.0 | 日期 2026-12-25 | 雷俊杰 | 评估 4/5（Agent 自评）
> 上游依据：F1-02 分工条目、搜索与学者 OpenAPI、SPEC-SRCH-002。
> 归档说明：本提示词依用户原始任务目标与 F1-02 条目整理，并在实现后补存；不将其表述为实现开始前已登记。

## 1. 使用场景

在 F1-02 允许范围内补齐两个匿名公开 GET 接口，修复检索联想和合作者接口 404。实现只修改 `services/search-service/**` 与 `services/scholar-service/**`，不修改契约、前端、部署或其他服务。

## 2. 读取与边界

先核对根 `AGENTS.md`、AI Agent 使用规范、现状导航和 F1-02 任务卡，再读取：

- `contracts/openapi/search.openapi.yaml` 中 `suggestSearch` 与 `Suggestion`；
- `contracts/openapi/scholar.openapi.yaml` 中 `listScholarCoauthors`、分页参数和响应头；
- `specs/search/SPEC-SRCH-002-检索排序与分面规则.md`；
- 两个服务的 README、Controller、application、infrastructure 和相关测试。

沿用已发布 ES 读别名与学者服务既有 MySQL 档案读取。禁止跨服务直读表、硬编码业务样例、绕过匿名白名单、增加契约字段或伪造非空结果。空索引和本地数据库无目标记录必须如实反映。

## 3. 执行提示词

```text
在当前 F1-02 分支上工作，先确认工作区与允许改动目录。实现：

1. search-service 的 GET /api/v1/search/suggest：必填 prefix；limit 默认 10、上限 20；从公开成果标题和学者姓名/拼音读模型生成契约 Suggestion；结果去重并限量；无命中返回 200 和空数组；依赖失败使用既有服务错误信封。
2. scholar-service 的 GET /api/v1/scholars/{id}/coauthors：支持 page、size、snapshotId；只按公开有效成果计算共同成果数，降序排列并以学者标识升序打破并列；分页固定同一 PIT；返回 X-Snapshot-Id、X-Page、X-Page-Size、X-Total-Count；学者不存在返回 404，非法分页返回 400；匿名公开读取不增加鉴权要求。
3. 复用现有公开成果与公开学者读模型。完善 Controller、application、infrastructure 和针对命中/零命中、分页上限、排序并列、快照续页、400/404 的测试。

不得修改 contracts、SPEC、DDL、apps/web、infra 或其他服务。按实际运行命令记录通过项和环境阻塞。只有真实索引/数据库样本存在时才报告有数据的接口成功；空投影只验证空结果响应。
```

## 4. 验收与验证

执行两个服务的 Maven 测试，核对改动只落在允许目录，检查 `git diff --check`。真实接口复测同时记录索引别名、索引文档数、HTTP 状态和响应头；区分代码测试通过与本地样本数据缺失。

## 5. 已知失效模式

| 失效模式 | 防范 |
| --- | --- |
| ES 没有 `asp_outputs` 或 `asp_scholars` 别名时误报服务代码失败 | 先检查 ES 健康、别名与文档数；依仓库模板初始化版本索引 |
| 把公网学者 ID 当成本地数据库样本 | 先核对本地档案存在性；缺失时保留 40401 作为正确资源分支 |
| 测试通过后声称真实数据端到端通过 | 明确列出单测/HTTP 状态及当前索引文档数，说明样本缺口 |

## 6. 评估记录

本次实现相关测试通过；本地 ES 初始化后建议请求返回 HTTP 200 空数组，合作者请求对本地不存在学者返回 40401。提示词对边界与失效模式有复用价值，自评 4/5；人工评审当前未发生。
