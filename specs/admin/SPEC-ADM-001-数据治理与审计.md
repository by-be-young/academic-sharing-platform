# SPEC-ADM-001：数据治理与审计

> **上游依据**：任务书 二·（一）2、二·（五）1；[SRS](../../docs/01&02-需求调研&需求建模/02-需求建模/提交材料/软件需求规格说明书（SRS）/软件需求规格说明书-SRS.md) SRS-ADM-001、SRS-ADM-002、SRS-COL-001、SRS-ETL-004、SRS-ETL-005、SRS-OPT-009、§7.3.7 DEC-11；[架构设计 §3.4/§6.2/§8.4](../../docs/01-项目框架与架构设计.md)；`contracts/openapi/admin.openapi.yaml` v1.0 的治理、审计、权限与数据源操作；`contracts/openapi/output.openapi.yaml` 的 `submitOutputCorrection`；`docs/05-构件设计/database/schema.sql` 的 `gov_governance_item`、`gov_governance_action`、`sys_audit_log`、`out_correction`、`col_source`
> **下游文档**：[SPEC-SEC-001](../security/SPEC-SEC-001-认证鉴权与权限模型.md) §2.2 H 权限码与对象授权；[SPEC-COLL-001](../collector/SPEC-COLL-001-数据源接入与合规准入.md) §2.2 数据源登记；[SPEC-ETL-002](../etl/SPEC-ETL-002-去重与学者消歧算法.md) §2.4 治理合并与纠正；[specs/README.md](../README.md)；页面 09 治理工作台、10 审计日志、07 采集任务管理

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.1 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 治理依据与执行请求对齐 |
| v1.2 | 2026-12-29 | 吴昌骏 | 登记 admin-service 治理队列、预览执行、审计、权限与数据源只读实现及测试落点；规则未变 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-29 | 邹恒洲 | 治理依据与执行请求对齐 |
| 2026-12-29 | 吴昌骏 | 登记 admin-service 与成果纠正实现及测试落点；版本升至 v1.2 |

| 项 | 内容 |
| --- | --- |
| 规范编号 | SPEC-ADM-001 |
| 版本 | v1.2 |
| 状态 | 新建稿，审核人吴昌骏（2026-11-30）；v1.2（2026-12-29）登记 admin-service 与成果纠正实现及测试落点 |
| 负责人 | 王立斌 |
| 创建日期 | 2026-11-27 |
| 上游依据 | 任务书 二·（一）2、二·（五）1；架构 §3.4/§6.2/§8.4；SRS SRS-ADM-001、002 |
| 对应代码 | `services/admin-service/**`（治理队列、影响预览与执行、审计、权限、数据源只读）、`services/output-service/**`（成果纠正 `submitOutputCorrection`） |
| 对应测试 | `services/admin-service/src/test/java/com/asp/admin/**`、`services/output-service/src/test/java/com/asp/output/application/CorrectionServiceTest.java` |

---

## 1. 做什么（功能范围）

### 1.1 目标

规定数据治理队列的登记、预览与执行，管理操作审计轨迹的字段与保留期，角色权限授予与撤销，以及数据源登记的只读列表与准入校验，使治理动作可预判影响、可回退、可追溯。

### 1.2 范围

- **包含**：治理问题项的类型、依据、状态与分页；治理动作的影响预览、预览版本与作废；执行幂等键、影响清单、前后值与执行结果；治理合并的恢复依据；审计事件字段、脱敏、180 天保留；权限授予与撤销的入口与对象；数据源登记只读列表与准入校验；成果纠错受理单。
- **不包含**：采集任务的创建、调度与停止（[SPEC-COLL-002](../collector/SPEC-COLL-002-采集任务状态机与限速重试.md)）；去重与消歧阈值算法（[SPEC-ETL-002](../etl/SPEC-ETL-002-去重与学者消歧算法.md)）；认证令牌与权限码取值（[SPEC-SEC-001](../security/SPEC-SEC-001-认证鉴权与权限模型.md)）；统计快照口径（[SPEC-STAT-001](../stats/SPEC-STAT-001-统计指标口径与共现网络.md)）。

### 1.3 输入 / 输出

