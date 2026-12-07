---
id: PRM-CODEGEN-013
category: codegen
purpose: "C1-06 A 组门户、四类成果详情与来源追溯"
version: "1.0.0"
model: "Codex（GPT-6）"
owner: 林绍宁
reviewer: TODO
created: "2026-12-06"
lastEvaluated: "2026-12-06"
effectScore: 3
inputs: ["C1-06 阶段分工", "scholar.openapi.yaml", "output.openapi.yaml", "页面 03、04 字段追溯"]
outputs: ["services/scholar-service/", "services/output-service/", "C1-06 交接与响应样例"]
relatedSpec: "SPEC-PORT-001；SPEC-SEC-001"
notes: "独立子 Agent 评估 3/5：首次产出形成可运行接口，仍需实质补齐面板时效、常规发布与完善度。修订复查后保持原效果分，审核人 TODO。"
taskId: C1-06
group: A
stage: 代码编写第一阶段
baseline: 98bb5d263deb78f85a5aa6eff995818c5098e937
---

# A 组门户与成果详情读接口

## 实际任务提示词

> 继续帮我完成c1-06，做完后另外开一个子agent独立审核。记得提示词交给审核的子agent打分，审核人留todo

## 执行依据与交付

从 A 组已合入 C1-05 的阶段基线实现 C1-06。按冻结契约交付门户基础信息、认领状态、成果计数与板块状态，以及四类成果详情、署名、分类、来源追溯、相关成果和来源完整度。区分缺值、空结果、依赖失败和授权不足，验证对象访问范围。数据访问沿服务所有权和已发布投影，保留真实版本与来源，写接口、认领审核及前端接入留给各自任务。

在 JDK 25 下验证两个服务，给页面 03、04 提供可复现样例与交接记录。完成后由独立子 Agent 核对实现、测试和交付范围，按提示词清单的评分标准给出效果分及依据。

## 效果评估

独立子 Agent 给出 **3/5**。首次联调证明了主读路径，复查发现面板旧值语义、常规索引增量触发、未关联成果及来源判定需要补齐。相关整改和复测见[交接单](../../docs/10-过程记录/交接/C1-06-20261206-交接.md)与[评估流水](../_evaluation/效果评估记录.md)。审核人 TODO。
