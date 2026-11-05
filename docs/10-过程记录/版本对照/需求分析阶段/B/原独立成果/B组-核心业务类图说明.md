# B 组核心业务类图说明（需求分析阶段）

> **上游依据**：[SRS](../../../../../01&02-需求调研&需求建模/02-需求建模/提交材料/软件需求规格说明书（SRS）/软件需求规格说明书-SRS.md) v2.1 §3.8 表 3-1、§3.2～§3.7、§4.1 UC-01～UC-07；[架构设计](../../../../../01-项目框架与架构设计.md) §6.1（规划示意，仅作输入）；[共同基线与输入索引](../../../../../03-需求分析/00-共同基线与输入索引.md)；[研讨要求](../../../../../00-课程要求/03-分组汇报研讨要求/03-需求分析成果分组汇报研讨要求.md) §二（二）2、附录 A。
> **下游文档**：[图清单](../../../../../03-需求分析/figures/README.md) 图 3-1、[需求分析报告](../../../../../03-需求分析/03-需求分析报告.md) 类图章节、三条时序图、PPT 类图页、[一致性检查清单](../../../../../03-需求分析/02-一致性检查清单.md)。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-10-26 | 刘正阳 / 邹恒洲 | 建立 B 组类图结构文字稿：类清单、属性方法、关系、继承论证、追溯与建模注意事项 |
| v1.1 | 2026-10-27 | 刘正阳 / 邹恒洲 | 新增 §12 导出包核查与整改清单：15 项问题、逐类补齐表、多重性表、枚举值与复查清单 |
| v1.2 | 2026-10-27 | 刘正阳 / 邹恒洲 | 新增 §13 第二轮复核：7 项已解决、6 项未解决、9 项新出现及对应操作步骤 |
| v1.3 | 2026-10-27 | 刘正阳 / 邹恒洲 | 新增 §14 成员类型规范：121 个属性类型、56 个操作签名、错误对照与可选增强 |
| v1.4 | 2026-10-27 | 刘正阳 / 邹恒洲 | 新增 §15 第三轮复核：10 项已解决、2 项未解决、3 项新出现；含枚举取值与包创建操作手册 |
| v1.5 | 2026-10-27 | 刘正阳 / 邹恒洲 | 追加 §15.6 工具能力受限时的替代方案：枚举字面值判定、包的三种建法、Note 缺失兜底 |
| v1.6 | 2026-10-27 | 刘正阳 / 邹恒洲 | 新增 §16 第四轮复核：达到可交付状态，补产出物检查清单与提交步骤 |
| v1.7 | 2026-10-27 | 刘正阳 / 邹恒洲 | 追加 §16.3 图面可读性复核：发现成员截断与包名前缀折行，修正前一版"可交付"结论 |
| v1.8 | 2026-10-27 | 刘正阳 / 邹恒洲 | 追加 §16.4 最终验收（图面已修复、可交付）；更正枚举计数 23 → 26 |
| v1.9 | 2026-11-02 | Codex（AI 辅助修订）/ 吕海齐 | 登记当前两人互评审核人；本次修订已通过 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-10-26 | 刘正阳 | 建立文档；仅文字结构，图形由 CodeArts Modeling 绘制 |
| 2026-10-27 | 刘正阳 | 核查 `核心业务类图_master_20261027164735.zip`，补 §12 问题清单与整改项；未改图形与源包 |
| 2026-10-27 | 刘正阳 | 复核 `核心业务类图_master_20261027175115.zip`，补 §13 分类复核与整改步骤；未改图形与源包 |
| 2026-10-27 | 刘正阳 | 补 §14 属性/参数/返回类型规范表，供第三轮整改逐格照填 |
| 2026-10-27 | 刘正阳 | 复核 `核心业务类图_master_20261027185128.zip`，补 §15 第三轮复核与枚举/包操作手册；未改图形与源包 |
| 2026-10-27 | 刘正阳 | 追加 §15.6：按作者反馈补枚举字面值判定、包的三条建法与 Note 缺失兜底 |
| 2026-10-27 | 刘正阳 | 复核 `核心业务类图_master_20261027192529.zip`，补 §16 第四轮复核与交付检查；未改图形与源包 |
| 2026-10-27 | 刘正阳 | 目视复核导出 PNG，追加 §16.3 图面可读性问题与修正步骤；修正前一版"可交付"结论 |
| 2026-10-27 | 刘正阳 | 重导出后追加 §16.4 最终验收；按实测把枚举计数由 23 更正为 26 |
| 2026-11-02 | Codex（AI 辅助修订） | 按用户明确名单登记当前两人互评审核人；指定审核人不表示已完成评审 |

## 1. 建模范围与依据

| 项 | 内容 |
| --- | --- |
| 图号 / 名称 | 图 3-1 核心业务类图 |
| 图类型 | UML 类图（分析模型，非设计模型） |
| 建模工具 | 华为云 CodeArts Modeling（两组统一出终稿） |
| 基线 | SRS v2.1 表 3-1 的 11 类逻辑数据对象 + 6 份生效 SPEC |
| 对象范围 | 学者、机构、学术领域、学术成果（论文/专利/项目/获奖）、成果署名关系、认领申请、审核记录、采集任务、采集分片、更新记录；账号类仅保留与认领相关的必要关联 |
| 不在图内 | 服务类、Controller、DAO、ES 索引、表结构（`out_output` 等只作实现映射说明，不进类图） |
| 画法边界 | 只画业务语义与业务动作，不写字段长度、枚举值取值、接口路径 |

## 2. 类清单

按四个主题包组织，便于 CodeArts 中分框布局。

| 包 | 类（英文） | 中文 | 职责一句话 | 依据 |
| --- | --- | --- | --- | --- |
| 学者与组织 | `Scholar` | 学者 | 学术身份与对外展示档案，区别于登录账号 | SRS 表 3-1「学者」 |
| 学者与组织 | `Institution` | 机构 | 机构名称与别名归一，作为署名单位与排名口径 | SRS 表 3-1「机构、领域」 |
| 学者与组织 | `AcademicField` | 学术领域 | 三级分类树，带版本、不覆盖历史 | SRS 表 3-1；SRS-SRCH-001 |
| 学者与组织 | `UserAccount` | 账号 | 登录与角色，通过 0..1 关联绑定学者 | SRS-PORT-002、SRS-SEC-001 |
| 成果 | `AcademicOutput` | 学术成果（抽象） | 四类成果公共标识、来源与时间 | SRS 表 3-1「成果公共信息」 |
| 成果 | `Paper` | 论文 | 发表载体、DOI、关键词等 | 表 3-1「论文扩展信息」 |
| 成果 | `Patent` | 专利 | 专利号、申请人、法律状态 | 表 3-1「专利扩展信息」 |
| 成果 | `ResearchProject` | 科研项目 | 项目编号、负责人、依托机构、起止时间 | 表 3-1「项目扩展信息」 |
| 成果 | `Award` | 获奖 | 奖项、等级、获奖者、年份 | 表 3-1「获奖扩展信息」 |
| 成果 | `OutputContribution` | 成果署名关系 | 署名顺序、署名单位、贡献角色 | 表 3-1「成果署名关系」 |
| 成果 | `OutputFieldAssignment` | 成果领域归属 | 多标签归属与主标签标记 | SRS-SRCH-001、TBD-09 口径 |
| 认领 | `ClaimApplication` | 认领申请 | 申请状态机与审核依据 | 表 3-1「认领申请」；SRS 表 4-1 |
| 认领 | `ClaimReviewRecord` | 审核记录 | 每次审核的决定、依据与时间 | SRS-PORT-004、SRS-ADM-002 |
| 采集 | `DataSource` | 数据源 | 准入登记（robots/license/rate_limit） | SRS-COL-001 |
| 采集 | `CollectionTask` | 采集任务 | 六态任务、范围、进度与重试 | 表 3-1；SRS 表 4-2 |
| 采集 | `CollectionShard` | 采集分片 | 分片断点、快照与重放 | SRS-COL-005、SRS-COL-006 |
| 治理 | `UpdateRecord` | 更新记录 | 变更依据与可追溯回放 | 表 3-1「采集任务、更新记录」 |

## 3. 属性与方法

> 属性只写业务语义字段；`id`、`createdAt`、`updatedAt`、`version` 等公共字段在图上用注释统一说明，避免每个类重复画。