| 项 | 内容 | 形式 |
| --- | --- | --- |
| 输入 | 治理筛选条件与分页；治理动作与依据；审计筛选条件；权限授予或撤销请求；数据源标识与配置版本；纠错说明 | HTTP 请求 |
| 输出 | 治理队列分页结果；预览影响清单与预览标识；执行结果与审计标识；审计分页结果；授权回执；准入结论与缺项依据 | 统一响应 + 审计表 |

---

## 2. 怎么做（接口 / 算法 / 约束）

### 2.1 接口契约

契约文件 `contracts/openapi/admin.openapi.yaml` v1.0 与 `contracts/openapi/output.openapi.yaml` v1.0 是唯一事实源。

| operationId | 方法 / 路径 | 所需权限码 | 主要请求 | 主要响应 | 落点表 |
| --- | --- | --- | --- | --- | --- |
| `listGovernanceItems` | `GET /api/v1/admin/governance` | `data:govern` | `status`、`page`、`size` | `items[]`、`total`、`page`、`size` | `gov_governance_item` |
| `previewGovernance` | `POST /api/v1/admin/governance/{id}/preview` | `data:govern` | `version`、`action`、`reason`、`targetId` | `previewId`、`version`、`affectedOutputs`、`affectedScholars`、`affectedSearch`、`affectedIds` | `gov_governance_action` |
| `executeGovernance` | `POST /api/v1/admin/governance/{id}/execute` | `data:govern` | `previewId`、`version`、幂等键 | `id`、`version`、`auditId`、`affectedIds` | `gov_governance_action`、`sys_audit_log` |
| `listAuditEvents` | `GET /api/v1/admin/audit` | 按对象权限 | `traceId`、`objectType`、时间区间、分页 | `AuditEvent` 分页 | `sys_audit_log` |
| `grantPermission` | `POST /api/v1/admin/accounts/{id}/permissions/grant` | `permission:configure` | 权限码或角色 | 授权回执 | `sys_user_role`、`sys_audit_log` |
| `revokePermission` | `POST /api/v1/admin/accounts/{id}/permissions/revoke` | `permission:configure` | 权限码或角色 | 撤权回执 | `sys_user_role`、`sys_audit_log` |
| `listSourceRegistrations` | `GET /api/v1/admin/collection/sources` | `collection:manage` | 分页 | `SourceRegistration` 分页 | `col_source` |
| `validateSourceRegistration` | `GET /api/v1/admin/collection/sources/{id}/validate` | `collection:manage` | 数据源标识 | `sourceId`、`configVersion`、`eligible`、`reasons` | `col_source` 只读 |
| `submitOutputCorrection` | `POST /api/v1/outputs/{id}/corrections` | 登录访问者 | 纠错说明与依据 | 受理回执 | `out_correction` |

治理队列的 `size` 默认 20，超过 100 按 100 返回；审计与治理均按对象权限过滤，越权对象不出现在结果中。

### 2.2 算法与规则

**A. 治理项登记**：无法按规则判定的重复、学者关联与分类问题登记为治理项，字段为 `kind`、`status`、`object_type`、`object_id`、`evidence_ref`、`version`；`status` 取 `pending`、`applied`、`rejected`，非 `pending` 必须有 `decided_at`。

**B. 治理队列查询**：按 `status` 过滤并按 `created_at` 升序分页，先进入队列者先处理；`evidence_ref` 指向来源记录或原始快照，界面可直接定位依据。无 `data:govern` 权限返回 403。

**C. 影响预览**：`previewGovernance` 在只读事务中按当前数据版本计算受影响成果数、学者数、检索结果数与对象标识列表，写 `gov_governance_action` 的 `preview_id`、`preview_version`、`affected_outputs`、`affected_scholars`、`affected_search`、`affected_ids`；预览不修改任何业务事实。

**D. 预览时效**：预览绑定数据版本；执行时携带 `previewId` 与 `version`，服务映射到持久化的 `preview_id` 与 `preview_version`，数据版本已变化则预览作废，须重新预览后执行，返回 409 并说明作废原因。

**E. 执行与幂等**：`executeGovernance` 校验 `version` 与幂等键，同一幂等键再次提交时返回首次执行的结果；幂等键唯一索引为 `uk_gov_action_idempotency`。执行写 `before_value`、`after_value`、`result`、`executed_by`、`executed_at`，并在同一事务内写 `sys_audit_log`，`audit_id` 回填到动作记录。

