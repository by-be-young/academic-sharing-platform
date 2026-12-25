---
id: PRM-CODEGEN-050
category: codegen
purpose: 为格物志一期华为云单 ECS 部署准备可直接执行的编排、镜像构建、初始化与验收脚本，并在本机完成等价验证
version: 1.0.0
model: deepseekV4.1flash
owner: 吴昌骏
created: 2026-12-21
lastEvaluated: 待评估
effectScore: 待评估
inputs: [docs/07-部署与运维/README.md, docs/04-架构设计/部署拓扑图详细说明.md, infra/compose/docker-compose.dev.yml, infra/compose/acceptance.yaml, .env.example, services/*/src/main/resources/application.yml, data-plane/etl/index/__main__.py]
outputs: [infra/deploy 编排与脚本, 部署准备说明文档]
relatedSpec: docs/07-部署与运维/README.md
notes: 仅准备部署环境与编排，不创建、不操作任何华为云资源；所有验证限于本机 Docker
taskId: C2-04（部署编排与 CI 流水线，环境准备阶段）
group: 共同维护
stage: C2
baseline: b104407
---

# 单 ECS 云端部署编排准备

> **版本** v1.0　|　**日期** 2026-12-21　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：`docs/07-部署与运维/README.md`、`docs/04-架构设计/部署拓扑图详细说明.md`
> **下游文档**：`prompts/README.md` 资产清单

## 1. 使用场景

用于华为云代金券到账前，先在仓库内准备一期单 ECS 部署所需的编排、镜像、初始化与冒烟脚本，并在本机用等价中间件验证同一份编排。

不适用于：实际开通云资源、申请证书、执行云端部署或修改业务规则与数据口径。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `docs/07-部署与运维/README.md` | 确认一期拓扑与未落地项 |
| 2 | `docs/04-架构设计/部署拓扑图详细说明.md` | 确认组件、端口、依赖边界 |
| 3 | `infra/compose/docker-compose.dev.yml`、`infra/compose/acceptance.yaml` | 复用镜像、环境变量与健康检查口径 |
| 4 | `services/*/src/main/resources/application.yml`、`data-plane/etl/index/__main__.py` | 核对真实环境变量名和启动命令 |

**禁止**整仓库投喂。

## 3. 提示词正文

```text
你是格物志项目的部署工程助手。在不接触华为云控制台、不创建任何云资源的前提下，为华为云单 ECS 部署准备环境与编排。

【必读文件】
- docs/07-部署与运维/README.md
- docs/04-架构设计/部署拓扑图详细说明.md
- infra/compose/docker-compose.dev.yml
- services/*/src/main/resources/application.yml

【约束】
1. 遵循一期拓扑：ECS 承载 WEB 静态站与反向代理、网关、业务服务、Redis、RabbitMQ、数据面索引消费；MySQL/ES/OBS 通过环境变量指向 RDS/CSS/OBS。
2. 不改业务代码、不改契约、不改已冻结架构；不创建或操作华为云资源。
3. 密钥只写占位符与生成方式，不写真实值；证书与 .env 不提交。
4. 在 infra/deploy 输出编排、Dockerfile、Nginx 配置、环境模板、MQ 初始化及 bootstrap/deploy/smoke 脚本。

【输出格式】
改动文件列表 + 每项用途 + 本机验证命令与真实输出 + 待云端执行步骤与缺口。

【检查点】
遇到需要变更部署拓扑、数据库迁移口径或采购规格时，先列出选项等待人工确认。
```

## 4. 输出格式要求

产出位于 `infra/deploy/`、`docs/07-部署与运维/华为云部署环境准备.md`，并同步提示词登记与 AI 使用日志。禁止写入机器绝对路径。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 云端资源规格与费用 | ECS/RDS/CSS/OBS 规格与代金券覆盖范围 |
| 正式入口与证书 | 使用 IP 自签证书还是域名 + 可信证书 |
| 首次管理员账号 | 初始化账号与口令的保管方式 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| 首次评估后填写 | | |

## 7. 评估记录

| 评估日期 | 使用场景 | 人工修正量 | effectScore | 结论 |
| --- | --- | --- | --- | --- |
| 【未评估】 | | | | |

> 评估后记录验证结果与评分依据，同步 lastEvaluated/effectScore/notes；评分标准见 prompts/README.md §6.2。