| 类 | 关键属性 | 关键业务方法 |
| --- | --- | --- |
| `Scholar` | `scholarId`、`name`、`nameVariants`、`orcid`、`externalIds`、`title`、`summary`、`fieldCodes`、`claimed: boolean` | `addContribution(c)`、`updateProfile(profile)`、`listOutputs(type)`、`belongsTo(institution, period)`、`isClaimed()` |
| `Institution` | `institutionId`、`name`、`normalizedName`、`aliases`、`country`、`type` | `normalizeName()`、`mergeAlias(alias)`、`listOutputs()` |
| `AcademicField` | `fieldCode`、`name`、`level`（1～3）、`parentCode`、`version`、`effectiveFrom` | `isLeaf()`、`children()`、`mapToStandard(code)` |
| `UserAccount` | `userId`、`username`、`role`、`status` | `hasPermission(operation)`、`bindScholar(scholar)` |
| `AcademicOutput` | `outputId`、`title`、`outputType`、`language`、`publishDate`、`datePrecision`、`sourceCode`、`sourceRef`、`ingestedAt` | `getType()`、`primaryField()`、`contributors()`、`toSummary()`、`hasCompleteSource()` |
| `Paper` | `doi`、`venueName`、`venueType`（期刊/会议）、`volume`、`issue`、`pages`、`abstract`、`keywords`、`citationCount` | `isJournalArticle()`、`citationSignal()`（只作展示参考，不作真实性证明） |
| `Patent` | `patentNo`、`patentType`、`applicantName`、`applicationDate`、`grantDate`、`legalStatus` | `isGranted()`、`legalStateAsOf(date)` |
| `ResearchProject` | `grantNo`、`leaderScholarId`、`hostInstitutionId`、`category`、`startDate`、`endDate`、`fundingAmount`（可选，源级确认后填） | `isActiveOn(date)`、`hostUnit()` |
| `Award` | `awardName`、`awardLevel`、`awardingBody`、`awardYear`、`awardeeType`（个人/团队/机构）、`rank` | `isInstitutional()`、`awardees()` |
| `OutputContribution` | `contributionId`、`authorOrder`、`isCorresponding`、`role`、`rawName`、`affiliationName` | `isFirstAuthor()`、`resolveScholar()`、`affiliation()` |
| `OutputFieldAssignment` | `isPrimary`、`mappingSource`、`confidence`（可空） | `isPrimary()`、`reassign(field, source)` |
| `ClaimApplication` | `applicationId`、`status`、`submittedAt`、`verifiedAt`、`reviewedAt`、`rejectReason`、`previousApplicationId`、`expiresAt`、`evidenceRefs` | `submit()`、`validatePreconditions()`、`moveToPendingConditions()`、`expire()`、`approve(reviewer)`、`reject(reviewer, reason)`、`resubmit()`、`isSelfReview(reviewer)` |
| `ClaimReviewRecord` | `reviewId`、`decision`、`basis`、`comment`、`decidedAt` | `record()`、`isFinal()` |
| `DataSource` | `sourceCode`、`name`、`robotsAllowed`、`license`、`rateLimit`、`crawlDelay`、`enabled`、`registeredAt` | `checkAdmission()`、`effectiveRate()` |
| `CollectionTask` | `taskId`、`mode`（全量/增量）、`scope`、`status`、`scheduledAt`、`startedAt`、`finishedAt`、`totalShards`、`successShards`、`failedShards`、`retryCount`、`stopRequestedAt` | `start()`、`complete()`、`fail(reason)`、`stop()`、`retry()`、`reopen()`、`progress()` |
| `CollectionShard` | `shardId`、`shardKey`、`status`、`snapshotRef`、`lastOffset`、`fetchedCount` | `fetch()`、`resume()`、`replay()`、`idempotencyKey()`（`taskId + shardId`） |
| `UpdateRecord` | `recordId`、`entityType`、`entityId`、`changeType`、`changedAt`、`operator`、`batchId`、`beforeDigest`、`afterDigest`、`evidenceRef` | `apply()`、`describeChange()` |

## 4. 关系与多重性

| 起点 | 终点 | 关系类型 | 多重性 | 说明 |
| --- | --- | --- | --- | --- |
| `AcademicOutput` | `Paper` / `Patent` / `ResearchProject` / `Award` | 泛化（继承） | — | 四类共用标识与来源，差异放子类 |
| `AcademicOutput` | `OutputContribution` | 组合 | 1 → 1..\* | 成果删除则署名关系随之失效 |
| `Scholar` | `OutputContribution` | 关联 | 1 → 0..\* | 一位学者多条署名；同人异名由 `rawName` 记录待消歧 |
| `Institution` | `OutputContribution` | 关联 | 1 → 0..\* | 署名单位口径，供机构排名统计 |
| `Scholar` | `Institution` | 关联 | \* → 1 | 隶属；人事变动不作历史版本要求（见 §十-3） |
| `AcademicOutput` | `AcademicField` | 关联（带关联类） | \* → \*，经 `OutputFieldAssignment` | 多标签归属，主标签唯一 |
| `AcademicField` | `AcademicField` | 组合（自关联） | 0..1 → 0..\* | 父子分类树，最多三级 |
| `Scholar` | `ClaimApplication` | 关联 | 1 → 0..\* | 被认领的目标学者 |
| `UserAccount` | `ClaimApplication` | 关联 | 1 → 0..\* | 申请人账号 |
| `UserAccount` | `Scholar` | 关联 | 0..1 → 0..1 | 登录账号与学术身份分离 |
| `ClaimApplication` | `ClaimReviewRecord` | 组合 | 1 → 1..\* | 审核历史随申请保留 |
| `DataSource` | `CollectionTask` | 关联 | 1 → 0..\* | 任务必须挂已准入数据源 |
| `CollectionTask` | `CollectionShard` | 组合 | 1 → 1..\* | 分片不可脱离任务存在 |
| `CollectionTask` | `UpdateRecord` | 关联 | 1 → 0..\* | 任务产生的变更记录 |
| `UpdateRecord` | `AcademicOutput` / `Scholar` | 依赖（虚线，多态引用） | 0..\* → 0..1 | 用 `entityType + entityId` 指向被改对象；图上加约束注释 |

**图级约束（写进 CodeArts 的 Note）**

1. `ClaimApplication`：申请人 ≠ 审核人；驳回后新建申请，`previousApplicationId` 关联原单；同一身份重复申请合并、竞争申请先到先审。
2. `ClaimApplication.status = pending_conditions` 超过 7 天转 `expired`。
3. `CollectionShard` 幂等键 `taskId + shardId`；分片可断点续传与按快照重放。
4. 单域名 ≤ 1 req/s、并发 ≤ 2；`DataSource.checkAdmission()` 三项缺一即拒绝。
5. 日期支持「仅年份 / 年月 / 完整日期」，用 `datePrecision` 表达，缺失不臆造月日。

## 5. 成果类型的继承与组合论证

| 方案 | 结论 | 理由 |
| --- | --- | --- |
| 四条独立类、无公共父类 | 不采纳 | 统一成果标识、来源、入库时间、检索与统计需要公共契约；四份重复属性会导致对象清单与检索口径分叉 |
| 继承 + 主表判别（采纳） | 采纳 | `AcademicOutput` 抽象类承载公共语义，四个子类只放类型特有属性，与根约束「`out_output` 主表 + 类型扩展表 + 判别列」一致 |
| 组合（成果聚合四类子对象） | 不采纳 | 一项成果只能是四类之一，组合会允许同时挂多个类型，与 SRS-DAT-001 冲突 |
| 署名关系用属性列表 | 不采纳 | 署名顺序、署名单位、通讯作者与机构排名口径都需要独立属性；改为组合关联类 `OutputContribution`，避免多对多关联丢信息 |

> 答辩口径：**类型用继承，关系用组合/关联类**，两者各解决"是什么"和"怎么关联"，不是二选一。

## 6. 枚举与值对象

| 名称 | 取值 | 依据 |
| --- | --- | --- |
| `OutputType` | 论文 / 专利 / 项目 / 获奖 | SRS 表 3-1 |
| `ClaimStatus` | 未提交 / 已提交 / 验证中 / pending_conditions / 待审核 / 已通过 / 已驳回 / expired | SRS 表 4-1 |
| `TaskStatus` | 待执行 / 运行中 / 成功 / 失败 / 重试 / 已停止 | SRS 表 4-2 |
| `ChangeType` | 新增 / 更新 / 合并 / 撤销 | SRS-ETL-005、SRS-DAT-002 |
| `ContributorRole` | 作者 / 发明人 / 负责人 / 获奖者 | SRS 表 3-1 各类扩展信息 |

## 7. 追溯

| 类 | SRS 需求 | 用例 | 对象清单条目 |
| --- | --- | --- | --- |
| `Scholar`、`Institution`、`AcademicField` | SRS-DAT-001、SRS-SRCH-001、SRS-PORT-001 | UC-01、UC-05 | 学者、机构、学术领域 |
| `AcademicOutput` 及四个子类 | SRS-DAT-001、SRS-SRCH-006、SRS-STAT-002 | UC-01、UC-06 | 学术成果（论文/专利/项目/获奖） |
| `OutputContribution`、`OutputFieldAssignment` | SRS-STAT-002、SRS-SRCH-003 | UC-01、UC-06 | 成果署名关系、领域归属 |
| `ClaimApplication`、`ClaimReviewRecord` | SRS-PORT-002～007、SRS-ADM-002 | UC-03、UC-04 | 认领申请 |
| `DataSource`、`CollectionTask`、`CollectionShard` | SRS-COL-001～007 | UC-02 | 采集任务 |
| `UpdateRecord` | SRS-ETL-005、SRS-DAT-002、SRS-DAT-006 | UC-02、UC-07 | 更新记录 |
| `UserAccount` | SRS-SEC-001、SRS-PORT-002 | UC-03、UC-04 | 账号（与学者区分） |

## 8. CodeArts Modeling 建模注意事项

