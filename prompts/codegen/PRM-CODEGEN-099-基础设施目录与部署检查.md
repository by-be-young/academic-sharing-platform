---
id: PRM-CODEGEN-099
category: codegen
purpose: 核对一期部署需要的基础设施目录，补齐构建、持续集成检查与巡检入口
version: 1.0.0
model: GPT-6
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [docs/01-项目框架与架构设计.md, infra/README.md, infra/compose/stage2/compose.yaml, infra/deploy/docker-compose.yml, scripts/stage2.py, .github/workflows/stage2.yml, contracts/openapi/core.openapi.yaml]
outputs: [infra/docker, infra/monitoring, infra/deploy/backup.py, infra/deploy/test_backup.py, docs/07-部署与运维/部署验证记录.md, docs/06-测试/验收报告-核心链路.md, docs/08-交付与答辩/验收自检表.md, docs/08-交付与答辩/交付物清单.md, tests/etl/run_backup_restore_drill.py, docs/06-测试/备份恢复演练记录-20261226.md, infra/README.md, infra/compose/README.md, infra/compose/stage2/compose.yaml, infra/db/migration/README.md, Makefile, .github/workflows/stage2.yml, docs/README.md, docs/07-部署与运维/README.md, docs/项目现状与开发导航.md]
relatedSpec: docs/01-项目框架与架构设计.md
notes: 基于 13713219 整合 F2-02 并完成本地 14 服务实测，样本结果与生产留存分开记录
taskId: 基础设施目录与部署检查
group: 共同维护
stage: 代码编写第二阶段收口
baseline: ea7c2134
---

# 基础设施目录与部署检查

> v1.0.0 · 吴昌骏 · 2026-12-29 · 初版审核：雷俊杰

## 任务提示词

检查 infra 下的空目录，按现有项目需要补齐内容，同步文档。文档直接说明部署条件、操作和验证结果，去除对话式表述。

结项范围包含持续监控、资源告警、隔离备份恢复演练与验收材料对齐。沿用单 ECS 部署，移除无实现的集群和云资源占位，跳过 CodeArts，通过 PR 集成至 develop。

## 约束与验证

以现有 Compose、构建脚本、持续集成流程和探针契约为依据。Python 脚本使用类型标注。保持业务接口和数据库结构不变，用样例配置检查编排，实测使用独立联调环境。核对构建路径，验证正常响应及故障退出，执行文档与差异检查。
