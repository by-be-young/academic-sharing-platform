---
id: PRM-ANALYSIS-031
category: analysis
purpose: "把用户 2026-10-29 确认的四项业务口径同步进相关 SPEC（账号—学者唯一、署名角色可空、未认领学者档案与回填、可能需要字段保留），并更新规范索引状态"
version: 1.0.0
model: "GitHub Copilot（VS Code 内置 Agent，精确模型标识未提供）"
owner: "吴昌骏"
created: "2026-10-29"
lastEvaluated: "2026-10-29"
effectScore: 4
inputs: ["AGENTS.md", "specs/README.md", "specs/portal/SPEC-PORT-001-门户认领与审核流程.md", "specs/etl/SPEC-ETL-001-数据清洗与字段归一规则.md", "specs/etl/SPEC-ETL-002-去重与学者消歧算法.md", "specs/search/SPEC-SRCH-001-ES索引映射与分词策略.md", "specs/search/SPEC-SRCH-002-检索排序与分面规则.md", "specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md"]
outputs: ["SPEC-PORT-001 v0.3", "SPEC-ETL-001 v0.2", "SPEC-ETL-002 v0.2", "SPEC-SRCH-001 v0.2", "SPEC-SRCH-002 v0.2", "SPEC-STAT-001 v0.4", "specs/README 状态与版本同步", "AI 使用日志条目"]
relatedSpec: "SPEC-PORT-001、SPEC-ETL-001/002、SPEC-SRCH-001/002、SPEC-STAT-001"
notes: |
  新增条款一律标“已评审”，不把用户口径自动升级为已生效 SPEC；不改 SRS、契约与代码。
  SPEC 编号、章节结构与既有条目保持不变，只追加规则、边界、验收与版本记录。
taskId: "TASK-analysis-002"
group: "A 组"
stage: "需求分析"
baseline: "group-a/requirements-analysis"
---

# 按用户确认口径同步 SPEC

## 提示词正文

```text
在仓库根目录工作。先读取根 AGENTS.md、docs/09-协作规范/07-AI-Agent使用规范.md、
specs/README.md 与下列 SPEC 全文：
SPEC-PORT-001、SPEC-ETL-001、SPEC-ETL-002、SPEC-SRCH-001、SPEC-SRCH-002、SPEC-STAT-001。

用户 2026-10-29 确认四项口径：
1. 一个账号只能认领一个学者（学者是账号所有者的特殊身份）；
2. 共同一作/通讯作者等署名角色非必填，但保留字段、允许为空；
3. 无法匹配档案时建立未认领学者档案，认领档案或其作品后自动回填，前端标注“未认领”；
4. 可能需要的字段全部保留并完善。

同步要求：
- PORT-001：新增账号—学者唯一对应、未认领档案认领与展示标识、认领后回填三条规则，补边界与验收；
- ETL-002：新增无匹配时建未认领学者档案的规则，明确与 0.60–0.85 人工队列的边界；
- ETL-001：新增可能需要字段的保留与空值语义（缺失置空不删字段、不臆造）；
- SRCH-001：索引保留认领状态并规定展示标识，状态变化不重建索引；
- SRCH-002：认领状态不参与打分、不是默认过滤条件；
- STAT-001：认领状态变化不触发历史快照重算；
- specs/README：同步各 SPEC 版本、状态（新增条款标已评审）与“最后校验”说明。

硬约束：
- 新增条款一律标注“2026-10-29 用户确认”并写“已评审”，不写成已生效；
- 不改 SRS、契约、代码与测试；不删除既有规则与历史记录；
- 需人确认的位置写 已确定事项，不代填评审人。
验证：npm run check:docs、git diff --check；逐份核对版本表、修订历史与评审记录一致。
```

## 评估要点

- 一致性：同一口径在六个 SPEC 中的表述必须互相引用、不冲突；索引表版本与实际文件一致。
- 边界：只同步规范，不代替评审、不改需求基线与契约。
- 可追溯：每条新增规则可追到用户确认日期与来源条款。