**F. 恢复依据**：治理动作支持 `merge`、`correct`、`restore` 三类；`restore` 依据动作记录的 `before_value` 与受影响清单回退，回退本身再记一条治理动作与审计，历史动作不删除。错误合并的纠正按 [SPEC-ETL-002](../etl/SPEC-ETL-002-去重与学者消歧算法.md) §2.4 执行。

**G. 权限授予与撤销**：只允许持有 `permission:configure` 的账号操作；授予写 `sys_user_role`，撤销写 `revoked_at`，同一账号同一角色只允许一条有效授权；不得由被授权账号自身执行，写入前比对操作账号与目标账号。权限码取值与对象授权模型见 [SPEC-SEC-001](../security/SPEC-SEC-001-认证鉴权与权限模型.md) §2.2 H。

**H. 审计事件**：每条审计记录含 `trace_id`、`actor_type`、`actor_id`、`action`、`object_type`、`object_id`、`detail`、`before_value`、`after_value`、`result`、`created_at`。系统动作用 `actor_type='system'`、`actor_id` 为空。`before_value` 与 `after_value` 保存脱敏快照，缺失一侧为空；`detail` 不写密钥与个人敏感信息。

**I. 审计保留与查询**：审计保留 180 天，到期由清理任务按 `created_at` 删除；查询按 `created_at` 倒序分页，可按 `trace_id` 精确定位，从失败请求可追到对应操作、对象与结果。

**J. 数据源登记只读与准入校验**：列表只读返回 `name`、`robotsAllowed`、`license`、`rateLimit`、`configVersion`、`status`、`permissionStatus`；`validateSourceRegistration` 逐项核对三项登记与许可状态，任一缺失即 `eligible=false` 并在 `reasons` 列出缺项。准入结论实时判定不入库，依据列表留痕供复核；登记写入由数据源负责人按 [SPEC-COLL-001](../collector/SPEC-COLL-001-数据源接入与合规准入.md) §2.2 执行，管理界面只读。

**K. 成果纠错**：访问者对成果提交纠错，写 `out_correction`，`status` 固定 `submitted`，进入治理队列待处理；纠错内容与证据引用可追，处理结论写治理项。

### 2.3 边界条件与异常

| 场景 | 期望行为 |
| --- | --- |
| 无 `data:govern` 访问治理队列 | 403，不返回条目 |
| 治理项不存在 | 404 |
| 预览后数据版本变化 | 409，预览作废并提示重新预览 |
| 重复幂等键提交执行 | 返回既有执行结果，不重复变更 |
| 执行中并发提交同一治理项 | 后到者 409，保留先到结果 |
| 治理项已处理再次执行 | 409，保留原决定 |
| 恢复动作缺少 `before_value` | 409，拒绝恢复并说明缺少依据 |
| 审核人或配置者操作本人对象 | 403，记审计 |
| 数据源三项登记缺项 | `eligible=false`，`reasons` 列出缺项 |
| 审计查询越权对象 | 结果为空，不提示对象存在 |
| 审计记录超过 180 天 | 由清理任务删除，查询不再返回 |

### 2.4 约束

- **性能约束**：治理队列与审计分页在单页 20 条时 P95 < 300 ms；预览在 10 万条受影响对象以内完成，超出时按分片统计并标注口径。
- **合规约束**：审计保留 180 天；`before_value` 与 `after_value` 脱敏；不记录密钥、口令与个人敏感信息。
- **依赖约束**：治理读写 `gov_governance_*`、`sys_audit_log`、`out_output` 与署名表；跨服务经契约调用，不直连他域数据库；写业务库唯一入口是 `data-plane/etl/merge`，治理执行由该入口落库。
- **一致性约束**：预览与执行采用同一版本判定；执行结果与预览计数差异必须为 0，否则拒绝执行并登记差异。

---

## 3. 做到什么程度（验收标准）