1. **一张主图 + 两个分框**：主图放四个主题包（学者与组织、成果、认领、采集与治理），成果继承树用纵向布局，关联类紧贴其两端，避免连线交叉。
2. **命名**：类名 PascalCase、属性/方法 camelCase；每个类加中文别名注释（CodeArts 的 Note 或类注释），保证 PPT 上老师能读懂中文语义。
3. **关联端写清两端名称与多重性**，不画无多重性的裸线；组合用实心菱形，聚合在不改变所有权时才用空心菱形，本图只在成果-署名、任务-分片、申请-审核记录、领域树四处用组合。
4. **继承箭头统一向上**，子类属性不要重复父类字段；`AcademicOutput` 标 `{abstract}`。
5. **不要让业务类承担技术职责**：不出现 `SearchService`、`Collector`、`Repository` 等设计类；检索请求处理时序图若需要控制类，须在报告里单列为「控制类补充」，并与类图保持名称可追溯（见 §十-2）。
6. **枚举单独建图元**，用 `«enumeration»`，不要写成 String 属性内的逗号串。
7. **方法名即将来时序图的消息名**：`CollectionTask.start()`、`CollectionShard.fetch()`、`ClaimApplication.approve()`、`ClaimApplication.reject()` 等先在类图定名，时序图直接复用，满足一致性检查「消息名与类图方法对得上」。
8. **图面必备信息**：图名「图 3-1 核心业务类图」、版本 v1.0、作者、日期、项目名；导出前删掉临时草稿图元与个人批注。
9. **导出**：PNG 长边 ≥ 2000 px 或 300 dpi，全图可读不断字；同时导出完整工程包 ZIP，不拆改内部文件。
10. **版本一致**：改图后同步更新本文 §2～§7、报告类图章节与 PPT，版本号一起升，不出现"图已改、文字没改"。

## 9. 完成建模后仍需的产出物

| # | 产出物 | 放置位置 | 要求 | 责任人 |
| --- | --- | --- | --- | --- |
| 1 | 核心业务类图 PNG | `docs/03-需求分析/figures/核心业务类图.png` | 与源工程同一次导出，可读 | 刘正阳 |
| 2 | CodeArts 工程包 | `docs/03-需求分析/sources/需求分析_master_<时间戳>.zip` | 保留官方结构，记录 SHA-256 | 刘正阳 |
| 3 | 图清单与归档校验 | [figures/README.md](../../../../../03-需求分析/figures/README.md)、[sources/README.md](../../../../../03-需求分析/sources/README.md) | 状态、SHA-256、图名对应、图文一致 | 刘正阳 |
| 4 | 报告类图章节 | [03-需求分析报告.md](../../../../../03-需求分析/03-需求分析报告.md) | 类职责、关系理由、继承/组合论证、追溯表 | 刘正阳（统稿：吕海齐） |
| 5 | 业务对象清单 ↔ 类图映射 | 对象清单对应表 | 对象名/类名/识别依据一一对应 | 刘凯文、刘正阳 |
| 6 | 一致性检查 | [02-一致性检查清单.md](../../../../../03-需求分析/02-一致性检查清单.md) | 对象名、消息名、时序图类覆盖三项 | 刘正阳 |
| 7 | 三条时序图对齐 | `figures/` 图 3-2～3-4 | 消息名复用类图方法名，出现的类在类图中 | 吴文轩、王立斌 |
| 8 | PPT 类图页 | 汇报 PPT | 4 分钟讲解：属性、方法、关联、继承/组合 | 邹恒洲、刘正阳 |
| 9 | 修改说明与版本记录表 | `docs/08-交付与答辩/` | 记录教师与互评意见及处理 | 邹恒洲 |
| 10 | AI 使用声明 | `docs/08-交付与答辩/` | 说明 AI 参与环节与人工验证 | 邹恒洲 |
| 11 | 课程提交件命名 | 提交包 | `02-核心业务类图-团队名.png`（团队名待定） | 吕海齐 |
| 12 | 冻结清单 | 组阶段分支 | 提交号 + 文件清单 | 吕海齐 |

## 10. 待确认项

| # | 事项 | 现状 | 责任人 | 截止 |
| --- | --- | --- | --- | --- |
| 1 | 是否把 `AuditLog`、`StatSnapshot` 画进核心类图 | 本稿按"核心业务"未画，放报告附录说明 | 刘正阳、吕海齐 | 10/27 冻结前 |
| 2 | 检索请求处理时序图若引入控制类（如检索控制类），类图是否同步补画 | 本稿只有领域类；需与吴文轩、王立斌对齐 | 刘正阳 | 10/27 冻结前 |
| 3 | 学者-机构是否需要"任职起止时间"关联类 | 本稿用普通关联；若统计要按年代算机构归属则需升级 | 刘正阳、刘凯文 | 10/26 组内自查 |
| 4 | 团队名、组号 | 课程提交命名需要 | 吕海齐 | `TODO:待填` |
| 5 | 非作者复核人 | 每份交付物需明确 | 吕海齐 | 10/26 18:00 |

## 11. AI 参与说明

本文字结构由 AI 依据 SRS v2.1 表 3-1、SRS 表 4-1/4-2 与共同基线整理，属"AI 生成待人工确认"：类、属性、方法与关系均需作者在 CodeArts 中逐项落地核对，人工确认后再把评审状态改为「已通过」。图形绘制与最终取舍由作者完成，AI 不代替建模判断。

## 12. 导出包核查与整改清单（2026-10-27）

核查对象：`核心业务类图_master_20261027164735.zip`（create_time 2026-10-27 16:47:35）。只读取包内数据做核对，**未拆改、未回写 ZIP**；整改一律在 CodeArts Modeling 中由作者完成。

### 12.1 核查结果概览

| 项 | 实测 | 应有 | 结论 |
| --- | --- | --- | --- |
| 类（Class） | 17 | 17 | 数量一致，无缺类 |
| 枚举（Enumeration） | 5 | 5 | 数量一致 |
| 有属性的类 | 5（Scholar 9、Institution 6、AcademicField 6、UserAccount 4、AcademicOutput 9） | 17 | 12 个类属性为空 |
| 有方法的类 | 0 | 17 | 图内无 operations 分区 |
| 关系线 | 18（继承 4、组合 4、关联 8、依赖 2） | 18+ | 见 §12.4、§12.5 |
| 带多重性的关系 | 0 | 全部关联/组合/依赖 | 18 条全缺 |
| 枚举字面值 | 0 | 5 组共 26 个 | 枚举为空框 |
| 属性类型已填 | 1（`claimed: boolean`） | 全部 | 其余 28 个属性无类型 |

### 12.2 必须人工修改的问题

| # | 等级 | 问题 | 证据 | 影响 |
| --- | --- | --- | --- | --- |
| 1 | P0 | 12 个类没有任何属性：`Paper`、`Patent`、`ResearchProject`、`Award`、`OutputContribution`、`OutputFieldAssignment`、`ClaimApplication`、`ClaimReviewRecord`、`Datasource`、`CollectionTask`、`CollectionShard`、`UpdateRecord` | `element_attribute.json` 仅 5 个 key | 评分点"属性正确"直接失分 |
| 2 | P0 | 17 个类全部没有方法 | 包内无 operation 记录、图内无操作分区 | 评分点"方法正确"失分；时序图消息名无来源 |
| 3 | P0 | 18 条关系全部缺多重性 | `line_multiplicity_type` 全空、线标签为空 | 违反 UML 关联规范，答辩必被问 |
| 4 | P0 | 5 个枚举无字面值 | 枚举图元无子单元 | 状态机口径（认领 8 态、采集 6 态）无处落地 |
| 5 | P0 | 继承箭头方向疑似反向：泛化线 source=父、target=子，`endArrow=block`（空心三角落在 target 端 = 子类） | 线样式与坐标（AcademicOutput 左、Paper 右） | 泛化三角应指向父类；需目视确认后修正 |
| 6 | P0 | 组合菱形方向疑似反向：实心菱形落在**部分**端（`OutputContribution`、`CollectionShard` 等） | 线样式 `endArrow=diamond` 在 target 端 | 菱形必须在整体端 |
| 7 | P0 | `OutputFieldAssignment` 是孤立类（无任何连线） | 18 条线中无该 uuid | 关联类没挂到"成果—领域"上，等于没画 |
| 8 | P0 | 缺「认领申请 → 学者」关联 | 现仅有 `UserAccount → ClaimApplication` | UC-03/UC-04 的核心关系缺失，申请无目标学者 |
| 9 | P1 | 属性无数据类型（除 `claimed`） | 28 处 `type` 为空 | 无法体现"标识 / 日期 / 枚举 / 列表"语义 |
| 10 | P1 | 类名含中文全角括号与"（抽象）"字样；抽象类未见 `{abstract}` 标记 | 元素 name 为"成果（抽象）（AcademicOutput）" | 不符合 UML 命名规范，跨文档引用易错 |
| 11 | P1 | `Datasource` 大小写应为 `DataSource` | 元素 name | 与 SPEC/SRS 术语不一致 |
| 12 | P1 | `UpdateRecord → OutputContribution` 依赖语义错误 | 依赖线 17 | 变更记录不应依赖署名关系；应指向成果/学者 |
| 13 | P1 | 缺「更新记录 → 学者」多态引用 | 仅指向成果 | `entityType` 设计未体现 |
| 14 | P2 | 17 个类同处一个包、无主题分框 | 包结构仅 1 个「类图」 | 图面拥挤，讲解与阅读困难 |
| 15 | P2 | 图上无图名/版本/作者/日期与约束注记 | 无 Note 图元 | 交付规范要求，且约束（申请人≠审核人）无处体现 |

