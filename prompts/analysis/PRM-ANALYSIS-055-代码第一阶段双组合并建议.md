---
id: PRM-ANALYSIS-055
category: analysis
purpose: "以两组第一阶段总分支的 Git 快照为依据，编制个人合并建议"
version: "1.0.0"
model: "Codex"
owner: 林绍宁
reviewer: TODO
created: "2026-12-13"
lastEvaluated: null
effectScore: null
inputs: ["group-a/stage-code", "group-b/stage-code", "共同基线 88c622a", "冻结契约、SPEC 与课程报告模板"]
outputs: ["代码编写第一阶段合并建议 Markdown、LaTeX、PDF"]
relatedSpec: "SPEC-SEC-001，SPEC-SRCH-002，SPEC-PORT-001，SPEC-ETL-003"
notes: "独立对照分支产出，合并取舍供组内讨论。"
---

# 代码第一阶段双组合并建议

## 实际任务提示词

> 对比 A、B 两组代码在第一阶段总分支中新增的全部文件，梳理完全相同、仅变量命名不同、或仅写法不同但性能与可读性几乎无差别的片段；梳理性能或可读性差异较大但功能相同的片段；判断功能差异、可能错误和取舍；检查单边新增，输出符合模板的 Markdown、LaTeX 和编译 PDF，推送个人分支。

## 执行依据

- 固定两个总分支及共同基线，逐路径核对新增文件和同名对象。对跨路径同功能实现按任务与调用链映射。
- 用冻结规范、契约与有出处的测试作为判断依据。将静态判断、实跑测试和原分支记录区分。
- Markdown 保留完整清单、代码定位、待讨论事项和复核记录。LaTeX 与 PDF 汇总合并取舍及验收条件。
