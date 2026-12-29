---
id: PRM-CODEGEN-027
category: codegen
purpose: "实现 B 组 C2-05 学者门户维护与成果管理六项操作，补齐对象权限、乐观锁、审计、可见性与页面 03 响应样例"
version: "1.0.0"
model: "按工具类别记录模型标识"
owner: 吴文轩
created: "2026-12-16"
lastEvaluated: "2026-12-16"
effectScore: 4
inputs: ["contracts/openapi/scholar.openapi.yaml", "contracts/openapi/common.openapi.yaml", "specs/portal/SPEC-PORT-001-门户认领与审核流程.md", "docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md", "services/scholar-service/src/main/java/com/asp/scholar", "services/scholar-service/src/test/java/com/asp/scholar", "infra/db/migration/V1__baseline.sql", "services/scholar-service/db/migration/V2__claim_workflow.sql"]
outputs: ["services/scholar-service/src/main/java/com/asp/scholar", "services/scholar-service/src/test/java/com/asp/scholar", "services/scholar-service/examples", "scripts/check-c2-05.mjs", "docs/06-测试/证据/2026-12-17-C2-05"]
relatedSpec: "SPEC-PORT-001"
notes: "前置 C1-06、C1-08 已合入；只改 scholar-service 与其样例，不改契约、DDL、其他服务。评估 4/5：H2 HTTP 测试通过；需注意骨架鉴权未装配、异常处理器未注册、Map.of 不接受空值、部分更新丢摘要、来源重复插入与 JSON 函数不可移植等失效模式。原编号 PRM-CODEGEN-026（实现提交 459efd3），与 B 组 C2-06 编号冲突，变基到 group-b/stage2-code@8608a7a 时按 prompts/README.md §7 重编为 027。验证程序与截图已归档。"
taskId: "C2-05"
group: "B"
stage: "代码编写第二阶段"
baseline: "8608a7a"
---

# B 组 C2-05 学者门户维护与成果管理

> **编号说明**：本提示词原编号 `PRM-CODEGEN-026`（实现提交 `459efd3`）；变基到 `group-b/stage2-code@8608a7a` 时发现 B 组 C2-06 已使用 `PRM-CODEGEN-026`，按 `prompts/README.md` §7 重编为 `PRM-CODEGEN-027`，原编号保留作追溯。工作分支原为 `C2-05`，后重命名为 `B-C2-05`。

本次实际任务提示词来自负责人的直接指令：在 `group-b/stage2-code` 建立的 `C2-05` 分支上完成 B 组 C2-05。任务以 `docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md` 为准，不采用在线表与仓库不一致的表述。

目标：在 `scholar-service` 写入骨架上实现 `updateScholarPortal`、`createOutput`、`updateOutput`、`unlinkScholarOutput`、`setPortalVisibility`、`getPortalCompleteness` 六项操作；对象权限不明时返回 403，版本后写返回 409；可见性按门户展示信息与认领材料两类对象整体控制；每次维护写审计并记录前后值；完善度只列举缺失项与可跳转目标，不展示排名或评分。

硬约束：

1. 开工前核对 C1-06、C1-08 已完成且达到验收，确认其所依赖的写骨架、认领闭环、有效授权与只读门户可运行；如不满足，先补齐依赖再开始 C2-05。
2. 遵循 `api → application → domain ← infrastructure`，domain 不依赖 Spring/JPA；不跨服务直写其他服务数据表；不修改契约、SPEC 与 DDL。
3. 按契约保留 `Idempotency-Key` 语义；鉴权、对象权限与版本校验必须在写入前完成；写操作失败不落半成品。
4. 测试覆盖正常路径、403 越权、409 版本冲突、可见性两类对象、审计前后值与完善度字段；页面 03 交付响应样例和错误码清单。
5. 提交前运行 `services` 下的 `mvnw.cmd -pl scholar-service -am verify`，记录真实命令与结果；未执行的检查注明原因。

交付：代码、单元与 HTTP 级测试、页面 03 响应样例与错误码清单、提示词与 AI 使用记录、交接单。共享任务台账中的认领、审核人、状态和审核结论由真实人员填写。
