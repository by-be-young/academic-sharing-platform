# DDL 实跑验证记录

记录 `infra/db/migration/V1__baseline.sql`（36 表基线）在 MySQL 8.0 隔离实例上的实跑结果、契约/口径差异登记与未覆盖项。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人·审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-16 | 吴文轩 / 吕海齐 | 记录 历史版本 24 表脚本在 MySQL 9.4 的建表实跑，作为构件阶段对照稿 |
| v2.0 | 2026-11-26 | 刘正阳 / 吴昌骏 | 按 T-02 记录 36 表基线在 MySQL 8.0.45 的实跑、18 项已执行功能用例与 T19 复跑项、声明与实际双口径计数及 27 项契约/口径差异登记；D7/D12/D24-D27 已在 v2.1 处理 |
| v2.1 | 2026-11-27 | 王立斌 / 吴昌骏 | 补 D7、D12、D24～D27 处理结论；MySQL 8.0.45 复跑与 T19 标记为未执行 |
| v2.2 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 隔离 MySQL 8.0.45 复跑完整基线，核实 29 个 CHECK 并验证 T19 自指拒绝及合法重提引用 |
| v2.3 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 补三列及数据源完整性 CHECK 的隔离验证，统一 D7/D12/D26 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-29 | 邹恒洲 | 完整基线导入退出 0；36 表、264 列、49 外键、29 CHECK、21 唯一键；T19 自指报 3819，合法引用成功；保留 11 月 26 日 T1～T18 历史结果，本次验证范围见执行记录 |
| 2026-11-16 | 吴文轩 | 建立记录：24 表、217 字段、MySQL 9.4 建表与五项功能用例 |
| 2026-11-17 | 吕海齐 | 审核来源记录，清理不可移植路径与固定口令示例，未重跑数据库 |
| 2026-11-26 | 刘正阳 | 按 T-02 重写为 36 表基线记录：MySQL 8.0.45 实跑 0 错误，补双口径计数、功能用例与契约差异登记；v1.0 结论保留在 §八 |
| 2026-11-26 | 吕海齐 | 逐行审查 36 表 DDL，核对列类型、可空性、外键与 CHECK；三项取值按 §五 D1、D22、D23 口径确认 |
| 2026-11-26 | 刘正阳 | 按审查口径收口，ES 索引模板补 is_deleted、merged_into、content_hash 三个投影字段 |
| 2026-11-27 | 王立斌 | 按评审补回 `previous_application_id` 自指 CHECK；新增契约字段映射矩阵；将“闭环”改为“登记”，补 D24-D27 与 T19；MySQL 8.0.45 复跑待执行 |
| 2026-11-27 | 王立斌 | 补 D7、D12、D24～D27 处理结论并改写 §五 首段；§六 复跑项改为本轮未执行；版本升至 v2.1 |
| 2026-11-27 | 王立斌 | 明确历史实测范围及新增 CHECK、T19 的复测条件 |
| 2026-11-30 | 吴昌骏 | 评审通过；确认 36 表、30 CHECK 与迁移脚本一致 |

## 一、验证对象与结论

| 项 | 内容 |
| --- | --- |
| 验证对象 | `infra/db/migration/V1__baseline.sql`（36 张表，由 `docs/05-构件设计/database/schema.sql` 同源生成） |
| 执行时间 | 2026-11-26 |
| 执行环境 | 隔离 MySQL **8.0.45** 实例，独立数据目录与 3307 端口，不连接既有业务实例 |
| 数据库 | 临时库 `asp_t02`，`utf8mb4` / `utf8mb4_0900_ai_ci`，验证结束后删除 |
| 执行方式 | 全量脚本一次性导入，捕获客户端退出码与错误输出 |
| 结论 | **原 v2.0 实跑通过**，T1～T18 的结果保留于 §三。2026-11-29 对含新增约束的完整基线再次导入，退出码 0，无错误输出，29 个 CHECK 已建立；T19 的拒绝与合法引用对照通过，详细步骤见 §九 |

## 二、声明口径与实际口径计数

同一套 DDL 有两种计数口径：**声明口径**取自 `schema.sql` 文本，**实际口径**取自 `information_schema`（MySQL 会为外键自动补建索引）。两者都要给出，避免核对时误判"缺索引"。

