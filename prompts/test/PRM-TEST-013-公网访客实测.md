---
id: PRM-TEST-013
category: test
purpose: 第二阶段整合后公网访客功能验证与缺陷复现
version: 1.0.0
model: Codex GPT-6
owner: 吴昌骏
reviewStatus: 未评审
created: 2026-12-25
lastEvaluated: 2026-12-25
effectScore: 4
notes: 验证了公网访客体验与接口。证书阻断时区分直连失败和同版前端联调，避免将样例数据不足计为功能错误。
inputs: [用户指定的公网入口, apps/web/README.md, contracts/openapi, specs/search]
outputs: [访客缺陷清单]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
---

版本 1.0.0 · 2026-12-25 · 第二阶段整合后访客只读实测。

我已部署到服务器，公网IP124.70.96.229。帮我实际测试，找出bug，列出bug清单。不改代码