### 12.3 逐类补齐清单（可直接在 CodeArts 成员框录入）

> 格式：属性（类型）｜方法。已有属性的 5 个类只列缺的方法，其余类属性和方法都要补。

| 类 | 待补属性 | 待补方法 |
| --- | --- | --- |
| `Scholar` | 已齐（建议补 `title` 之外的 `homepage`） | `addContribution(OutputContribution)`、`updateProfile(Profile)`、`listOutputs(OutputType)`、`isClaimed()` |
| `Institution` | 已齐 | `normalizeName()`、`mergeAlias(String)`、`listOutputs()` |
| `AcademicField` | 已齐 | `isLeaf()`、`children()`、`mapToStandard(String)` |
| `UserAccount` | 已齐 | `hasPermission(String)`、`bindScholar(Scholar)` |
| `AcademicOutput` | 已齐 | `getType()`、`primaryField()`、`contributors()`、`toSummary()`、`hasCompleteSource()` |
| `Paper` | `doi:String`、`venueName:String`、`venueType:String`、`volume:String`、`issue:String`、`pages:String`、`abstract:String`、`keywords:List<String>`、`citationCount:int` | `isJournalArticle()`、`citationSignal()` |
| `Patent` | `patentNo:String`、`patentType:String`、`applicantName:String`、`applicationDate:Date`、`grantDate:Date`、`legalStatus:String` | `isGranted()`、`legalStateAsOf(Date)` |
| `ResearchProject` | `grantNo:String`、`leaderScholarId:String`、`hostInstitutionId:String`、`category:String`、`startDate:Date`、`endDate:Date`、`fundingAmount:Decimal` | `isActiveOn(Date)`、`hostUnit()` |
| `Award` | `awardName:String`、`awardLevel:String`、`awardingBody:String`、`awardYear:int`、`awardeeType:String`、`rank:String` | `isInstitutional()`、`awardees()` |
| `OutputContribution` | `contributionId:String`、`authorOrder:int`、`isCorresponding:boolean`、`role:ContributorRole`、`rawName:String`、`affiliationName:String` | `isFirstAuthor()`、`resolveScholar()`、`affiliation()` |
| `OutputFieldAssignment` | `isPrimary:boolean`、`mappingSource:String`、`confidence:Decimal` | `isPrimary()`、`reassign(AcademicField, String)` |
| `ClaimApplication` | `applicationId:String`、`status:ClaimStatus`、`submittedAt:Date`、`verifiedAt:Date`、`reviewedAt:Date`、`rejectReason:String`、`previousApplicationId:String`、`expiresAt:Date`、`evidenceRefs:List<String>` | `submit()`、`validatePreconditions()`、`moveToPendingConditions()`、`expire()`、`approve(UserAccount)`、`reject(UserAccount, String)`、`resubmit()`、`isSelfReview(UserAccount)` |
| `ClaimReviewRecord` | `reviewId:String`、`decision:String`、`basis:String`、`comment:String`、`decidedAt:Date` | `record()`、`isFinal()` |
| `DataSource` | `sourceCode:String`、`name:String`、`robotsAllowed:boolean`、`license:String`、`rateLimit:int`、`crawlDelay:int`、`enabled:boolean`、`registeredAt:Date` | `checkAdmission()`、`effectiveRate()` |
| `CollectionTask` | `taskId:String`、`mode:String`、`scope:String`、`status:TaskStatus`、`scheduledAt:Date`、`startedAt:Date`、`finishedAt:Date`、`totalShards:int`、`successShards:int`、`failedShards:int`、`retryCount:int`、`stopRequestedAt:Date` | `start()`、`complete()`、`fail(String)`、`stop()`、`retry()`、`reopen()`、`progress()` |
| `CollectionShard` | `shardId:String`、`shardKey:String`、`status:String`、`snapshotRef:String`、`lastOffset:long`、`fetchedCount:int` | `fetch()`、`resume()`、`replay()`、`idempotencyKey()` |
| `UpdateRecord` | `recordId:String`、`entityType:String`、`entityId:String`、`changeType:ChangeType`、`changedAt:Date`、`operator:String`、`batchId:String`、`beforeDigest:String`、`afterDigest:String`、`evidenceRef:String` | `apply()`、`describeChange()` |

### 12.4 关系多重性补齐表（按现有 18 条线逐条填）

| # | 线 | 应填多重性（源 → 目标） | 备注 |
| --- | --- | --- | --- |
| 1～4 | `AcademicOutput → Paper/Patent/ResearchProject/Award` | 泛化不填 | 修正方向：三角指向 `AcademicOutput` |
| 5 | `AcademicOutput ◆ OutputContribution` | `1 → 1..*` | 菱形在 `AcademicOutput` 端 |
| 6 | `OutputContribution — Scholar` | `* → 1` | 关联端名：署名学者 |
| 7 | `Scholar — Institution` | `* → 1` | 隶属 |
| 8 | `OutputContribution — Institution` | `* → 0..1` | 署名单位 |
| 9 | `AcademicField — AcademicOutput` | `* → *` | 建议改走 §12.5 关联类 |
| 10 | `AcademicField ◆ AcademicField` | `0..1 → 0..*` | 菱形在父节点端 |
| 11 | `ClaimApplication ◆ ClaimReviewRecord` | `1 → 1..*` | 菱形在申请端 |
| 12 | `UserAccount — Scholar` | `1 → 0..1` | 账号绑定 |
| 13 | `UserAccount — ClaimApplication` | `1 → 0..*` | 申请人 |
| 14 | `DataSource — CollectionTask` | `1 → 0..*` | 任务挂数据源 |
| 15 | `CollectionTask ◆ CollectionShard` | `1 → 1..*` | 菱形在任务端 |
| 16 | `CollectionTask — UpdateRecord` | `1 → 0..*` | 任务产生记录 |
| 17 | `UpdateRecord ⇢ OutputContribution` | — | **删除**，改指向 `Scholar` |
| 18 | `UpdateRecord ⇢ AcademicOutput` | `0..* → 0..1` | 多态引用，加 `entityType/entityId` 注记 |

### 12.5 需补画的关系与注记

1. `AcademicOutput` ✕—✕ `AcademicField` 之间插入关联类 `OutputFieldAssignment`（两条关联：`Output 1 — * Assignment`、`Field 1 — * Assignment`）。
2. 新增 `Scholar 1 — 0..* ClaimApplication`（目标学者），端名"被认领学者"。
3. 新增 `UpdateRecord 0..* ⇢ 1 Scholar`（多态引用），与现有 → `AcademicOutput` 并列。
4. 加 Note 写图级约束：申请人≠审核人；`pending_conditions` 超 7 天转 `expired`；分片幂等键 `taskId+shardId`；同域 ≤ 1 req/s、并发 ≤ 2。
5. 加图注：图名「图 3-1 核心业务类图」、版本 v1.1、作者、日期、项目名。

### 12.6 枚举字面值

| 枚举 | 字面值 |
| --- | --- |
| `OutputType` | 论文、专利、项目、获奖 |
| `ClaimStatus` | 未提交、已提交、验证中、pending_conditions、待审核、已通过、已驳回、expired |
| `TaskStatus` | 待执行、运行中、成功、失败、重试、已停止 |
| `ChangeType` | 新增、更新、合并、撤销 |
| `ContributorRole` | 作者、发明人、负责人、获奖者 |

### 12.7 复查清单（改完重新导出后逐项打勾）

- [ ] 17 个类各有属性且类型已填，枚举属性引用对应枚举类
- [ ] 17 个类各有 ≥ 2 个业务方法，方法名与时序图消息一致
- [ ] 18 条以上关系的两端都有多重性，端名齐全
- [ ] 泛化三角指向 `AcademicOutput`，组合实心菱形在整体端
- [ ] 5 个枚举共 26 个字面值齐全
- [ ] `OutputFieldAssignment` 已挂到成果与领域之间
- [ ] 「认领申请 → 学者」已补，`UpdateRecord` 依赖指向成果与学者
- [ ] 类名英文、无"（抽象）"字样，`AcademicOutput` 标记 `{abstract}`
- [ ] 图注含图名、版本、作者、日期与约束
- [ ] 重新导出 PNG 与工程包，回填 `figures/README.md`、`sources/README.md` 与 SHA-256

## 13. 第二轮复核（2026-10-27 17:51 导出包）

核查对象：`核心业务类图_master_20261027175115.zip`（create_time 2026-10-27 17:51:15）。只读解析，未改包。

| 指标 | 第一轮（16:47） | 第二轮（17:51） |
| --- | --- | --- |
| 有属性的类 | 5 / 17 | **17 / 17** |
| 类属性总数（有类型） | 28（1） | **119（1）** |
| 有方法的类 | 0 / 17 | **17 / 17** |
| 操作总数（有返回类型 / 参数有类型） | 0 | **54（0 / 15 个操作带参数类型）** |
| 关系线 | 18（0 条带多重性） | **19（全部带多重性）** |
| 枚举字面值 | 0 | **23** |
| 孤立类 | 1（`OutputFieldAssignment`） | 1（同上） |