| 指标 | 声明口径 | 实际口径 | 说明 |
| --- | --- | --- | --- |
| 表 | 36 | 36 | 差 0 |
| 字段 | — | 264 | 含 4 个 STORED 生成列、13 个 JSON 列；可空 85 列 |
| 主键 | 36 | 36 | 每表 1 个 |
| 唯一键（不含主键） | 21 | 21 | `table_constraints` 中 `UNIQUE` 计数 |
| 普通索引 | 38 | 38 | 非唯一索引中排除隐式外键索引后一致 |
| 隐式外键索引 | 0 | 24 | MySQL 为未覆盖的外键子列自动建索引；索引对象合计 119 |
| 外键 | 49 | 49 | 均为 `RESTRICT`，无级联删除 |
| CHECK | 29 | 29 | 2026-11-29 完整基线复跑，含 `previous_application_id` 自指 CHECK；其余未重新统计的指标沿用 11 月 26 日记录 |
| ENUM 列 | 25 | 25 | 涉及 17 张表，取值见 §四 |
| 生成列 | 4 | 4 | `out_output_author.role_key`、`out_output_field.primary_marker`、`clm_portal_grant.active_marker`、`sys_user_role.active_marker` |
| 禁止表 `out_update_record` | 0 | 0 | 按 T-02 边界不建该表 |

## 三、功能验证用例

11 月 26 日基线导入后执行 T1～T18；`code` 为 mysql 客户端退出码。11 月 29 日重新导入完整基线并执行 T19，历史用例结果与新增约束实测按日期区分。

| # | 验证内容 | 期望 | 实测 | 结论 |
| --- | --- | --- | --- | --- |
| T1 | 表数量 | 36 | 36 | 通过 |
| T2 | `col_task.status` 拒绝第七态 `PARTIAL_SUCCESS` | 失败 | `ERROR 1265 Data truncated for column 'status'` | 通过 |
| T3 | 申诉缺 `parent_claim_id` | 失败 | `ERROR 3819 clm_claim_request_chk_3` | 通过 |
| T4 | 认领申请携带 `parent_claim_id` | 失败 | `ERROR 3819 clm_claim_request_chk_2` | 通过 |
| T5 | 未绑定材料却填 `bound_at` | 失败 | `ERROR 3819 clm_claim_material_chk_2` | 通过 |
| T6 | 单件 5,000,001 字节 | 失败 | `ERROR 3819 clm_claim_material_chk_1` | 通过 |
| T7 | 单件 5,000,000 字节 | 成功 | `code=0` | 通过 |
| T8 | 审核通过但三项勾选含假值 | 失败 | `ERROR 3819 clm_claim_review_chk_2` | 通过 |
| T9 | 申请人自审 | 失败 | `ERROR 3819 clm_claim_review_chk_1` | 通过 |
| T10 | `merged_into` 指向自身 | 失败 | `ERROR 3819 out_output_chk_1` | 通过 |
| T11 | 重复有效角色授权 | 失败 | `ERROR 1062 uk_user_role_active` | 通过 |
| T12 | 撤销后重新授予同一角色 | 成功 | `code=0` | 通过 |
| T13 | 治理动作幂等键重复 | 失败 | `ERROR 1062 uk_gov_action_idempotency` | 通过 |
| T14 | 外键引用不存在的数据源 | 失败 | `ERROR 1452 col_task_ibfk_1` | 通过 |
| T15 | 系统动作审计 `actor_id` 为空 | 成功 | `code=0` | 通过 |
| T16 | 权限码取四类之外的值 | 失败 | `ERROR 1265 Data truncated for column 'permission_code'` | 通过 |
| T17 | 生成列 `active_marker` 取值 | 1 | 1 | 通过 |
| T18 | 排除表 `out_update_record` 不存在 | 0 | 0 | 通过 |
| T19 | `previous_application_id` 指向自身 | 失败 | 2026-11-29：`ERROR 3819 clm_claim_request_chk_5`；合法引用旧申请退出 0 | 通过 |

## 四、ENUM 取值清单（实际口径 25 列）

