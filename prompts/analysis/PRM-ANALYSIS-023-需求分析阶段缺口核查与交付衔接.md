---
id: PRM-ANALYSIS-023
category: analysis
purpose: "按需求分析阶段课程要求核查 A 组成果缺口，并同步可验证的交付状态"
version: 1.0.0
model: "GitHub Copilot（VS Code 内置 Agent，精确模型标识未提供）"
owner: "吴昌骏"
created: "2026-10-27"
lastEvaluated: "2026-10-27"
effectScore: 4
inputs: ["AGENTS.md", "docs/00-课程要求/03-分组汇报研讨要求/03-需求分析成果分组汇报研讨要求.md", "docs/03-需求分析/", "docs/10-过程记录/任务/TASK-analysis-002-A组需求分析独立成果.md"]
outputs: ["需求分析阶段缺口核查", "已存在成果的交付状态同步", "AI 使用记录"]
relatedSpec: "无（仅核查交付状态，不新增业务规则）"
notes: |
  只核对需求分析阶段；不把 A 组成果写成 A/B 综合结论，不伪造教师点评、互评、人工签字或不存在的可编辑源文件。
  对已存在文件只同步事实状态；对需要人工确认或课堂后才能完成的事项保留 状态标记。
taskId: "TASK-analysis-002"
group: "A 组"
stage: "需求分析"
baseline: "group-a/requirements-analysis"
---

# 需求分析阶段缺口核查与交付衔接

## 提示词正文

```text
在仓库根目录工作。仅检查需求分析阶段，不扩展到架构设计、构件设计、实现或测试阶段。
先读取根 AGENTS.md、docs/09-协作规范/07-AI-Agent使用规范.md、docs/项目现状与开发导航.md、
docs/00-课程要求/03-分组汇报研讨要求/03-需求分析成果分组汇报研讨要求.md、A 组需求分析任务卡和当前需求分析目录。

核对课程要求中的业务对象识别、核心业务类图、三条关键用例时序图、分析模型一致性、
需求分析报告、PPT/支撑材料、修改说明与版本记录表、AI 使用声明以及附录 D 的八项材料。

只依据仓库实际文件和可复现命令判断状态：
- 已存在的 PNG、源包、Markdown、PPT 只能标记为已归档或待核对，不得推断其业务内容已评审；
- 没有可编辑类图源文件时必须明确标注缺失；
- 未发生的课堂点评、互评、人工签字、A/B 冻结和交叉复核必须保留 状态标记；
- 不把 A 组独立成果写成 A/B 综合结论；
- 不新增业务规则、接口字段、DDL 或实现代码。

本次实际使用的提示词、产出文件、验证命令和限制写入 docs/10-过程记录/AI使用日志.md，
提示词登记到 prompts/README.md；必要时同步 docs/03-需求分析/README.md、
figures/README.md、sources/README.md、提交材料/README.md 与 AI 使用声明。
执行 npm run check:docs，并记录实际结果。使用仓库相对路径，不写机器绝对路径。
```