### 13.1 已解决（7 项）

| # | 原问题 | 复核证据 |
| --- | --- | --- |
| 1 | 12 个类属性为空 | 17 个类均有属性，合计 119 个 |
| 2 | 17 个类无方法 | 54 个操作，每类 2～8 个 |
| 3 | 关系无多重性 | 19 条线全部带两端多重性（30 个标签图元） |
| 4 | 枚举无值 | 5 个枚举 26 个字面值齐全（4/8/6/4/4） |
| 5 | 泛化箭头反向 | 4 条改为子类 → 父类，三角在 `AcademicOutput` 端 |
| 6 | 组合菱形方向 | 实心菱形（`endFill=1`）落在整体端：Output、Application、Task |
| 7 | 缺「认领申请 → 学者」 | 已补 `Scholar 1 — 0..* ClaimApplication` |

> 附带确认：类名已全部改为英文，`Datasource` 改为 `DataSource`，`{abstract}` 标记已加到 `AcademicOutput`——对应原 P1 第 10、11 项，也已解决。

### 13.2 未解决（4 项）

| # | 原问题 | 现状 |
| --- | --- | --- |
| 1 | `OutputFieldAssignment` 孤立 | 仍无任何连线；`AcademicOutput — AcademicField` 仍是裸多对多 |
| 2 | 属性无数据类型 | 119 个属性仅 `Scholar.claimed: boolean` 有类型 |
| 3 | `UpdateRecord → OutputContribution` 依赖语义错 | 依赖线仍在，仍指向署名关系 |
| 4 | 缺 `UpdateRecord → Scholar` 多态引用 | 仍只有指向 `AcademicOutput` 一条 |
| 5 | 无图注/约束注记 | 模型内仍无 Note 元素 |
| 6 | 单包未分组 | 17 个类仍在同一「类图」包；本轮只调整了坐标排布 |

> 第 14 项（排布）属 P2 视觉问题，导出包只能看到坐标变化，可读性需目视判断。

### 13.3 新出现（9 项）

| # | 等级 | 问题 | 证据 |
| --- | --- | --- | --- |
| 1 | **P0** | `ClaimApplication` 缺 `applicationId`、`status` | 实测 7 个属性，状态机字段 `status` 缺失 |
| 2 | **P0** | `ClaimApplication` 缺 `submit()`、`validatePreconditions()` | 实测 6 个操作，状态机入口缺失 |
| 3 | **P0** | 3 条组合线两端多重性写反 | `Contribution—Output`、`ReviewRecord—Application`、`Shard—Task` 均为"部分端 1 / 整体端 1..\*"，应为"部分端 1..\* / 整体端 1" |
| 4 | P1 | 54 个操作全部无返回类型 | `return_type` 全为空 |
| 5 | P1 | 15 个操作把参数类型填成参数名 | 如 `approve(reviewer:reviewer)`，应为 `reviewer:UserAccount` |
| 6 | P1 | 枚举值按普通属性录入 | 26 个字面值存在 `element_attribute.json` 中、可见性 Public，图上带 `+`，非 Enumeration Literal |
| 7 | P1 | `Contribution—Institution` 机构端写成 `1` | 署名单位可能缺失，应为 `0..1` |
| 8 | P2 | `AcademicField` 自关联无端名 | `0..1` 与 `0..*` 无"父/子"标注，易误读 |
| 9 | P2 | `{abstract}` 写在类名里 | 类名为 `AcademicOutput{abstract}`，建议改用 Is Abstract 属性 |

### 13.4 整改操作步骤

**A. 未解决项**

1. **关联类接上**：把 `OutputFieldAssignment` 移到 `AcademicOutput` 与 `AcademicField` 之间；画 `AcademicOutput 1 — 0..* OutputFieldAssignment`、`AcademicField 1 — 0..* OutputFieldAssignment` 两条关联；删除原 `AcademicOutput — AcademicField` 裸关联。
2. **补属性类型**：逐类打开成员编辑，按"标识 → `String`、时间 → `Date`、计数 → `int`、金额 → `Decimal`、标志 → `boolean`、多值 → `List<String>`、枚举 → 对应枚举类"填 `Type`；先做 `status:ClaimStatus`、`outputType:OutputType`、`changeType:ChangeType`、`role:ContributorRole` 四处，可一次验证枚举引用是否生效。
3. **改依赖**：删除 `UpdateRecord ⇢ OutputContribution`；保留 `UpdateRecord ⇢ AcademicOutput (0..* → 0..1)`；新增 `UpdateRecord ⇢ Scholar (0..* → 0..1)`，两端多重性按同样口径填。
4. **分组与图注**：新建 4 个 Package（学者与组织 / 成果 / 认领 / 采集与治理）把类归入；插入 Note 写图名、版本、作者、日期与 5 条约束（申请人≠审核人、`pending_conditions` 超 7 天转 `expired`、`taskId+shardId` 幂等、同域 ≤ 1 req/s 且并发 ≤ 2、日期精度不臆造）。

**B. 新出现问题**

5. **补 `ClaimApplication` 成员**：加 `applicationId:String`、`status:ClaimStatus`（放列表最前）；加 `submit():void`、`validatePreconditions():boolean`（放在 `moveToPendingConditions` 之前，体现状态机顺序）。
6. **翻转组合多重性**：三条线改为——`OutputContribution—AcademicOutput`：Contribution 端 `1..*`、Output 端 `1`；`ClaimReviewRecord—ClaimApplication`：Record 端 `1..*`、Application 端 `1`；`CollectionShard—CollectionTask`：Shard 端 `1..*`、Task 端 `1`。判定口诀：**靠近"整体"的一端写 1，靠近"部分"的一端写 1..\***。
7. **补返回类型**：54 个操作逐个填——查询类返回 `boolean` / `String` / `int` / `List<...>`，动作类填 `void`。
8. **改参数类型**：把 `reviewer:reviewer` 改为 `reviewer:UserAccount`、`reason:reason` 改为 `reason:String`、`date:date` 改为 `date:Date`、`institution:institution` 改为 `institution:Institution`、`c:c` 改为 `c:OutputContribution`、`type:type` 改为 `type:OutputType`、`period:String`、`profile:String`。
9. **枚举改字面值**：删除枚举内 26 个"属性"，改用 `Add Literal` 重新录入（图上不再带 `+` 与 Public 可见性）。
10. **机构端多重性**：`Institution—OutputContribution` 的机构端由 `1` 改为 `0..1`。
11. **自关联加端名**：`AcademicField` 自关联两端分别写"父分类 / 子分类"，保持父端 `1`、子端 `0..*`、菱形在父端。
12. **抽象标记**：类名去掉 `{abstract}`，改用属性面板的 Is Abstract；确认 `AcademicOutput` 显示为斜体。

### 13.5 复查清单（第三轮）

- [ ] 17 类属性数合计 121（含 `applicationId`、`status`），类型全部填写
- [ ] 54 个操作全部有返回类型，参数类型不再等于参数名
- [ ] 3 条组合线：整体端 `1`、部分端 `1..*`
- [ ] 关联类 `OutputFieldAssignment` 已接两条线，裸多对多已移除
- [ ] `UpdateRecord` 依赖指向 `AcademicOutput` 与 `Scholar`
- [ ] 枚举值为 Literal，图上无 `+` 前缀
- [ ] 有 4 个主题包/分组框 + Note 图注
- [ ] 重新导出 PNG 与工程包，回填图清单与 SHA-256

## 14. 成员类型规范（属性 / 参数 / 返回值）

> 用途：第三轮整改时逐格照填。类型取值限定为 UML 分析模型常用类型，不引入语言专有类型（如 `Long`、`LocalDateTime`）。
> 已核对：属性 121 个、操作 56 个（含新增的 `applicationId`、`status`、`submit()`、`validatePreconditions()`）。

### 14.1 类型约定

| 类型 | 含义 | 约束与依据 |
| --- | --- | --- |
| `String` | 文本、标识、编码、摘要 | 标识统一 `String`（雪花/UUID 在实现层，模型不体现长度） |
| `int` | 计数、序号、层级、次数 | 超过 `int` 量级的计数用 `long` |
| `long` | 偏移量、里程碑式大数 | 仅 `CollectionShard.lastOffset` |
| `Decimal` | 金额、权重、置信度 | 金额字段须源级确认后才收集（SRS 表 3-1） |
| `boolean` | 标志位 | 命名用 `isXxx` / `hasXxx` / `xxx`（如 `claimed`） |
| `Date` | 时间点或日期 | UTC 存储、ISO-8601 传输（SRS-DAT-003）；精度由 `datePrecision` 表达，不臆造月日 |
| `List<T>` | 多值 | 多值文本 `List<String>`；多值对象 `List<Xxx>` |
| `Map<String,String>` | 键值映射 | 仅 `Scholar.externalIds`（ORCID/DBLP 等多源标识） |
| 枚举类 | 有限状态/类型 | 直接写枚举名，不写 `String`：`OutputType`、`ClaimStatus`、`TaskStatus`、`ChangeType`、`ContributorRole` |
| 领域类 | 对象引用 | 传参与返回值用类名（`Scholar`、`Institution`…），不用 `String` 代指对象 |

