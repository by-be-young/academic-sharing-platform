---
id: PRM-ANALYSIS-060
category: analysis
purpose: 清理重复的编制说明和审核占位文案
version: 1.0.0
model: GPT-6
owner: 吴昌骏
created: 2026-12-30
lastEvaluated: 2026-12-30
effectScore: 4
inputs: [现行文档, 报告生成脚本, 批量采集测试]
outputs: [修订文档, 提交稿, 生成脚本与测试]
relatedSpec: specs/README.md
notes: 保留业务状态、历史决策与实际审核范围
---

## 实际提示词

> 现在修改剩余的所有内容。直接删去。删去影响内容的部分则进行改写

## 验证重点

检查未完成事项是否仍可追溯、报告标题与结构、编译后的正文及受影响测试。
