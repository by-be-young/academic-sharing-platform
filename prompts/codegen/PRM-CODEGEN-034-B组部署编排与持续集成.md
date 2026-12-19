---
id: PRM-CODEGEN-034
category: codegen
purpose: "补齐 B 组 C2-04 部署编排与持续集成：二阶段 Compose、镜像构建、CI 门禁、备份恢复与运维说明"
version: "1.0.0"
model: "deepseek-flash (DeepSeek Harness)"
owner: 刘凯文
created: "2026-12-19"
lastEvaluated: "2026-12-19"
effectScore: 3
inputs: ["docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md C2-04", "infra/compose/docker-compose.dev.yml", "services/*/Dockerfile", "scripts/c110.ps1", "data-plane/etl"]
outputs: ["infra/compose/stage2/compose.yaml", "infra/compose/stage2/Dockerfile", "infra/compose/stage2/bootstrap.py", "scripts/stage2.py", ".github/workflows/stage2.yml", "docs/07-部署与运维/B组二阶段部署.md"]
relatedSpec: "无（部署与工程门禁）"
notes: "只新增部署编排、CI 与文档，不改业务契约、SPEC、DDL 与迁移；环境模板只含变量名，真实密钥由本机 init 生成并落在被忽略目录。"
taskId: "C2-04"
group: "B"
stage: "代码编写第二阶段"
baseline: "c296414e"
---

# B 组 C2-04 部署编排与持续集成

在二阶段分组主分支（`group-b/stage2-code`）上补齐 C2-04 缺口的交付物：二阶段 Compose 编排、单一多镜像 Dockerfile、CI 门禁、部署脚本与运维说明。

- 编排：`infra/compose/stage2/compose.yaml` 覆盖 MySQL、Redis、RabbitMQ、ES、数据面、认证、门户、检索、成果、管理、统计、网关与前端，共 13 个容器；健康检查、依赖顺序、环境变量与命名卷齐全。
- 镜像：`infra/compose/stage2/Dockerfile` 以构建产物为输入，分 `service`、`etl`、`management`、`web` 四个目标。
- CI：`.github/workflows/stage2.yml` 覆盖后端 `verify`、Python 回归、前端 typecheck/test/build 与镜像编排构建。
- 运维：`scripts/stage2.py` 提供 init/config/up/ps/logs/down/backup/restore/rebuild/stop-drill；密钥只在本机 `.c204b.local/runtime.env` 生成；恢复走独立演练项目。
- 文档：`docs/07-部署与运维/B组二阶段部署.md` 写清从零启动、日常维护、备份恢复与故障排查。

验证边界：本机沙箱无 Docker，Compose 启动与健康检查未在本次执行，需在成员本机按文档 `up` 复验；YAML 与 Python 脚本已做语法检查。未把未执行的容器结果写成通过。
