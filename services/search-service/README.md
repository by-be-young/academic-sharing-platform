# search-service · 检索服务（C1-05）

| 项 | 内容 |
| --- | --- |
| 版本 | v0.1 |
| 日期 | 2026-12-05 |
| 编制人 | 吴文轩 |
| **审核人** | **TODO**（按过渡阶段分工安排第 4 条，由组长统一填写） |
| 对应任务 | C1-05 索引投影与检索查询 |

> **契约**：`contracts/openapi/search.openapi.yaml`（`searchOutputs` / `searchScholars` / `suggestSearch`）
> **规范**：`specs/search/SPEC-SRCH-001`（索引映射与分词）、`SPEC-SRCH-002`（排序与分面）

## 1. 范围

| 项 | 内容 |
| --- | --- |
| 已实现 | 成果检索 `GET /api/v1/search/outputs`；学者检索占位 `GET /api/v1/search/scholars` |
| 检索语义 | 同一字段多值 **OR**，跨字段 **AND**；关键词与过滤条件至少一项，否则 `40001` |
| 分页 | 页码 `page/size` + 游标 `cursor`；`size` 上限 100 截断；`page*size > 10000` 要求改用游标 |
| 排序 | `relevance`（默认）/ `citations` / `recency`；非法值回退 `relevance` |
| 分面 | `type` / `field` / `year` / `institutionId`，以**筛选后结果**为基准 |
| 索引投影 | 消费 `output.ingested` / `output.corrected`，事件幂等 + 版本新旧判定 |
| 重试/死信 | `ProjectionConsumer`：失败重试（上限可配），耗尽入死信队列 |
| 别名脚本 | `scripts/switch-alias.ps1` / `rollback-alias.ps1`（ES `_aliases` 原子操作） |
| 样本结果 | `docs/样本查询与结果.md`（实机 3 组请求/响应） |
| 别名 | 查询只经逻辑别名 `asp_outputs` 解析，支持切换与回滚 |

**未实现**：真实 ES 集群连接、`suggestSearch`、PIT 深分页的 ES 侧实现（见 §5 待接续）。

## 1.1 命名词典（与其他部分一致）

| 语义 | 契约 JSON（camelCase） | 本模块内部（对齐 ES/DDL） | ES 模板 / DDL |
| --- | --- | --- | --- |
| 成果标识 | `id` | `outputId` | `output_id` |
| 成果类型 | `type` | `outputType` | `output_type` |
| 标题 | `title` | `title` | `title` |
| 作者卡片 | `authors[].{id,name,institutionNames,claimState}` | `authors`（`AuthorCard`） | `authors`（nested） |
| 相关日期 | `relatedDate.{value,precision}` | `publishYear` + `datePrecision` | `publish_year` / `publish_date` / `date_precision` |
| 被引数 | `citationCount` | `citationCount` | `citation_count` |
| 版本 | —（事件载荷 `outputVersion`） | `outputVersion` | `version` |
| 领域码 | —（过滤参数 `field`） | `fieldCodes` | `field_codes` |
| 机构 | —（过滤参数 `institutionId`） | `institutionIds` | `institution_ids` |
| 分面桶 | `FacetBucket.{value,count}` | `FacetValue`（`value`/`count`） | — |
| 错误码 | `40001`（参数不合法，唯一 400 码） | 内部区分 40001～40005，对外统一映射 40001 | — |

**约定**：

1. 对外响应一律用契约的 camelCase 名（`OutputSummary` 由 `OutputDoc.toSummary()` 转换）；
2. 内部文档用 ES/DDL 的 snake_case 语义（`output_id`、`publish_year`、`citation_count`），便于投影实现直接映射；
3. 事件载荷字段名与 `contracts/events/scholaris.asyncapi.yaml#OutputIngestedPayload` 一致（`outputId` / `outputVersion` / `scholarIds` / `type` / `sourceIds` / `change`）；
4. 分面键与契约一致：`type` / `field` / `year` / `institutionId`。

## 2. 多值匹配与分页语义

| 场景 | 行为 | 用例 |
| --- | --- | --- |
| `type=paper&type=patent` | OR，命中任一类型 | `multiValueIsOr` |
| `type=paper&field=计算机` | AND，两条件同时满足 | `crossFieldIsAnd` |
| `yearFrom/yearTo` | 闭区间；`yearTo < yearFrom` 返回 400 | `yearRangeInclusive`、`invalidYearRangeRejected` |
| 翻页 | 排序键末位追加 `id`，全量排序后切片，翻页不重复不遗漏 | `paginationHasNoDuplicatesAndCoversAll` |
| 游标 | 绑定排序 + 查询指纹，条件变化后旧游标失效（`40005`） | `cursorIsBoundToQuery` |
| 深分页 | `page*size > 10000` 返回 400，要求改游标 | `deepPagingRejected` |

## 3. 索引投影与幂等

| 规则 | 实现 | 用例 |
| --- | --- | --- |
| 同一 `eventId` 只生效一次 | `OutputIndex` 记录已应用事件 | `duplicateEventDoesNotDuplicateDocument` |
| 旧版本不覆盖新版本 | `version` 比较，`<=` 丢弃 | `staleVersionIgnored` |
| 新版本覆盖旧版本 | `version` 更大则替换 | `newerVersionWins` |

生产环境对应 ES 侧：

- 写入用 `_id = outputId` + `version_type=external_gte`，天然满足“旧版本不覆盖新版本”；
- 幂等由事件去重表（`eventId` 唯一键）或 `_id + version` 组合保证；
- 本模块的 `OutputIndex` 是与 ES 同语义的本地实现，用于无中间件环境的语义验证。

## 4. 别名切换与回滚

| 规则 | 说明 |
| --- | --- |
| 查询不依赖物理名 | 查询入口只调用 `resolveForQuery()`，代码中不出现 `asp_outputs_vN` |
| 切换前校验 | 物理名须匹配 `^asp_outputs_v\\d+$` 且已注册，否则抛异常且**别名不变** |
| 回滚 | 切换历史入栈，`rollback()` 回到上一物理索引 |
| 重建流程 | 新索引全量写入 → 校验（文档数、抽样比对）→ 原子切换别名 → 保留旧索引 N 天后删除；失败即 `rollback()` |

用例：`switchChangesResolvedIndex`、`switchToMissingIndexKeepsAlias`、`illegalPhysicalNameRejected`、`rollbackRestoresPreviousIndex`、`queryDoesNotDependOnPhysicalIndexName`。

## 5. 待接续（实现阶段）

| 项 | 说明 |
| --- | --- |
| ES 客户端适配器 | 现为内存实现；接入时用 `RestClient` + 索引别名，替换 `OutputIndex` 的读写 |
| PIT 深分页 | 契约要求 `PIT + search_after`，需在适配器内实现并保持游标编码不变 |
| `suggestSearch` | 契约已定义，本期未实现 |
| ES 侧重试/死信 | `ProjectionConsumer` 为内存实现；接 ES/MQ 后应改用 MQ 的 redelivery + DLQ |
| `searchScholars` | 返回空集占位，未接学者索引 |
| 分面聚合 | 现为本地计数；ES 侧改用 `terms` 聚合，需保证“先过滤后聚合” |

## 6. 本地验证

```powershell
cd services
.\mvnw.cmd -B -ntp -pl search-service test
.\mvnw.cmd -B -ntp verify
```

当前结果：**29 个用例全部通过**（`OutputIndexTest` 4、`IndexAliasRegistryTest` 4、`ProjectionConsumerTest` 3、`OutputSearchEngineTest` 12、`SearchControllerTest` 6）。
