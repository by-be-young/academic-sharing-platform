---
id: PRM-CODEGEN-080
category: codegen
purpose: 页面就近提供可点击算法说明，按会话和对象授权隐藏无权限入口
version: 1.0.0
owner: 吴昌骏
model: 未提供
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src, services/search-service, services/stats-service, services/output-service, contracts/openapi, specs]
outputs: [算法说明组件, 工作台与门户入口过滤, 前端测试, 视觉规范与公网验证]
relatedSpec: specs/security/SPEC-SEC-001-认证鉴权与权限模型.md
notes: 维护按当前有效学者标识，管理按四类权限码，服务端继续校验
taskId: 算法说明与入口权限
stage: 代码编写第二阶段
group: 共同维护
baseline: 79506fbd
---

# 算法说明与入口权限

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户当前要求、SPEC-SEC-001、SPEC-PORT-001、SPEC-SRCH-002、SPEC-STAT-001 及对应实现
> **下游文档**：视觉规范、评估流水、AI 使用日志、交接

## 实际提示词

1.我们有很多算法并不一定是大众都熟知的算法，包括一些权重等等设计。遇到了这些，请在对应页面合适地方加上一个圆圈问号，点击可以查看具体算法。
2.在登录账号后，无权限查看的页面直接不显示选项（例如管理员无法维护学者门户，则前端直接不显示维护学者门户的入口）；在登录账号前，不显示只有管理员才可以进入的页面。

发布到同一公网环境

## 边界与验证

检查工作台、页脚、门户、账号和能力目录的可见性，保留深链接后端门禁。以已实现算法为依据，前端类型、构建、单测与双宽浏览器验证，隔离在途改动仅发布前端。