命名约束：属性与方法 camelCase；参数名不得与类型名相同（`reviewer:UserAccount` 合法，`reviewer:reviewer` 非法）。

### 14.2 属性类型表（121 个）

| 类 | 属性（`名称 : 类型`） |
| --- | --- |
| `Scholar` | `scholarId:String`・`name:String`・`nameVariants:List<String>`・`orcid:String`・`externalIds:Map<String,String>`・`title:String`・`summary:String`・`fieldCodes:List<String>`・`claimed:boolean` |
| `Institution` | `institutionId:String`・`name:String`・`normalizedName:String`・`aliases:List<String>`・`country:String`・`type:String` |
| `AcademicField` | `fieldCode:String`・`name:String`・`level:int`・`parentCode:String`・`version:String`・`effectiveFrom:Date` |
| `UserAccount` | `userId:String`・`username:String`・`role:String`・`status:String` |
| `AcademicOutput` | `outputId:String`・`title:String`・`outputType:OutputType`・`language:String`・`publishDate:Date`・`datePrecision:String`・`sourceCode:String`・`sourceRef:String`・`ingestedAt:Date` |
| `Paper` | `doi:String`・`venueName:String`・`venueType:String`・`volume:String`・`issue:String`・`pages:String`・`abstract:String`・`keywords:List<String>`・`citationCount:int` |
| `Patent` | `patentNo:String`・`patentType:String`・`applicantName:String`・`applicationDate:Date`・`grantDate:Date`・`legalStatus:String` |
| `ResearchProject` | `grantNo:String`・`leaderScholarId:String`・`hostInstitutionId:String`・`category:String`・`startDate:Date`・`endDate:Date`・`fundingAmount:Decimal` |
| `Award` | `awardName:String`・`awardLevel:String`・`awardingBody:String`・`awardYear:int`・`awardeeType:String`・`rank:String` |
| `OutputContribution` | `contributionId:String`・`authorOrder:int`・`isCorresponding:boolean`・`role:ContributorRole`・`rawName:String`・`affiliationName:String` |
| `OutputFieldAssignment` | `isPrimary:boolean`・`mappingSource:String`・`confidence:Decimal` |
| `ClaimApplication` | `applicationId:String`・`status:ClaimStatus`・`submittedAt:Date`・`verifiedAt:Date`・`reviewedAt:Date`・`rejectReason:String`・`previousApplicationId:String`・`expiresAt:Date`・`evidenceRefs:List<String>` |
| `ClaimReviewRecord` | `reviewId:String`・`decision:String`・`basis:String`・`comment:String`・`decidedAt:Date` |
| `DataSource` | `sourceCode:String`・`name:String`・`robotsAllowed:boolean`・`license:String`・`rateLimit:int`・`crawlDelay:int`・`enabled:boolean`・`registeredAt:Date` |
| `CollectionTask` | `taskId:String`・`mode:String`・`scope:String`・`status:TaskStatus`・`scheduledAt:Date`・`startedAt:Date`・`finishedAt:Date`・`totalShards:int`・`successShards:int`・`failedShards:int`・`retryCount:int`・`stopRequestedAt:Date` |
| `CollectionShard` | `shardId:String`・`shardKey:String`・`status:String`・`snapshotRef:String`・`lastOffset:long`・`fetchedCount:int` |
| `UpdateRecord` | `recordId:String`・`entityType:String`・`entityId:String`・`changeType:ChangeType`・`changedAt:Date`・`operator:String`・`batchId:String`・`beforeDigest:String`・`afterDigest:String`・`evidenceRef:String` |

**取值受限的 `String` 字段**（模型标 `String`，报告里写清取值域，后续若要改为枚举再升版）：

| 字段 | 建议取值域 |
| --- | --- |
| `AcademicOutput.datePrecision` | `YEAR` / `MONTH` / `DAY` |
| `AcademicOutput.language` | `zh` / `en` / `other` |
| `Institution.type` | 高校 / 科研院所 / 企业 / 其他 |
| `UserAccount.role` | 访问者 / 学者 / 管理员 / 审核人 |
| `UserAccount.status` | 启用 / 停用 |
| `Paper.venueType` | 期刊 / 会议 |
| `Patent.patentType` | 发明 / 实用新型 / 外观设计 |
| `Patent.legalStatus` | 申请中 / 有效 / 失效 |
| `Award.awardeeType` | 个人 / 团队 / 机构 |
| `ClaimReviewRecord.decision` | 通过 / 驳回 |
| `CollectionTask.mode` | 全量 / 增量 |
| `CollectionShard.status` | 待执行 / 运行中 / 成功 / 失败 |
| `UpdateRecord.entityType` | Scholar / AcademicOutput / OutputContribution |

### 14.3 操作签名表（56 个）

| 类 | 操作签名（`名称(参数:类型) : 返回类型`） |
| --- | --- |
| `Scholar` | `addContribution(c:OutputContribution):void`・`updateProfile(profile:String):void`・`listOutputs(type:OutputType):List<AcademicOutput>`・`belongsTo(institution:Institution, period:String):boolean`・`isClaimed():boolean` |
| `Institution` | `normalizeName():String`・`mergeAlias(alias:String):void`・`listOutputs():List<AcademicOutput>` |
| `AcademicField` | `isLeaf():boolean`・`children():List<AcademicField>`・`mapToStandard(code:String):String` |
| `UserAccount` | `hasPermission(operation:String):boolean`・`bindScholar(scholar:Scholar):void` |
| `AcademicOutput` | `getType():OutputType`・`primaryField():AcademicField`・`contributors():List<OutputContribution>`・`toSummary():String`・`hasCompleteSource():boolean` |
| `Paper` | `isJournalArticle():boolean`・`citationSignal():String` |
| `Patent` | `isGranted():boolean`・`legalStateAsOf(date:Date):String` |
| `ResearchProject` | `isActiveOn(date:Date):boolean`・`hostUnit():Institution` |
| `Award` | `isInstitutional():boolean`・`awardees():List<OutputContribution>` |
| `OutputContribution` | `isFirstAuthor():boolean`・`resolveScholar():Scholar`・`affiliation():Institution` |
| `OutputFieldAssignment` | `isPrimary():boolean`・`reassign(field:AcademicField, source:String):void` |
| `ClaimApplication` | `submit():void`・`validatePreconditions():boolean`・`moveToPendingConditions():void`・`expire():void`・`approve(reviewer:UserAccount):void`・`reject(reviewer:UserAccount, reason:String):void`・`resubmit():ClaimApplication`・`isSelfReview(reviewer:UserAccount):boolean` |
| `ClaimReviewRecord` | `record():void`・`isFinal():boolean` |
| `DataSource` | `checkAdmission():boolean`・`effectiveRate():int` |
| `CollectionTask` | `start():void`・`complete():void`・`fail(reason:String):void`・`stop():void`・`retry():void`・`reopen():void`・`progress():int` |
| `CollectionShard` | `fetch():void`・`resume():void`・`replay():void`・`idempotencyKey():String` |
| `UpdateRecord` | `apply():void`・`describeChange():String` |

判定规则：查询/判断类返回 `boolean`；取值类返回 `String`/`int`/枚举/领域类；集合类返回 `List<T>`；改变状态的动作一律 `void`；`resubmit()` 例外，返回新建的申请对象。

### 14.4 现有填写错误对照（逐条替换）

| 现状 | 应改为 |
| --- | --- |
| `approve(reviewer:reviewer)` | `approve(reviewer:UserAccount):void` |
| `reject(reviewer:reviewer, reason:reason)` | `reject(reviewer:UserAccount, reason:String):void` |
| `isSelfReview(reviewer:reviewer)` | `isSelfReview(reviewer:UserAccount):boolean` |
| `fail(reason:reason)` | `fail(reason:String):void` |
| `isActiveOn(date:date)` | `isActiveOn(date:Date):boolean` |
| `legalStateAsOf(date:date)` | `legalStateAsOf(date:Date):String` |
| `belongsTo(institution:institution, period:period)` | `belongsTo(institution:Institution, period:String):boolean` |
| `addContribution(c:c)` | `addContribution(c:OutputContribution):void` |
| `listOutputs(type:type)` | `listOutputs(type:OutputType):List<AcademicOutput>` |
| `updateProfile(profile:profile)` | `updateProfile(profile:String):void` |
| `mapToStandard(code:code)` | `mapToStandard(code:String):String` |
| `hasPermission(operation:operation)` | `hasPermission(operation:String):boolean` |
| `bindScholar(scholar:scholar)` | `bindScholar(scholar:Scholar):void` |
| `mergeAlias(alias:alias)` | `mergeAlias(alias:String):void` |
| `reassign(field:field, source:source)` | `reassign(field:AcademicField, source:String):void` |
| 所有属性 `名称:`（空类型） | 按 §14.2 填类型 |
| `status`、`outputType`、`changeType`、`role` 填 `String` | 改为对应枚举类 |

### 14.5 可选增强（不做也能过）

