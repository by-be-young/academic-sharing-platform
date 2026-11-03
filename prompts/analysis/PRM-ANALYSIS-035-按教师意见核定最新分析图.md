---
id: PRM-ANALYSIS-035
category: analysis
purpose: 以教师意见核定最新类图与顺序图并同步正文
version: 1.0.0
model: Codex（精确模型标识未提供）
owner: 林绍宁
created: 2026-11-03
lastEvaluated: 待评估
effectScore: 待评估
inputs: [教师原文意见, docs/03-需求分析/figures, docs/03-需求分析/03-需求分析报告.md]
outputs: [图件选用结论, 报告交互说明, 图件索引, AI使用日志]
relatedSpec: 无（本轮不改变业务规则）
notes: 教师要求作为本轮分析表达与选图的最高指导；采用最新重画图，不以网关和数据库调用代替业务对象交互。
taskId: TASK-analysis-002
group: A
stage: 需求分析
baseline: 468bb90
---

# 按教师意见核定最新分析图

## 提示词正文

```text
老师指出要突出重要业务对象、关键属性，充实成果及四类成果的个性化信息；
顺序图要突出前面业务对象的使用而不是控制类。以此作为最高指导标准直接核查判断，
采用本组已按老师意见重做的最新图，消除正文仍描述旧技术组件图的冲突。
负责人林绍宁，审核人吴昌骏；修改记录到AI日志并更新版本历史，不虚构教师验收或人工签字。
```
