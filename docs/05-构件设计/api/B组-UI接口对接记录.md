# B组UI接口对接记录

> 输入：刘正阳《UI设计-接口对接答复》（文内日期2026-11-14，2026-11-16收到，状态为草稿）。本次仅收到仓库外答复，未核验其所述11份页面原文、分支是否已推送或实现状态。现有字段以[共享Schema](../../../contracts/schemas/api-common.schema.json)和5份服务JSON为准。

| 版本 | 日期 | 编制人／审核 | 说明 |
| --- | --- | --- | --- |
| v0.1 | 2026-11-16 | 邹恒洲（AI辅助）／TODO:待集中复核 | 对接UI答复，区分已有契约、缺失设计和新增业务决定 |

## 1. 可直接答复UI的内容

| UI问题或原字段 | 当前契约／明确答复 |
| --- | --- |
| 成果类型 | type=paper/patent/project/award；中文分别为论文/专利/项目/获奖；不是待定枚举 |
| 机构名称 | Scholar.institutions与Author.institutions均为{id,name}数组；不能把成果作者署名机构与学者当前机构互换 |
| 认领状态 | Scholar.claimed、Author.claimed已有；表示认领，不额外承诺另一个“学术身份已验证”状态 |
| publish_year、citation_count、output_type | 映射year、citationCount、type；对外camelCase，不能直接把ES或数据库字段名作为HTTP字段 |
| fields[].code | 当前为fields[].id及name；领域代码需由数据映射确保对应，不能默认数据库ID就是学科代码 |
| inst查询参数 | HTTP使用institutionId；UI若保留inst页面URL键，在请求适配层明确转换，不新增同义后端参数 |
| total、cursor | 成果列表在data.pagination.total与nextCursor；分面为data.facets。不得把响应nextCursor误作当前page |
| 深分页阈值 | 页码窗口最多10000条，超过使用cursor；page/cursor互斥。PIT每次保活2分钟、应用游标15分钟，过期重新查询 |
| 排序和筛选变化 | 成果检索三模式relevance/citations/recency；变化后清除旧cursor并重置分页，不能沿用旧快照游标 |
| 驳回重提 | previousApplicationId；不再用previous_application_id。新申请需新幂等键 |
| 幂等键 | 同一次未改变载荷的重试复用；改变表单载荷后生成新键，否则40902。同请求处理中40906并遵守Retry-After；不能整个表单会话无条件复用一个键 |
| 审核和任务动作 | 必填version；审核冲突重新读取；任务仅stop/reopen，没有人工retry按钮，自动重试由调度器处理 |
| 材料数量与大小 | evidenceIds必填数组但允许空，材料不足进入pending_conditions，不能推定“至少一件才允许提交”；单件5000000字节、合计20000000字节，技术超限413、格式415 |
| 统计口径与同分 | STAT-001已存在，当前v0.8；同分同名次、后续名次按并列占用顺延，不能再写“统计SPEC待建立” |
| 缺失与局部失败 | 读取stats.meta.state/noData/stale和真实时点；HTTP200也可能含板块unavailable或统计failed，不只靠HTTP/code判断页面成功 |

## 2. 优先答复：聚合接口可以局部降级

当前GET /scholars/{id}返回基础scholar和首屏outputs，输出板块有panelStatus.outputs（ready/unavailable/stale、dataAsOf、message）。基础门户成功、成果依赖失败时，可返回200、outputs=null及unavailable；前端保留基本信息、仅展示成果区错误。聚合不等于任一依赖失败必然整页失败。

成果重试和翻页可以使用GET /scholars/{id}/outputs；网络使用GET /stats/network/{scholarId}，由各请求独立表示错误。这支持现有板块局部恢复，但不是五板块全部就绪。

| 门户板块 | 当前覆盖／缺口 |
| --- | --- |
| 基础信息 | name、institutions、fields、claimed、biography已有；ORCID/英文名/职称待字段映射 |
| 指标卡 | 平台stats/overview不能当学者个人指标；当前无scholarId范围总览及完整个人指标，需补设计 |
| 成果 | 已有type筛选与独立分页；当前type页的pagination.total可作该类型总数，不能用当前页items.length冒充；四类型全部计数需额外聚合设计 |
| 合作网络 | 学者网络端点已有；入口计数、孤立标记与中心度详细字段未全覆盖；图超500节点/5000边422，不静默截断 |
| 完善度提示 | 尚无独立端点，缺失/未关联/无来源提示与访问范围待设计，不能伪造“无缺失” |

基础门户本身不存在404、不可用503，依共同规则处理。UI“基本信息失败也无条件保留其他四板块”不是当前聚合契约保证：已独立成功的请求可分别展示，但每个端点必须完成对象可见性校验；404、无权限或可见性变化时不能继续展示旧缓存。不得把来源的该矩阵直接当作新权限规则。

## 3. 已识别的字段和操作缺口

| 页面 | 已覆盖 | 仍缺设计或数据输入 |
| --- | --- | --- |
| 成果检索/详情 | id/title/type/year/authors/fields/citationCount/abstract/sourceUrls | venue、keywords、DOI、日期精度、作者顺序、结构化sourceCode/sourceUrl/fetchedAt及四类型扩展；URL列表不等于完整来源追溯 |
| 学者检索 | id/name/机构领域/claimed | outputCount、citationSum与outputs/citations/name排序；当前接口未定义这些排序，不按UI草案直接增加已批准口径 |
| 认领申请 | scholarId/evidenceIds/previousApplicationId、幂等、可信身份 | 姓名/邮箱/机构/ORCID/说明及勾选成果尚未定义为提交字段；不能擅自加为必填，操作者身份不接受客户端指定 |
| 认领审核 | claim、材料引用、reviewHistory、previousRejectionReason、审核checks/version | 申请人可展示的脱敏资料、勾选成果和受控材料预览操作；不能把私有OBS地址当预览链接 |
| 采集管理 | 状态、结果、progress/failure、attempt/retryCount、operation/version | startedAt/finishedAt、有效重试上限、完整分片日志接口；继续与刘凯文对齐，不因有失败摘要就算全部日志完成 |
| 统计 | 总览三类总数及byType、排行entity.name/rank/value、网络节点边、历史趋势 | 收录来源数不是fieldCount；排行citationSum/trend、中心度/预测等需明确指标与字段，不能造默认值 |
| 治理/审计 | 已在扩展范围登记 | 队列、详情、影响预览/失效版本、执行及只读审计契约仍需设计；不把UI有页面当接口已具备 |

