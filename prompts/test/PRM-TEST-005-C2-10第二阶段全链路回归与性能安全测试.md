---
id: PRM-TEST-005
category: test
purpose: "执行 B 组 C2-10 二阶段全链路回归、性能基线、安全越权检查与覆盖率统计，并登记缺陷与复测"
version: "1.0.0"
model: "deepseek-flash (DeepSeek Harness)"
owner: 刘凯文
created: "2026-12-20"
lastEvaluated: "2026-12-20"
effectScore: 3
inputs: ["docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md C2-10", "各服务测试报告与证据", "docs/07-部署与运维/B组二阶段部署.md"]
outputs: ["docs/06-测试/C2-10全链路回归与性能安全测试报告.md", "docs/06-测试/证据/C2-10/README.md"]
relatedSpec: "SPEC-INN-001 等"
notes: "无 Docker/MySQL/ES 环境时只做组件级回归并明确缺口，不把未执行写成通过；CI 全栈启动由 stage2.yml 验证。"
taskId: "C2-10"
group: "B"
stage: "代码编写第二阶段"
baseline: "c296414e"
---

# B 组 C2-10 全链路回归与性能安全测试

在二阶段分组主分支基线上执行 C2-10：8 条链路回归、1 万条数据性能基线、安全与越权检查、覆盖率数据，以及缺陷登记与复测。

- 本机无 Docker 与中间件，链路采用组件级测试（Java H2、Python SQLite、前端 Vitest），全栈启动用 GitHub Actions runner 验证。
- 后端 132 项测试、数据面 184 passed/6 skipped、前端 48 项通过；JaCoCo stats 93.4%、admin 76.9%、scholar 76.9%。
- 性能基线继承 C2-03 的 10,436 条批量命令与耗时；检索/统计服务 1 万条响应时间未执行，明确列为缺口。
- 启动阶段缺陷 C2-10-D01～D03 修复后由 Stage 2 verification #16 复测通过。
- 报告逐条列出未执行项，不把组件级结果写成端到端结论。
