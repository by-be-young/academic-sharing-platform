---
id: PRM-ANALYSIS-049
category: analysis
purpose: 根据现有需求与规范设计核心接口，形成说明书与可审查OpenAPI草案
version: 1.1.0
model: GPT-6（精确子型号未提供）
owner: TODO:待指派
created: 2026-11-12
lastEvaluated: 2026-11-13
effectScore: 3
inputs: [AGENTS.md, docs/项目现状与开发导航.md, docs/01-项目框架与架构设计.md, specs/README.md, contracts/README.md]
outputs: [接口设计说明书Markdown草案, 分服务OpenAPI草案, 任务与交接记录]
relatedSpec: SPEC-SRCH-001/002、SPEC-PORT-001、SPEC-COLL-001/002、SPEC-STAT-001、SPEC-INN-001
notes: 设计骨架及24操作已完成静态核对，扩展契约与D-01至D-07仍需完善；评分不代表人工审批，不实施业务代码
taskId: TASK-api-001
group: 非分组（用户指定独立分支）
stage: component-design
baseline: 5c450c2163e5b1680b4bb2a6c15df8f0f63c61d3
migrationBaseline: c0648d37102860373fda62739904c6b7524fbcfa
currentBranch: codex/interface-design-latest
originalId: PRM-ANALYSIS-043（旧分支编号，develop已占用，迁移后采用049）
reviewStatus: TODO:待人工评审
---

# 核心接口设计草案

## 实际用户提示词

```text
我现在需要完成接口设计部分的文档，请先帮我设计
```

## 执行边界

在当前工作区起草全平台核心接口设计，遵守用户提供的根 AGENTS 及相关目录规范。先核对课程任务书二（五）3、SRS v2.2 §3/§7.3、共同架构 §7 和当前已评审 SPEC；保存本提示词并登记后再产出。

范围为 docs/05-构件设计/api、contracts 的核心 HTTP 草案和必要索引、提示词及过程记录。保留现有 ping；业务行为引用 SPEC，路径、请求响应字段与示例集中在 contracts，说明书只作设计解释和 operationId 索引。对新增传输设计列出候选、依据和人工检查点；不自行批准权限、业务口径或源准入。

按当前 A 组分支组织草案，不读取 B 组未冻结成果，不替另一真实小组生成独立对照。不切分支、不提交、不推送、不改业务实现。Markdown 设计评审后再进入课程模板 LaTeX/PDF 排版。

## 后续用户授权（2026-11-12）

```text
请帮我新开一个分支，帮我推送并提交，不用在a组下
```

按最新指令新建独立分支`codex/interface-design`，保留现有架构输入提交，提交并推送本次接口设计与留痕。初始按A分支组织仅为输入来源；本任务改为非分组接口设计准备，不计A/B独立成果。用户已明确授权发布当前草稿，按其指令执行；不据此把接口技术评审、D-01～D-07或未确认署名改为通过，不修改master/develop或原A分支，不执行合并。

## 2026-11-13 基线迁移与诊断的实际指令

```text
你所新建的分支基于一个较早的develop，能否将新分支签出于最新的develop分支，以便之后的合并
请帮我删除旧分支，以防止后续工作时出现追溯错我
请帮我检查问题
```

接续TASK-api-001，从已核实的最新origin/develop（c0648d37102860373fda62739904c6b7524fbcfa）创建codex/interface-design-latest，仅迁移旧分支接口设计提交并解决公共文档冲突。develop已占用PRM-ANALYSIS-043～048，接口提示词映射为049并保留来源记录。验证原接口文件内容、最新develop祖先关系与公共文档增量，检查后推送新分支，再按用户授权删除本地和远端旧codex/interface-design。只执行分支迁移与留痕，不批准业务设计；不用rebase/强推改写共享分支，不删除团队A/B分支。

## 验证要求

执行 npm run check:docs、git diff --check；核对 OpenAPI 文档结构、本地引用、operationId、请求响应示例与 Schema，准确区分结构检查与正式契约验证、真实服务调用。结束更新任务卡、AI 日志、评分与交接，待确认项保留 TODO。
