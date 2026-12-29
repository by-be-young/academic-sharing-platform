# B组数据库字段对接记录

> 2026-11-16；编制：邹恒洲（AI辅助）；状态：技术映射草案，已在接口说明书 v1.5 整稿复核（吴昌骏，2026-11-30）。
> 输入：吴文轩提供的《字段字典》v0.1（11月15日，已评审）。本次已抓取远端，未发现其所述数据库设计分支；实际DDL/DBML当前未核验。字段字典不是已执行的数据库迁移。

## 1. 本轮落入契约的字段

字段唯一来源为[共享Schema](../../../../../../contracts/schemas/api-common.schema.json)。本表只记录来源映射，不另定义接口约束。

| 来源 | API映射 | 处理 |
| --- | --- | --- |
| 主键BIGINT、UTC时间 | 字符串ID、ISO-8601时间 | 不把雪花ID转成JavaScript Number；客户端不解析ID |
| out_output.doi / language | OutputDetail.doi / language | 可空，不假定每种成果都有DOI |
| publish_date + date_precision | publishDate + datePrecision | day/month/year分别传完整日期、年月、年份；unknown传null，不泄漏补齐的月日 |
| out_paper | PaperDetails | venue、volume、issue、pages、citationSource；abstract与citationCount继续使用公共字段 |
| out_patent | PatentDetails | patentNo、applicant、filingDate、grantDate、legalStatus |
| out_project | ProjectDetails | projectNo、leaderName、institution、category、startDate、endDate；金额是否采集未定，不纳入 |
| out_award | AwardDetails | awardName、awardLevel、awardingBody、awardYear、institution；机构奖允许authors为空 |
| out_output_author | Author.authorOrder / role / affiliationRaw | 新增可选字段；未知顺序为null，不凭数组位置编造；多署名机构仍需核验存储支持 |
| sch_scholar | Scholar.orcid / nameOriginal / title / homepage | 新增可选可空字段；nameOriginal是来源原文姓名，不能冒充英文名 |
| out_source_ref与col_source | sources[].sourceCode / sourceUrl / fetchedAt / isMock | sourceCode取source_key，时间取collected_at；不输出snapshot_ref或OBS键 |

GET /outputs/{id}改用OutputDetail，details随type选择四类结构；列表继续使用Output摘要，避免把详情字段变成所有搜索结果的必填项。详情可空字段用null，禁止为了凑齐字段捏造值。sourceUrls保留兼容，须与sources中公开URL保持一致。日期与year应来自同一原始精度；跨字段来源一致性还需实际实现验证。

## 2. 仍需吴文轩提供或确认

| 事项 | 已有信息 | 最小补充内容 |
| --- | --- | --- |
| DDL/模型 | 字段字典已收到 | 提交sql/V1__init_schema.sql与model/asp-schema.dbml实际文件及分支；核对可空、唯一键和约束 |
| JSON形状 | keywords、inventors均为JSON | 各给一个真实结构示例，明确字符串数组还是对象数组；本轮未猜结构 |
| 多机构署名 | 当前一条作者关系仅一个institution_id | 说明如何保存同一作者在同一成果中的多个署名机构；不能用当前主机构替换 |
| 任务进度与轮次 | progress_total为非空0；retry_count已有 | 区分未知总量与已知0，支持执行轮次及动作留痕；回执相关字段等待共同决定，不按草案直接改DDL |
| 材料元数据 | material_refs目前只存OBS键 | 支持evidenceId到私有对象的映射、所有者、大小、类型、上传/清理时间；表或其他持久化结构由数据库负责人设计 |
| 幂等持久化 | 当前单列全局唯一key | 支持主体+操作+key、请求指纹、处理状态、原响应及TTL；与业务事实事务一致，不只靠唯一键防重 |
| 统计快照 | 当前唯一键无口径版本 | 提供snapshotId、口径版本、数据时点的保存与稳定分页方式，旧快照不能被新口径覆盖 |

来源部分日期列仅声明DATE，精度不足时的存储仍需确认；本轮不允许返回编造的完整日期。没有执行DDL、数据库迁移或实际服务联调。

## 3. 可验证边界

- 年精度不得传入数据库占位日期，如2024-01-01；未知日期必须为null。
- paper不得带PatentDetails；四类详情缺失信息用null，不改变成果类型。
- 来源结构拒绝私有snapshotRef；机构获奖允许没有学者作者。
- 本轮提供四类HTTP成功示例及日期、类型错配、私有字段泄漏检查；不等于数据库已实现或人工审核通过。

## 存储反馈接续

已收到吴文轩11月16日回复：五项缺口均获承认，提出三张从属表与两张既有表调整，但明确未改DDL/模型。四问及修正约束已形成[可转交答复](B组-存储反馈答复.md)。状态由“等待方案”更新为“方案已收到、等待实际DDL”；材料claim_id可空、幂等主体隔离、40902/40906、不可变快照、全部机构去重仍须落入结构。JSON样例与实际DDL当前未收到。


本轮审核（2026-11-17）：审核人吕海齐（指定）；授权设计归档合并，验证及剩余事项见 TASK-component-b-review-001；区别于实施验收。