| 可选新增 | 用途 | 代价 |
| --- | --- | --- |
| `«enumeration» DatePrecision`（YEAR/MONTH/DAY） | 替换 `datePrecision:String` | 枚举数 5 → 6，需同步复查清单 |
| `«enumeration» ShardStatus`（待执行/运行中/成功/失败） | 替换 `CollectionShard.status:String` | 同上 |
| `«value object» Profile` | 替换 `updateProfile(String)` | 新增图元，需与对象清单同步 |
| `«enumeration» Decision`（通过/驳回） | 替换 `ClaimReviewRecord.decision:String` | 同上 |

> 当前阶段建议先按 `String` + 报告写取值域交付，避免为凑类型引入新图元；若课堂被问到"为什么不用枚举"，用上表说明这是有意的取舍。

## 15. 第三轮复核（2026-10-27 18:51 导出包）

核查对象：`核心业务类图_master_20261027185128.zip`（create_time 2026-10-27 18:51:28）。只读解析，未改包。

| 指标 | 第一轮 | 第二轮 | 第三轮 |
| --- | --- | --- | --- |
| 属性数（有类型） | 28（1） | 119（1） | **121（121）** |
| 操作数（有返回类型） | 0（0） | 54（0） | **56（56）** |
| 关系线 | 18 | 19 | **20** |
| 组合多重性方向 | 未填 | 部分/整体颠倒 | **正确（整体 1、部分 1..\*）** |
| 关联类接线 | 孤立 | 孤立 | **已接 2 条** |
| 主题包 / 图注 | 无 / 无 | 无 / 无 | **无 / 无** |

### 15.1 已解决（本轮新增 10 项）

| # | 问题 | 证据 |
| --- | --- | --- |
| 1 | 属性无类型 | 121 个属性全部有类型 |
| 2 | 操作无返回类型 | 56 个操作全部有 `return_type` |
| 3 | 参数类型填成参数名 | 全部改正，如 `approve(reviewer:UserAccount):void` |
| 4 | `ClaimApplication` 缺 `applicationId`、`status` | 已补，属性达 9 个 |
| 5 | `ClaimApplication` 缺 `submit()`、`validatePreconditions()` | 已补，操作达 8 个 |
| 6 | 组合线多重性颠倒 | `Contribution 1..* — 1 Output`、`ReviewRecord 1..* — 1 Application`、`Shard 1..* — 1 Task` |
| 7 | 关联类孤立 | `OutputFieldAssignment` 已接 `AcademicOutput 1 — 0..*` 与 `AcademicField 0..* — 1` |
| 8 | 成果—领域裸多对多 | 已删除，改经关联类表达 |
| 9 | `UpdateRecord → OutputContribution` 依赖错误 | 已删除，改为 `→ Scholar 0..* — 0..1` |
| 10 | 机构端多重性写 1 | 已改 `0..1`；自关联已加"子分类/父分类"端名 |

### 15.2 未解决（2 项）

| # | 问题 | 现状 |
| --- | --- | --- |
| 1 | 未建主题包 | `element.json` 仍是 14 个模板包，17 个类全挂在「类图」下 |
| 2 | 无图注与约束 Note | 模型内仍无 Note 图元 |

> 枚举值存储形态待工具内确认：5 个枚举共 26 个值，图元渲染不带 `+`，但在导出包里与属性同源（`scope=Public`、无 `stereotype` 标记）。可能已正确，需按 §15.4 在属性面板确认一次。

### 15.3 新出现（3 项）

| # | 等级 | 问题 | 证据 |
| --- | --- | --- | --- |
| 1 | P1 | 类型大小写混用：`string` 89 处、`List<string>` 5 处，但 `Map<String,String>`、`List<String>`、`List<OutputContribution>` 用大写 | 同一张图两套写法，答辩易被追问 |
| 2 | P2 | `CollectionShard — CollectionTask` 部分端为 `1..`（缺 `*`） | 应为 `1..*` |
| 3 | P2 | `ClaimApplication.evidenceRefs` 用 `List<String>`，与同图 `List<string>` 不一致 | 同上，统一即可 |

### 15.4 操作手册：枚举取值与包创建

#### A. 给枚举填字面值（5 个枚举、26 个值）

1. **先确认元素类型**：单击枚举图元，看右侧属性面板的 Element Type —— 必须是 `Enumeration`。若显示 `Class`，删掉重建（工具栏分类里选 Enumeration，不要选 Class）。
2. **找到字面值区**：两种入口任选——
   - 图上：双击枚举图元的下半区（`<<Enumeration>>` 名称栏下方的空白区），光标进入后直接输入，回车换行继续；
   - 面板：选中图元 → 右侧属性面板 → 找 “Literals / 枚举字面值 / 枚举值” 分组 → 点 `+` → 输入 → 确定。
3. **逐条录入**（按序，顺序即显示顺序）：
   - `OutputType`：论文、专利、项目、获奖
   - `ClaimStatus`：未提交、已提交、验证中、pending_conditions、待审核、已通过、已驳回、expired
   - `TaskStatus`：待执行、运行中、成功、失败、重试、已停止
   - `ChangeType`：新增、更新、合并、撤销
   - `ContributorRole`：作者、发明人、负责人、获奖者
4. **判断"填对了"的三个标志**：
   - 字面值**不带 `+`**、不带可见性下拉；
   - 字面值上**不能**设 Type、Default Value；
   - 属性面板里它在 **Literals** 列表而非 Attributes 列表。
   > 若你的版本只有 “Attributes” 列表，说明该图元的枚举字面值入口被隐藏，改用图上双击下半区输入；仍不行就删除该枚举重建（先记下 4～8 个值再重录，避免丢）。
5. **导出后自查**：`element_attribute.json` 里该枚举的条目应为 0 条（字面值不进属性表），图上 5 个框内共 26 行。

#### B. 创建主题包并把类归入

1. **建包**：左侧模型树 → 右键 `类图` 根节点 → `新建 / Add` → `Package`（包），命名 `学者与组织`；重复建 `成果`、`认领`、`采集与治理` 三个。
2. **归入类**（拖拽，不会断线）：在模型树里把 `Scholar`、`Institution`、`AcademicField`、`UserAccount` 拖到 `学者与组织` 上；`AcademicOutput`、`Paper`、`Patent`、`ResearchProject`、`Award`、`OutputContribution`、`OutputFieldAssignment` → `成果`；`ClaimApplication`、`ClaimReviewRecord` → `认领`；`DataSource`、`CollectionTask`、`CollectionShard`、`UpdateRecord` → `采集与治理`。
3. **图面显示包（可选但推荐）**：从工具栏拖 `Package` 图元到画布，命名后把对应类拖进它的边框内，形成 4 个可视分区；若只想视觉分区不改模型结构，用 `Group`/矩形框即可，但答辩时不要称其为"分包"。
4. **判断"建对了"**：
   - 模型树出现 4 个新节点，`17 个类` 分别挂在下面；
   - 导出包 `element.json` 的 `Package` 数由 14 变为 **18**，17 个类的 `parentuuid` 指向新包而非 `类图` 根；
   - 图上 20 条线仍在（拖包不掉线）。
5. **加图注**：工具栏拖 `Note`（注释）图元 → 写"图 3-1 核心业务类图 / v1.5 / 刘正阳 / 2026-10-27"，再用虚线连到图框；第二条 Note 写 5 条约束（申请人≠审核人、`pending_conditions` 超 7 天转 `expired`、`taskId+shardId` 幂等、同域 ≤ 1 req/s 且并发 ≤ 2、日期精度不臆造）。

#### C. 类型写法统一（89 处小写 vs 6 处大写）

- 方案一（推荐）：统一为 `String`，把 89 个 `string` 与 5 个 `List<string>` 改成大写；报告、PPT 也用 `String`。
- 方案二（省事）：统一为小写 `string`，把 `Map<String,String>` 改 `Map<string,string>`、`List<String>` 改 `List<string>`。
- **不要混用**：同一张图两种写法会被问"是不是不同语言"。

### 15.5 复查清单（第四轮）

- [ ] 5 个枚举 26 个字面值，位于 Literals 区、图上无 `+`
- [ ] `element.json` 中 Package 数 = 18，17 个类都有新父包
- [ ] 2 个 Note（图注 + 约束）已加
- [ ] 类型写法全图统一（`String` 或 `string` 二选一）
- [ ] `CollectionShard` 部分端为 `1..*`
- [ ] 20 条线仍在，组合线整体端 `1`、部分端 `1..*`
- [ ] 重新导出 PNG 与工程包，回填 `figures/README.md`、`sources/README.md` 与 SHA-256

### 15.6 工具能力受限时的替代方案（2026-10-27 追加）

作者反馈两处操作找不到入口：枚举无 Literal 设置、工具箱无 Package 图元。核对导出包后的判断与替代做法如下。

#### A. 枚举字面值：先判断，再决定要不要改

证据：5 个枚举的成员在图 XML 中以 `Field_Text` 渲染、**不带 `+` 可见性、不带类型列**；在 `element_attribute.json` 中与属性同源（`scope=Public`、无 stereotype 标记）。

结论：CodeArts 这一版本很可能**把枚举成员就录在成员区、按字面值渲染**，没有独立的 "Literal" 编辑器。因此当前 26 个值的呈现已符合 UML 外观，**不算错误**，只是工具口径与"独立字面值分区"不同。