| 表.列 | 取值 |
| --- | --- |
| `sys_user.status` | active, disabled |
| `sys_role_permission.permission_code` | collection:manage, claim:review, data:govern, permission:configure |
| `col_source.status` | active, inactive, degraded |
| `col_source.permission_status` | pending, approved, rejected |
| `out_output.output_type` | paper, patent, project, award |
| `out_output.date_precision` | day, month, year, unknown |
| `out_paper` / `out_patent` / `out_project` / `out_award` 的 `output_type` | paper, patent, project, award（默认值对应各自类型） |
| `clm_claim_request.request_kind` | claim, appeal |
| `clm_claim_request.status` | submitted, verifying, pending_conditions, pending_review, approved, rejected, expired |
| `clm_claim_request.queue_state` | normal, held |
| `clm_claim_material.file_type` | pdf, jpg, png |
| `clm_claim_review.decision` | approved, rejected |
| `col_task.status` | pending, running, success, failed, retrying, stopped |
| `col_task.result_status` | complete, partial_success |
| `col_task.operation_action` | stop, reopen |
| `col_task.operation_state` | accepted, processing, completed |
| `col_task.index_state` / `col_task.stats_state` | pending, processing, ready, failed |
| `col_task_log.status` | PENDING, RUNNING, SUCCESS, FAILED, RETRYING, STOPPED |
| `gov_governance_item.status` | pending, applied, rejected |
| `gov_governance_action.result` | applied, rejected |
| `out_correction.status` | submitted |

## 五、契约/口径差异与处理

逐项列出与 `contracts/openapi/` v1.0 不完全一致之处及处理方式。27 项均给出处理结论：D1～D23 由 DDL 注释或本文说明承担，D7、D12、D24～D27 于 2026-11-27 补结论；D7、D12、D26 已与契约、迁移及字典同步。

| # | 契约 | 本基线 | 处理与依据 |
| --- | --- | --- | --- |
| D1 | `CollectionTask.status` 大写六态，description 注明"迁移表 `col_task.status` 使用对应小写值" | 小写六态 | 按契约 description 存小写，接口返回大写；与 T-02"接口按契约返回大写状态值"一致 |
| D2 | `CollectionTask.resultStatus` | `result_status ENUM('complete','partial_success')` | 直接落库，未形成结果为空 |
| D3 | `CollectionTask.statusUrl` | 不落库 | 派生字段：由任务标识拼接轮询地址 |
| D4 | `CollectionTask.downstream` 嵌套对象 | `index_state` / `stats_state` 两列 | 拆列保存，取值与契约四态一致 |
| D5 | `CollectionTask.failureReasons` 数组 | `failure_reasons JSON` | 数组以 JSON 保存，空值表示无失败 |
| D6 | `CollectionTask.operation` 可空对象 | `operation_action` / `operation_state` 两列 | 成对写入，CHECK 保证同时为空或同时非空 |
| D7 | SourceRegistration 三项登记允许 null | 三列可空，获批状态有完整性 CHECK | null 直接保存缺项；pending/rejected 可登记缺项，approved 要求允许采集、有效许可及限速；启动再按当前版本准入校验 |
| D8 | `SourceRegistration.configVersion/status/permissionStatus` | `config_version` / `status` / `permission_status` | 逐列对应 |
| D9 | `SourceValidation.eligible/reasons` | `eligible` 派生、`reasons` 落 `validation_reasons` | 准入结论实时判定不入库，依据列表留痕供复核 |
| D10 | `ClaimAppeal` 独立资源 | 复用 `clm_claim_request`：`request_kind='appeal'` + `parent_claim_id` | 维持 36 表预算；CHECK 保证申诉必挂原申请、认领申请不挂 |
| D11 | `Claim.queueState` / `Claim.missingConditions` | `queue_state` / `missing_conditions` | 竞争申请挂起状态与需补件缺项需持久化 |
| D12 | ClaimReview.decision 为 approve/reject | approved/rejected | 契约已补双向映射说明；服务按请求和响应边界转换 |
| D13 | `ClaimReview` 三项勾选 | `check_clear` / `check_valid` / `check_consistent` + CHECK | 通过决定必须三项为真，数据库拒绝"未勾选却通过" |
| D14 | `Evidence.mediaType` 三个 MIME 类型 | `file_type ENUM('pdf','jpg','png')` | 存储用短类型，响应层映射 MIME |
| D15 | `Evidence` 无上传者与绑定字段 | `uploader_id` / `bound_at` / `created_at` | 材料先上传后绑定；未绑定材料 24 小时清理由 `delete_after` 承载 |
| D16 | 材料单申请累计 20,000,000 字节 | 未用 CHECK 表达 | 跨行累计无法由单行 CHECK 保证，由服务事务校验 |
| D17 | `AuditEvent` 字段 `actorId/action/objectType/objectId/result` | 同名列；旧列 `operator_id/action_code/resource_type/resource_id/result_code` 更名为对应列并删除 | 按 T-02 以 `AuditEvent` 为准，采用改名而非并存，避免两套语义；索引同步更名 |
| D18 | `AuditEvent.beforeValue/afterValue` 无类型约束 | `JSON` | 存脱敏后的快照或字段值，缺失一侧为空 |
| D19 | `PermissionReceipt.granted` | 不落库 | 派生字段：由 `sys_user_role` 有效授权聚合判定 |
| D20 | `CurrentUser.permissions` | 不落库 | 派生字段：有效 `sys_user_role` → `sys_role_permission` 聚合 |
| D21 | `CurrentUser.scholarId` | 不落库 | 派生字段：由有效 `clm_portal_grant` 反查，账号不直接持有学者标识 |
| D22 | `CorrectionReceipt.status` 仅 `submitted` | `ENUM('submitted')` | 与契约一致；后续流转在治理项留痕，扩展需先改契约 |
| D23 | 契约无账号状态枚举 | `sys_user.status ENUM('active','disabled')` | 认证与停用判定所需最小两态；增加锁定态需先补契约 |
| D24 | `GovernanceItem.objectId` 为不透明字符串 `Id` | `gov_governance_item.object_id BIGINT UNSIGNED` | 结论：保留 `BIGINT` 主键列，不透明性在接口层保持；服务层按 `object_type` 解析 `objectId`，校验目标对象存在且类型匹配，超出 64 位或解析失败按 400 拒绝，跨类型混用不入库 |
| D25 | 同库状态口径：`col_task.status` 小写六态 | `col_task_log.status` 大写六态 | 结论：任务对外状态只取 `col_task.status`，按 D1 小写落库、大写返回；`col_task_log.status` 是执行侧日志的阶段标记，表示单次尝试的执行阶段，不对接口暴露，两套枚举各自封闭，不参与同一判定 |
| D26 | 类型专属日期为 day 或 unknown | 专利 application_date、项目 starts_on/ends_on 为 DATE | day 直接保存，unknown/null 表示缺失；年/月精度只在成果主表保存；契约及示例已同步 |
| D27 | ES 投影字段 `is_deleted` / `merged_into` / `content_hash` | 源列 `deleted` / `merged_into` / `content_hash` | 结论：投影名以 `is_deleted` 为唯一字段名，源列 `deleted` 只在写索引时映射一次；模板、映射文档与重建脚本统一读投影名，查询默认排除 `is_deleted=true` 与 `merged_into` 非空文档 |

