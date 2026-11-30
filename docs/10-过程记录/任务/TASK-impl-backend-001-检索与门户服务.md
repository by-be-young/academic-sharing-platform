# TASK-impl-backend-001-检索与门户服务

> 本文件是文档冻结时形成的实现范围说明，不作为任务发布/认领入口；任务认领见团队共享任务台账。本文件保留供范围、验收与追溯对照。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 建立检索与门户服务的实现边界、步骤与验证要求 |
| v1.1 | 2026-11-29 | 邹恒洲 / 吴昌骏 | 精简通用说明，保留实现边界与验收条件 |
| v1.2 | 2026-11-30 | 吴昌骏 | 标注为范围说明，不作为认领入口 |

## 1. 目标与开启条件

实现检索、学者门户、成果详情与维护、统计及对应创新能力，保证分页、对象权限和不可变快照语义。

编码入口：T-00～T-07 全部任务已合入 develop 并完成文档审核。启动时记录基线提交号。实现范围对应角色：检索与门户服务负责人；审核人 吴昌骏（2026-11-30）。任务认领见团队共享任务台账。

## 2. 输入

路径均相对仓库根，读取具体条款后实现，不复制契约或 DDL 正文。

- `specs/search/SPEC-SRCH-001-ES索引映射与分词策略.md`
- `specs/search/SPEC-SRCH-002-检索排序与分面规则.md`
- `specs/portal/SPEC-PORT-001-门户认领与审核流程.md`
- `specs/stats/SPEC-STAT-001-统计指标口径与共现网络.md`
- `specs/innovation/SPEC-INN-001-创新项能力与验收规则.md`
- `contracts/openapi/search.openapi.yaml`
- `contracts/openapi/scholar.openapi.yaml`
- `contracts/openapi/output.openapi.yaml`
- `contracts/openapi/stats.openapi.yaml`
- `contracts/events/scholaris.asyncapi.yaml`
- `docs/05-构件设计/database/schema.sql`

页面输入按 `docs/05-构件设计/ui/pages/00～10` 的对应链路读取；数据库字段以 `schema.sql` 与 `契约字段映射矩阵.md` 为准，页面不直连存储。共同规则 D-01～D-06 与各 SPEC AC 同时适用。

## 3. 允许与禁止修改路径

允许：`data-plane/analytics/**` 及其 `tests/unit/stats/**`、`tests/unit/innovation/**` 统计/图/预测用例；`services/search-service/**`、`services/output-service/**`、`services/stats-service/**`；`services/scholar-service/**` 仅门户展示、资料/成果维护、可见性、时间线与完善度；各模块测试。`services/pom.xml` 只登记本卡模块，合入时保留另一后端卡登记项。

禁止：`contracts/**`、`specs/**`、SRS、`docs/05-构件设计/**`、`infra/db/migration/**`、课程要求及其他卡负责的业务子域。若发现定义不足，登记 GAP 并回到文档修订流程，禁止在实现中另造字段、状态、权限或算法阈值。公共构建文件只做上述必要注册，先读取另一卡变更再合并。

## 4. 实现步骤

1. 创建 search/output/stats 模块 POM 与启动入口，依 Maven Wrapper 构建；scholar 模块基础由后端卡 002 提供，共用 domain 身份与授权接口。
2. 按契约实现三项检索操作，覆盖 OR 过滤、分面、自身过滤剔除、稳定排序、PIT 游标与旧索引切换行为。
3. 实现门户、详情与四类类型扩展字段、来源追溯；门户修改须原子比较版本并更新可见性/领域/审计。
4. 门户写动作调用已发布的事实变更入口，落库由数据面 merge 承担，禁止绕过唯一写入口；认领与认证操作由卡 002 承担。
5. 在 `data-plane/analytics` 实现统计计算，在 stats-service 实现查询与发布入口，两者通过私有快照契约交接。统计消费获准快照/增量，按固定 snapshotId 发布不可变结果文件和清单，支持重启恢复、失败保留旧快照、并列跨页及图规模边界。
6. 实现网络路径/中心度、预测与基线比较、相关成果、生成补充标记、时间线、来源完整度、门户完善度；按 INN SPEC 独立验收九项中的对应能力。

## 5. 交付物

- 三个独立 Maven 模块及 scholar 门户子域；各操作有契约一致的错误响应。
- 检索排序、门户版本、四类详情、统计与创新的 JUnit 测试及 Surefire/JaCoCo 报告。
- 统计快照存储适配器、备份说明和恢复测试；排序/分面压测接入联调计划。

## 6. 验证命令与证据

```powershell
# 仓库根；JDK 25；业务模块由本卡交付后执行
Set-Location services
.\mvnw.cmd -pl search-service,output-service,stats-service,scholar-service -am verify
Set-Location ..
# 数据面卡已建立 pyproject 和测试依赖后
python -m pytest tests/unit/stats tests/unit/innovation --cov=data-plane/analytics --cov-report=xml:build/reports/analytics-coverage.xml
```

标明“创建后”的命令由本卡交付相应工程后执行。报告记录命令、退出码、环境、样本与结果，失败项修复后复测。

## 7. 依赖与协作

依赖数据面快照/事件与索引投影，依赖卡 002 的认证、对象授权及 scholar 模块骨架；UI 字段输入来自页面 01～04、06。测试可基于契约固定数据先行，跨服务验证等待实际供给。

对接交付 operationId/channel、示例、环境入口及测试结果；通过服务接口访问其他子域。交接格式遵循[任务拆解与 Agent 交接](../../09-协作规范/08-任务拆解与Agent交接.md)。

## 8. 完成标准

- [ ] 本卡范围 operationId 均可调用；检索分页不重不漏，门户并发冲突可复现，认领证据限授权访问；统计 AC-1～AC-10 与 AC-IF-01 全部验证；检索排序或统计达到覆盖率阈值。
- [ ] 交付物、配置及测试入口可复现，报告对应实际代码提交。
- [ ] 对应需求、SPEC AC、契约与页面均有测试证据，错误边界已覆盖。
- [ ] 关联缺陷已修复复测；所需人工核查真实完成，审核人 吴昌骏（2026-11-30）。

## 9. 风险与退出条件

共享 scholar-service 与父 POM 必须按子域归属合并，不覆盖认领逻辑；统计使用获准事实投影，不跨域直读私有表；生成补充保留来源和标记。

前置缺失、定义冲突或依赖不可用时记录实际阻塞及受影响场景；独立可测试工作继续开展，依赖链路完成前不勾选对应验收项。结束交接包含修改路径、命令/结果、报告位置与剩余缺陷。

## 修订记录

| 日期 | 修改人/审核人 | 说明 |
| --- | --- | --- |
| 2026-11-29 | 邹恒洲 / 吴昌骏 | 编制实现范围、交付物与验收要求 |
| 2026-11-29 | 邹恒洲 / 吴昌骏 | 合并重复流程说明，协作细则引用共同规范 |