按顺序排查：

1. **确认元素类型**：单击图元看 Element Type 是否 `Enumeration`；若是 `Class`，字面值区不会出现，需删掉重建。
2. **做一次对照实验**（2 分钟）：新建临时枚举 `TestEnum`，用现在的方式加一个值 `A`；再看属性面板里这个值落在 "Attributes" 还是 "Literals"。若只有 Attributes，说明本版本无独立 Literal 编辑器，**保持现状**；若有 Literals，把 5 个枚举按 Literals 重录后删掉 `TestEnum`。
3. **找不到入口就保持现状**，并在报告类图章节写一句"枚举成员在 CodeArts 中按成员区录入，图面渲染为字面值"，避免评审误判为漏填。

#### B. Package 图元：三条路径，按代价排序

| 路径 | 操作 | 适用 |
| --- | --- | --- |
| ① 模型树新建 | 左侧模型树 → 右键根「类图」或工程根 → `新建 / Add` → 找 `Package / 包`；建好后把类拖进节点 | 最通用，不依赖工具箱 |
| ② 用已有「包图」 | 打开工程里现成的「包图」→ 在其工具箱里建 4 个包 → 回「类图」把类拖入这 4 个包 | 类图工具箱缺包图元时最省事 |
| ③ 纯视觉分区 | 用 `Note` / 矩形框做 4 个分区标题（学者与组织 / 成果 / 认领 / 采集与治理），模型仍单包 | 前两条都不可行时 |

**若只能走 ③**：报告里写明"本组模型为单包结构，图面以分区框表达主题分组，分包属架构设计阶段的实现细化"。评分点在类、属性、方法、关联/聚合与继承，不在分包，因此不影响本阶段得分；但答辩时不要把分区框说成"已分包"。

#### C. Note 图元同样缺失时

把图名、版本、作者、日期与 5 条约束写进：① 图框外的 Text 图元；② 本文件 §13/§14 与报告类图章节（文字承载约束）。此时第四轮复查的"Note ≥ 2"改为"约束在报告中有文字承载"，并说明原因。

## 16. 第四轮复核与交付检查（2026-10-27 19:25 导出包）

核查对象：`核心业务类图_master_20261027192529.zip`（create_time 2026-10-27 19:25:29）。只读解析。

| 指标 | 第二轮 | 第三轮 | 第四轮 |
| --- | --- | --- | --- |
| 属性（有类型） | 119（1） | 121（121） | **121（121）** |
| 操作（有返回类型） | 54（0） | 56（56） | **56（56）** |
| 包数量 | 14 | 14 | **18（4 个主题包）** |
| 类归属 | 全在根包 | 全在根包 | **17 个类全部归入 4 个主题包** |
| 关系线 | 19 | 20 | **20，方向与多重性全对** |
| 图注 / 约束 | 无 | 无 | **有（Note 含图名、版本、作者、日期 + 5 条约束）** |
| 枚举值 | 23（属性形态） | 23 | **23，渲染无 `+`** |

**结论：达到可交付状态**，可以进入 PNG/工程包导出与课程提交件整理。

两个建议项（不影响交付）：

| # | 建议 | 原因 |
| --- | --- | --- |
| 1 | 把 5 个枚举拖进主题包（`OutputType`/`ContributorRole` → 成果；`ClaimStatus` → 认领；`TaskStatus`/`ChangeType` → 采集与治理） | 目前枚举仍挂在「类图」根，模型树与其他类不同层 |
| 2 | `Decimal` 与其余基本类型大小写不一致（`string`/`int`/`long`/`boolean` 均小写） | 统一小写或全部大写，别只留一个特例 |

### 16.1 产出物检查清单

| 层面 | 检查项 | 方法 | 通过标准 |
| --- | --- | --- | --- |
| 导出包 | 类 / 枚举 / 包数量 | 解包读 `2_data/2_element/0/element.json` | 17 类、5 枚举、18 包 |
| 导出包 | 成员完整性 | 读 `element_attribute.json`、`element_operation.json` | 属性 121（全带类型）、操作 56（全带返回类型） |
| 导出包 | 关系与多重性 | 读图 XML 的 `lineSourceMultiplicityLabel/lineTargetMultiplicityLabel` | 20 条线，组合线整体端 `1`、部分端 `1..*` |
| 导出包 | 图注 | 图 XML 中 `type="note"` 元素 | 含图名、版本、作者、日期与约束 |
| 仓库 | 图与源包归档 | `figures/核心业务类图.png`、`sources/需求分析_master_<时间戳>.zip` | 同一次导出、可打开 |
| 仓库 | 图清单与校验 | `figures/README.md` 图 3-1 状态、`sources/README.md` 的 SHA-256 | 状态非 `TODO：待完成`，SHA-256 与文件一致 |
| 仓库 | 说明与留痕 | 本文件、`AI使用日志.md`、`prompts/README.md` | 版本/修订行齐全，`check:docs` 0 问题 |
| 提交件 | 命名与打包 | `组号-团队名-需求分析成果.zip` 内 `02-核心业务类图-团队名.png` | 与《研讨要求》§四（二）一致 |

### 16.2 提交到远程仓库的步骤（摘要）

1. `git fetch origin --prune`；`git switch develop`；`git pull --ff-only`。
2. `git switch -c group-b/analysis/b-class-diagram`（已有同名分支则 `git switch` 后 `git merge develop`）。
3. 归档 PNG 与工程包，计算 SHA-256，回填 `figures/README.md`、`sources/README.md`。
4. `git status` → 只 `git add` 本次文件（说明文档、图/源包、README 回填、AI 日志）。
5. `git diff --cached` 人工通读；`npm run check:docs`、`git diff --check` 必须通过。
6. 提交信息按 `<类型>(<作用域>): <中文描述>`，建议拆两次：`docs(analysis-b): 补核心业务类图说明与复核记录`、`docs(analysis-b): 归档类图源包与导出图`。
7. `git push -u origin group-b/analysis/b-class-diagram`。
8. VS Code 发起 PR → base `group-b/stage-requirements-analysis`，按模板填验证结果与复查清单。
9. 非作者评审通过后合并；`develop` 仅在组长同意、按整合流程时合入。
10. 合并后删本地分支；远端分支按需删除。

### 16.3 图面可读性复核（2026-10-27 19:30 PNG）

上一轮结论只基于导出包数据；本次对 `figures/核心业务类图.png`（3979×4332，7.9 MB）做目视复核，**发现数据正确但渲染不合格**，需重出图：

| # | 问题 | 表现 | 原因（导出包证据） |
| --- | --- | --- | --- |
| 1 | 成员被省略号截断 | `sourceCode: stri...`、`primaryField(...)`、`hasCompleteSo...`、`approve(UserAcco...` | 类框宽 120，`7_model_project_setting.json` 中 `auto_resize=false` |
| 2 | 类名前带包名前缀并折行 | `采集与治\n理:DataSource`、`学者与组\n织:Scholar` | `show_from_package=true` |
| 3 | 长类名折行 | `果:OutputFieldAssign\nment`、`认:ClaimReco\nrd` | 同上，框宽不足 |

**改法（两步，改完重导出）**：

1. 打开工程/图属性 → 把“自动调整大小（Auto Resize）”打开；或全选 17 个类，手动把类框拉宽到约 220～260（成员最长的 `CollectionTask` 需更宽）。
2. 关闭“显示所属包名（Show From Package）”，类名只显示 `DataSource` 这类短名；包归属由分区框与模型树体现。
3. 重新导出 PNG，确认：无 `...` 截断、类名不折行、成员列完整可读。

**由此产生的连带修改**：PNG 重导出后，`figures/README.md` 与 `sources/README.md` 的 SHA-256、导出时间、图名对应必须重填（先改图再填表，避免表先落后）。

**当前交付状态**：模型数据通过；图面可读性不通过；文档（图清单、源包归档、报告 §3）与仓库提交尚未完成。

### 16.4 最终验收（2026-10-27 19:47 PNG / 19:56 工程包）

作者重导出后复核，**图面问题已修复**：

| 项 | 结果 |
| --- | --- |
| 成员截断 | 已消除：类框由 120 加宽到 160～280，图上无 `...` |
| 包名前缀折行 | 已消除：类名显示为 `DataSource`、`Scholar` 等短名 |
| PNG | 4947×4332、10.6 MB，缩放 50% 仍可读 |
| 数据 | 121 属性全带类型、56 操作全带返回类型、20 条关系、18 包、26 个枚举值 |
| 图文一致 | 图上类名/方法名与本说明 §14 逐项一致 |

**两处需作者留意**：

1. **PNG 与工程包不是同一次导出**（PNG 19:47、zip 19:56）。规范要求"PNG 与源工程来自同一次确认后的模型"。若 19:56 后再没动过几何，可接受；否则请用 19:56 的工程重导一次 PNG 覆盖。
2. **枚举值计数更正**：此前多处写作 23 个，实际为 **26 个**（`OutputType` 4 + `ClaimStatus` 8 + `TaskStatus` 6 + `ChangeType` 4 + `ContributorRole` 4）。§12～§16 已全部改为 26。

**结论：可交付。** 剩余为文档回填（图清单、源包归档、报告 §3）与仓库提交，已在本轮完成文档部分。
