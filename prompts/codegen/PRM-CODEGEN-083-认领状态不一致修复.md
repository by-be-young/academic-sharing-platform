---
id: PRM-CODEGEN-083
category: codegen
purpose: 修复学者认领通过后检索列表仍显示未认领的投影不一致问题，补充认领授权变化即时同步、定时对账与线上修复
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [services/scholar-service/src/main/java/com/asp/scholar/application/ClaimService.java, services/scholar-service/src/main/java/com/asp/scholar/application/AppealService.java, services/scholar-service/src/main/java/com/asp/scholar/infrastructure/ClaimConfiguration.java, infra/compose/stage2/scholar_projection.py]
outputs: [services/scholar-service/src/main/java/com/asp/scholar/application/ClaimPorts.java, services/scholar-service/src/main/java/com/asp/scholar/infrastructure/search/ElasticsearchScholarClaims.java, services/scholar-service/src/test/java/com/asp/scholar/infrastructure/search/ElasticsearchScholarClaimsTest.java, 线上 scholaris-scholar 容器与 asp_scholars 投影认领状态修复]
relatedSpec: specs/portal/SPEC-PORT-001-门户认领与审核流程.md
notes: ES 学者投影的 claim_status 是展示派生字段，认领授权表 clm_portal_grant 为事实源；认领审核或申诉通过后即时更新投影，失败不回滚事务，并由定时对账兜底修复
taskId: 认领状态不一致修复
group: 共同维护
stage: 代码编写第二阶段
baseline: 79506fbd
---

# 认领状态不一致修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈学者检索卡片显示“未认领”而门户详情显示“已认领”，要求修复
> **下游文档**：`services/scholar-service/README.md`、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于保证认领状态在学者列表、成果检索作者标注和门户详情之间一致。线上学者 Yan-xia Cheng（724329315247172937）的认领授权于 2026-12-29 07:58 UTC 生效，但 `asp_scholars_v7` 投影生成于 07:04 UTC，`claim_status` 仍为 `unclaimed`；门户详情实时读取 `clm_portal_grant` 显示已认领，检索列表读投影显示未认领。

## 2. 提示词正文

```text
修复认领状态不一致的bug
```

## 3. 边界与验证

- 端口：`ClaimPorts.ClaimProjection` 提供 `scholarClaimState` 与 `reconcile`；`ClaimService` 审核通过与 `AppealService` 申诉通过提交事务后调用即时更新，失败仅记录告警不回滚业务事务。
- 实现：`ElasticsearchScholarClaims` 通过 `_update` 更新 `asp_scholars` 文档 `claim_status` 并 `refresh=wait_for`；定时对账读取 `clm_portal_grant` 有效授权与 ES 中 `claim_status=claimed` 文档，只批量修正缺失的已认领与遗留的已认领，分页按 `scholar_id` 排序。
- 配置：`ClaimConfiguration` 注册端口实现；维护任务默认启动 15 秒后执行、每 10 秒对账，可通过 `asp.claim.projection-initial-ms`、`asp.claim.projection-sync-ms` 调整；测试夹具延后周期避免后台线程干扰。
- 测试：`./mvnw.cmd -B -pl scholar-service -am test` 57 项通过、2 项跳过；新增 `ElasticsearchScholarClaimsTest` 2 项覆盖即时更新与对账修复。
- 线上：发布 `scholaris-scholar:claim-sync-20261229` 并重建 `scholaris-scholar-1`，启动后首轮对账日志“置为已认领=1”；公网 `/api/v1/search/scholars?q=Yan-xia%20Cheng` 与 `/api/v1/scholars/724329315247172937` 均返回 `claimState=claimed`，ES 文档 `claim_status` 已更新。保留旧镜像标签 `scholaris-scholar:before-claim-sync-20261229`。未提交、推送或合并。