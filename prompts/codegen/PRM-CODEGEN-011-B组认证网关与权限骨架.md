---
id: PRM-CODEGEN-011
category: codegen
purpose: "按冻结契约实现 B 组 C1-02 认证与权限入口"
version: "1.0.0"
model: "未提供精确模型标识"
owner: 邹恒洲
created: "2026-12-02"
lastEvaluated: "2026-12-02"
effectScore: 3
inputs: ["specs/security/SPEC-SEC-001-认证鉴权与权限模型.md", "contracts/openapi/auth.openapi.yaml", "infra/db/migration/V1__baseline.sql"]
outputs: ["services/auth-service", "services/gateway", "services/commons", "scripts/check-c1-02.mjs"]
relatedSpec: "SPEC-SEC-001"
notes: "评分以实际验证结果更新，审核人留 TODO。"
taskId: "C1-02"
group: "B"
stage: "代码编写第一阶段"
baseline: "9281bb63aa53c7b3f8a0577369bf21bd947fc721"
---

> 当前审核人：吕海齐（待复核）。历史提示词原文见下。

# B 组认证、网关与权限骨架

先确认 C1-01 达标并合入 develop，在认领截止后开始，实现登录、刷新、退出、当前身份四操作及 JWT 校验。固定访问令牌 900 秒、刷新空闲 7 天及绝对 30 天。Redis 原子轮换刷新令牌并检测重用，刷新与退出校验可信 Origin 与会话 CSRF。网关清理伪造身份头，业务服务独立验证令牌、撤销状态及权限，提供对象授权扩展入口。四类权限码沿用冻结规范，禁止改 DDL 和业务契约。账号由配置初始化，敏感值只取环境变量，不输出口令、令牌、Cookie 或服务密钥。

邹恒洲于 2026-12-02 确认 BCrypt cost=12，同账号或同来源连续失败 5 次，限流窗口 15 分钟；参数均通过 ASP_* 环境变量配置。完成后提供真实自动化测试与本地请求证据，审核人保留 TODO，人工审阅后提交。