## 六、未覆盖项

| 项 | 原因 | 后续 |
| --- | --- | --- |
| 存量数据迁移 | 本脚本为全量基线，仓库无既有业务数据 | 上线前按 T-02"迁移核对"把旧 `PARTIAL_SUCCESS` 记录落为 `status='success'`、`result_status='partial_success'` |
| 大数据量写入与索引性能 | 未造百万级数据 | 实现阶段压测 |
| 单申请材料累计上限 | 跨行约束 | 服务事务校验，集成测试覆盖 |
| 到期清理任务 | 依赖调度实现 | 清理逻辑读 `delete_after`，实现阶段补用例 |
| 生僻字与四字节符号 | 未测 | 需要时补 `utf8mb4` 用例 |

## 七、复现要求

在隔离的 MySQL 8.0 实例上执行 `infra/db/migration/V1__baseline.sql`，核对 §二 的双口径计数与 §三 的 18 项用例。连接信息使用环境变量或受控凭证，不把口令与机器安装路径写入仓库；验证完成后删除临时库。

导入时必须显式指定客户端字符集，并用输入重定向而不是 Shell 管道喂给客户端，否则中文列注释会在导入阶段被替换为 `?`：PowerShell 5 管道到原生命令时默认按 ASCII 编码，中文字符在进入 mysql 客户端之前就已丢失，事后加 `--default-character-set` 也无法恢复。

```text
# 推荐：命令行重定向，字符集显式指定
mysql --default-character-set=utf8mb4 -h <host> -P <port> -u <user> -p <db> < infra/db/migration/V1__baseline.sql
```

导入后自查（期望第二项为 0）：

```sql
SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '<db>';
SELECT COUNT(*) FROM information_schema.columns
WHERE table_schema = '<db>' AND column_comment LIKE '%?%';
```

结构验证不受该问题影响，但注释丢失会使字段字典与 DDL 的注释无法回溯，属于必须重跑的情形。