## 4. 剩余需要对接的内容

- 刘正阳：v2.1已接受聚合局部降级，并纠正noData和板块状态路径；这些答复已闭环。继续同步正式页面文档、核对实际契约版本，无需重写整份答复。
- 刘正阳、邹恒洲及检索负责人：多选筛选的参数编码、同组OR/跨组AND，以及学者排序三模式仍需明确；当前单值参数不能假装支持多选。
- 吕海齐协调认领负责人：申请表的额外身份资料来源、最小必填集、勾选成果数量和材料说明；已明确的材料不足流程不重新决策。
- 吴文轩：字段字典已收到且基础映射已落入本地契约；继续提供DDL/模型、JSON字段结构与存储缺口支持，详见数据库对接记录。
- 刘凯文：个人指标、中心度、预测/质量提示及之前采集回执/计数缺口。

2026-11-16另讨论的四项（分片事件、seq、includeSkipped、必收字段维护人）目前仍是建议，用户尚未明确采用，不自动关闭。

首次对接仅更新说明；以下为收到增量答复和字段字典后的当前进展，未提交推送。

## 5. 最新增量答复与契约接续

已收到刘正阳《B组UI接口对接-答复与字段更新》v2.1（本地文件名带“(1)”）。类型、机构名、认领标记、分页阈值、材料限制、停止/重开及门户局部失败方案已获对方接受，不再重复索要这些答复。正式11份UI文档和页面实现尚未核验。

- 共享Schema和五服务JSON已在远端group-b/component/api-design-progress-20261115的46f1ef7存在；该提交STAT为v0.7。本地后续共同规则接续为v0.8及新增详情字段，尚未发布；不能称这些新修改已在远端。
- 统计HTTP响应读取data.meta.state/noData/stale；noData表示计算成功但范围内无数据，只有not_generated才提示“尚未生成”。先处理HTTP/业务错误，再处理成功响应中的板块状态。
- 门户成果状态为data.panelStatus.outputs.state；outputs是含state/dataAsOf/message的对象，不直接等于字符串unavailable。
- 幂等键按一次逻辑操作生成并保留；载荷指纹用于判断能否复用，不能简单用载荷哈希让不同操作共用一个键。
- 多选需求已明确；编码、同组OR/跨组AND及空选择待统一。UI建议的“排除当前分面自身筛选后计数”与现行SPEC全过滤条件计数有差异，不能直接采用。
- 学者排序控件暂不展示，不表示稳定默认排序已完成；个人指标/完善度无接口暂不渲染，不代表取消需求。
- 本轮GET /outputs/{id}新增OutputDetail及四类details、日期精度和公开sources；Author新增可选署名顺序/角色，Scholar新增可选ORCID、原文姓名、职称、主页。详见[数据库字段对接记录](./B组-数据库字段对接记录.md)。本节更新§2/§3旧缺口状态，keywords/inventors结构和完整来源质量指标仍待补。

当前需UI继续配合：拿到已发布契约版本，完成正式页面文档同步；多选及学者排序仍由接口/检索负责人共同处理，不要求重写整份答复。

### v2.1复核结果与可直接交接内容

| 项目 | 当前结论／下一步 |
| --- | --- |
| noData、outputs.state | 已在答复中纠正，关闭“等待答复”；正式页面同步仍待完成。noData不能把未知比率、中心度等一律补0，按实际字段值显示“暂无数据” |
| 分支与SPEC版本误判 | 对方已撤回。其白名单、SSH和本地develop问题是对方环境自述，不在本工作区执行其§8命令；无需先合入develop才能读取个人分支契约 |
| 契约版本交接 | 46f1ef7可作已发布快照查看，但不包含本地D-01～D-06接续与最新详情字段。精确新版本须随下一次授权发布交接，不能把旧快照当本地现行契约 |
| 四类型详情等“仍缺”项 | 本地已补，无需重新向吴文轩索要整份字段。详情路径为data.details（论文期刊为data.details.venue）、data.doi、data.publishDate/datePrecision、data.sources[]及data.authors[].authorOrder；这些不是检索列表的新增必填字段 |
| 学者资料 | Scholar新增可选orcid/nameOriginal/title/homepage；门户聚合中读取data.scholar下对应字段。nameOriginal不保证英文，不能据此宣称英文名已完成 |
| 幂等键 | §1仍写“按载荷指纹生成键”。改为每次逻辑操作生成独立键，指纹只判断重试能否复用；不同操作即使同载荷也不能自动复用键 |
| 错误判定 | 先检查HTTP与顶层业务错误，成功响应再读取data.meta或data.panelStatus；不能对错误响应无条件读取板块字段 |
| 多选与学者排序 | 仍未得到新结论；分面排除自身条件的提案与现行SPEC有差异，保持待统一，不自动改契约 |

本次仅同步答复和待办，未更改HTTP契约，不代表刘正阳正式UI文档已更新或邹恒洲已签署人工复核。四项采集/统计建议继续按最新仓库的待确认状态处理。