| 编号 | 验收项 | 度量方式 | 阈值 |
| --- | --- | --- | --- |
| AC-1 | 治理队列按状态过滤、分页返回 `items`、`total`、`page`、`size`，无权限 403 | 集成测试 | 用例全通过 |
| AC-2 | 治理项类型、依据、状态可查，`evidence_ref` 可定位原始依据 | 集成测试 + 界面抽查 | 依据缺失 0 例 |
| AC-3 | 预览只读，前后业务事实不变，返回四项影响计数与对象标识 | 集成测试 | 事实变更 0 条 |
| AC-4 | 预览版本与执行版本一致时差异为 0；数据变更后预览作废并 409 | 集成测试 | 差异 0，作废可复现 |
| AC-5 | 同一幂等键重复执行返回既有结果，事实只变更一次 | 单元测试 | 用例全通过 |
| AC-6 | 执行写前后值与审计，`auditId` 可回查；恢复动作依据 `before_value` 可回退 | 单元测试 | 用例全通过 |
| AC-7 | 审计字段齐全，含 `traceId`、对象、操作人、结果、前后值；180 天保留可清理 | 单元测试 + SQL 抽查 | 缺字段 0 例 |
| AC-8 | 权限授予与撤销只允许 `permission:configure`，重复有效授权被唯一键拒绝，自身授权被拒 | 单元测试 + 集成测试 | 越权 0 例 |
| AC-9 | 数据源列表只读，三项登记缺项时 `eligible=false` 且 `reasons` 列明 | 集成测试 | 用例全通过 |
| AC-10 | 纠错受理写 `out_correction`，状态 `submitted` 并进入治理队列 | 集成测试 | 用例全通过 |
| AC-11 | 治理与审计核心逻辑行覆盖率 | JaCoCo | ≥ 80% |

### 测试要求

- 单元测试覆盖用例：队列过滤与分页、预览只读、预览版本作废、幂等键重复、并发执行、已处理再执行、恢复缺依据、权限自身授权、审计字段与脱敏、数据源缺项、纠错受理。
- 覆盖率要求（核心模块 ≥ 80%）：`services/admin-service` 治理与审计相关行覆盖率 ≥ 80%。
- 测试数据来源：`data/samples/governance/**`、`data/samples/audit/**`，均脱敏。

---

## 4. 防御性设计说明

| 要素 | 说明 |
| --- | --- |
| 精确性 | 接口与落点见 §2.1；队列与预览见 §2.2 A～D；执行、幂等与恢复见 §2.2 E～F；权限见 §2.2 G；审计见 §2.2 H～I；数据源只读与准入见 §2.2 J；纠错见 §2.2 K |
| 预判依赖 | 实现前必须先读：本 SPEC、`contracts/openapi/admin.openapi.yaml`、`contracts/openapi/output.openapi.yaml`、`schema.sql` 的治理与审计四表、SPEC-SEC-001 §2.2 H、SPEC-COLL-001 §2.2、SPEC-ETL-002 §2.4 |
| 人工检查点 | 治理动作码集合如需扩充、审计保留期如需调整，由数据治理负责人在实现前确认并登记；本规范取 `merge`、`correct`、`restore` 三类与 180 天 |
| 强类型 | 治理状态、动作码与执行结果用枚举；预览与执行 DTO 与契约一致；版本与幂等键在入口统一校验 |

---

## 5. 修订历史

| 版本 | 日期 | 修改人 | 说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-27 | 王立斌 / 吴昌骏 | 按 T-03 动作 1 新建：治理队列、类型、依据、状态与分页；预览、执行、幂等键、影响清单与恢复依据；审计 `traceId`、对象、前后值与 180 天；权限授予撤销；数据源只读列表与准入校验；审核人吴昌骏（2026-11-30） |
| v1.1 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 治理依据与执行请求对齐 |
| v1.2 | 2026-12-29 | 吴昌骏 | 登记 admin-service 治理、审计、权限与数据源只读及成果纠正实现与测试落点，规则未变 |

---

## 6. 评审记录

| 日期 | 评审人 | 主要意见 | 结论 |
| --- | --- | --- | --- |
| 2026-11-30 | 吴昌骏 | 新建稿，审核人吴昌骏（2026-11-30） | 审核通过 |

## 治理依据与执行请求对齐

治理队列 evidence 为结构化依据或 null：kind 为 source_record/correction/snapshot，referenceId 为不透明引用，summary 为脱敏摘要。服务解析 evidence_ref 并按 data:govern 和对象范围授权后返回；缺依据为 null，执行前必须满足对应治理动作的依据校验。预览提交 version/action/reason/targetId，执行提交 previewId/version 与 Idempotency-Key；执行从已保存预览取得动作和目标，版本过期返回 409，重新预览。
