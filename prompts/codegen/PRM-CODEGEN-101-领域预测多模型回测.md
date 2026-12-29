---
id: PRM-CODEGEN-101
category: codegen
purpose: 领域预测多模型回测与基线参考
version: 1.1.0
lastEvaluated: 2026-12-29
effectScore: 4/5（Agent 自评）
relatedSpec: specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md
notes: 方案 A 使用 30 个领域的历史实绩回测，18 个领域两年均通过，未来误差待完整实绩验证。
owner: 吕海齐
model: GPT-6
created: 2026-12-29
inputs: [specs/stats/, contracts/openapi/stats.openapi.yaml, services/stats-service/, apps/web/src/components/ForecastChart.vue]
outputs: [回测、预测评估记录、接口与展示、回归验证]
taskId: 领域预测多模型回测
stage: 代码阶段后续优化
group: 共同维护
baseline: 44c1b279
---

# 领域预测多模型回测

## 实际提示词

用户报告公网 30 个领域和大类中只有 6 个通过预测门槛，并提出如下要求。

> 建议改为**多模型回测、自动择优、基线兜底**。
>
> 每个领域独立进行历史回测，根据误差选择表现最好的模型，同时在页面上展示采用的算法、误差和选择依据。
>
> 当所有候选模型都不如基线时，可以展示明确标注的**基线参考值**，并提示模型未通过验证，避免整个预测模块失去使用价值。
>
> 另外，今明两年的预测应分别验证一步和两步预测的效果，当前只有三个验证年份，评估结果也容易受个别年份影响。
>
> 按照建议实际修改一下算法

候选为三期移动平均、加权移动平均、线性趋势、指数平滑，另设上一年实绩基线。不放宽 MAE 门槛，补齐调用方与回归测试。

## 方案 A 补充指令

> 最终成果要达到统计预测那一部分，大部分都能预测26和27年成果数量，缺什么直接给我说
>
> 采用方案a

一步至少训练 5 期，两步至少训练 4 期，均至少验证 3 期。增加平均增量、中位数增量，使用公网同一快照逐年复测。
