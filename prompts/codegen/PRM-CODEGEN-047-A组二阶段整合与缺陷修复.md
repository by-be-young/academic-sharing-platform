---
id: PRM-CODEGEN-047
category: codegen
purpose: A 组代码编写第二阶段分支整合与审核缺陷修复
version: "1.0.0"
model: Doubao Work Agent
owner: 吴昌骏
reviewer: 吴昌骏
reviewStatus: 已通过
created: "2026-12-23"
lastEvaluated: "2026-12-23"
effectScore: 4
inputs: ["group-a/stage2-code", "group-a/frontend/c2-12", "第二阶段合并建议 F03～F13"]
outputs: ["stats-service", "scholar-service", "admin-service", "apps/web", "infra/compose/stage2", ".github/workflows/stage2.yml"]
relatedSpec: SPEC-STAT-001
notes: F05 独立来源数口径与 SPEC-ETL-001 现行 SRC-COMP-1 冲突，需组长确认升级规则版本后再改。
---

将 A 组 C2-12 分支合入分组主分支 `group-a/stage2-code`，按第二阶段合并建议修复可定位缺陷：删除 StatsService 冗余且会跨缺年比较的趋势实现；门户日期年份收紧到 1～9999，拒绝 ISO 公元 0 年；治理进程 stdout 改临时文件避免管道写满超时；治理纠错证据校验 approved/version，search 影响按 is_public 计数且非公开不写检索 Outbox；前端多文件上传保留已成功引用，第二件失败重试不重复上传首件；Compose 增加 stats-publisher 周期发布正式统计快照并共享只读卷，CI 增加全栈启动与健康检查。未改 F05 来源计数口径、F04 全量候选优化及 F13 质量报告分母说明，保留为后续需确认事项。