## 八、v1.0 记录摘要（历史版本 24 表，已被本基线取代）

| 项 | 内容 |
| --- | --- |
| 验证对象 | `sql/V1__init_schema.sql`（24 张表、217 个字段） |
| 执行时间 | 2026-11-16 |
| 执行环境 | MySQL 9.4.0，临时库，验证后删除 |
| 实测 | 表 24、无主键表 0、字段 217、JSON 字段 10、唯一键 18、索引含主键 68、建表报错 0 |
| 功能用例 | 默认值生效、类型默认值、主表与扩展表一对一、唯一约束生效、事务回滚，五项均通过 |
| 后续处理 | 该脚本作为 历史版本对照稿保留，不再作为迁移基线；36 表基线迁移改用 `infra/db/migration/V1__baseline.sql` |

## 附录 A 契约字段映射矩阵

响应字段→表列/派生规则的完整矩阵见 [契约字段映射矩阵](契约字段映射矩阵.md)。

## 九、2026-11-29 新增约束复跑

使用独立数据目录、仅监听回环地址的 MySQL 8.0.45，创建空库 `asp_t06`，以 UTF-8 字节输入导入 `infra/db/migration/V1__baseline.sql`。导入退出 0，无错误输出。查询 `information_schema` 得到：36 表、264 列、36 主键、21 唯一键、49 外键、29 CHECK；含问号的字段注释数为 0。

复现 T19 的测试数据与语句如下，全部为合成数据：

```sql
INSERT INTO sys_user(id,username,password_hash)
VALUES(1,'fixture','test-only');
INSERT INTO sch_scholar(id,display_name,name_norm)
VALUES(1,'测试学者','test');
INSERT INTO clm_claim_request(id,account_id,scholar_id,status,submitted_at)
VALUES(10,1,1,'submitted',UTC_TIMESTAMP());

-- 单独执行，预期失败：ERROR 3819，clm_claim_request_chk_5。
UPDATE clm_claim_request SET previous_application_id=id WHERE id=10;

-- 失败语句后继续单独执行，预期成功。
INSERT INTO clm_claim_request
  (id,account_id,scholar_id,previous_application_id,status,submitted_at)
VALUES(11,1,1,10,'submitted',UTC_TIMESTAMP());
SELECT id,previous_application_id FROM clm_claim_request ORDER BY id;
```

实测拒绝语句退出 1，错误为 `ERROR 3819 (HY000): Check constraint 'clm_claim_request_chk_5' is violated.`；合法引用退出 0，最终两行分别为 `10 / NULL`、`11 / 10`。测试库删除退出 0，独立实例已关闭。此次未重跑 T2～T18，也未运行服务性能测试；对应历史结果和实现验收保持各自证据范围。

## 2026-11-29 修订记录

| 日期 | 修改人/审核人 | 说明 |
| --- | --- | --- |
| 2026-11-29 | 邹恒洲 / 吴昌骏 | 补三列及数据源完整性 CHECK 的隔离验证，统一 D7/D12/D26 |

## 十、前置收口后的完整基线验证

2026-11-29 在独立 MySQL 8.0.45 实例重新导入更新后的完整基线，退出 0；36 表、267 列、36 主键、49 外键、21 唯一键、30 CHECK，字段注释损坏数 0。新增三列为申请快照、成果佐证数组、门户类别可见性；数据源三项登记改为可空，并增加获批完整性 CHECK。§二的旧计数保留其历史执行范围，当前结构以本节实测及 schema.sql 为准。

| 用例 | 实际结果 | 结论 |
| --- | --- | --- |
| T19 自指与合法旧申请引用 | 自指 ERROR 3819，合法引用退出 0 | 通过 |
| 数据源三项缺失，以 pending 登记 | 退出 0 | 通过 |
| 缺项直接标 approved | ERROR 3819，获批约束拒绝 | 通过 |
| robots=true、非空许可、rate_limit=1 后获批 | 退出 0 | 通过 |
| 申请资料 JSON 与空成果数组回读 | fixture@example.org / 0 | 通过 |
| 门户证据可见性回读 | authorized_only | 通过 |

实测仅证明字段和约束行为。账号归属、申请必填、成果归属、对象权限、并发版本与快照文件恢复由对应实现任务自动化验证。测试库已删除，独立实例已关闭；无既有业务数据库被连接或修改。审核人 吴昌骏（2026-11-30）。
