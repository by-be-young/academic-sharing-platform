# AGENTS.md

> 本文件是 AI Agent 在本仓库工作时的**长期项目记忆**与行为约束（对应任务书三·（二））。
> 保持精简，只放"每次都需要知道"的信息；细节一律指向对应文档。

## 1. 项目是什么

**格物志（SCHOLARIS）** —— 学术成果分享平台：多源采集论文/专利/项目/获奖数据 → 清洗去重消歧 → 入库检索 → 学者门户与认领 → 统计分析。
技术形态：**单仓库多模块（monorepo）**，业务面 Java + 数据面 Python + 前端 TypeScript。
前端工作区根为仓库根 `package.json`（npm workspaces），子包：`@asp/web`、`@asp/ui-tokens`。

## 2. 权威文档顺序（冲突时以序号小者为准）

1. `docs/01-项目框架与架构设计.md` —— 架构与目录结构基线
2. `specs/<域>/SPEC-xxx.md` —— 模块行为规范（规范优先于代码）
3. `contracts/` —— 接口与事件契约（优先于任何实现）
4. `AGENTS.md`（本文件）—— 通用约定

## 3. 目录地图

| 路径 | 内容 |
| --- | --- |
| `docs/` | 课程交付文档（调研/建模/分析/架构/构件/测试/部署/答辩） |
| `docs/09-协作规范/` | **人看的协作手册**：分组与双小组合并机制、Git 分支与提交、代码评审、缺陷报告、测试工作、文档编写、AI 使用 |
| `docs/10-过程记录/` | **过程证据**：分组名单、会议纪要、差异对照表、A/B 两版原始产出、合并记录 |
| `specs/` | SDD 模块开发规范（先写规范，再写代码） |
| `prompts/` | **提示词资产库（prompt 即源码）**：清单 + 效果评估，任务书交付证据 |
| `contracts/` | OpenAPI / AsyncAPI / JSON Schema |
| `apps/` | 前端（npm workspaces）：`web` 门户、`admin-web` 管理后台、`packages/ui-tokens` 设计令牌 |
| `services/` | Java 服务（Maven 多模块）：gateway/auth/scholar/output/search/stats/admin + commons |
| `data-plane/` | Python 数据面：collector / etl / analytics / commons |
| `tools/` | 数据模拟器、开发者 CLI |
| `tests/` | e2e / contract / performance |
| `infra/` | compose / docker / k8s / terraform / codearts / monitoring |
| `data/` | samples、seeds 入库；`data/raw` 不入库 |

## 4. 架构分层与依赖规则（不可违反）

`展现层 → 服务层 → 存储层`，`采集层 → 处理层 → 存储层`。禁止反向或跨层依赖。

- 前端：只经网关 HTTP 访问，**禁止**直连数据库/ES/MQ
- Java：`api → application → domain ← infrastructure`；`domain` 层**不得**依赖 Spring/JPA/ES 客户端
- 服务之间：只经 `contracts/` 契约通信；**禁止**跨服务直连对方数据库表、禁止共享 `infrastructure` 代码
- 数据面：**禁止**写业务库；唯一写入口是 `data-plane/etl/merge`

## 5. 常用命令

前端（在**仓库根目录**执行，需 Node ≥ 20）：

```bash
npm install            # 安装全部前端依赖（一次）
npm run dev            # 启动门户前端 → http://localhost:5173
npm run build          # 类型检查 + 生产构建
npm run typecheck      # 仅类型检查
```

后端 / 数据面（待对应工程就绪后启用）：

```bash
make up           # 本地全栈（mysql/es/redis/mq/minio）
make migrate      # Flyway 迁移
make seed         # 导入种子数据
make simulate     # 生成模拟数据
make etl          # 清洗 → 去重 → 消歧 → 入库 → 建索引
make test         # 全量测试 + 覆盖率
make lint         # 静态检查（TypeScript/Checkstyle/Ruff/ArchUnit）
make index-rebuild# 零停机重建 ES 索引
make down
```

## 6. 约定

- 命名：见表 `docs/01-项目框架与架构设计.md` §5.5（表前缀 `sch_/out_/clm_/col_/sys_/sta_`；事件 `<域>.<实体>.<过去式动作>`）
- 提交：Conventional Commits，如 `feat(search): 支持机构分面过滤`
- 分支：`feat/*` `fix/*` `spec/*` `docs/*`；**主分支为 `master`**（可发布）与 `develop`（集成 · 默认分支），两者均禁止直推
- 接口变更：必须同步更新 `contracts/` 与对应 SPEC，再改实现
- 数据一致：MySQL 是事实源，ES 是派生视图；一致性走事务性发件箱（ADR-004）
- **分组协作**：A/B 两组独立产出（独立期不共享提示词与产出）→ 差异对照 → 讨论纪要 → 整合人合并出**唯一**提交版本；分支用 `group-a/*`、`group-b/*`、`integration/*`

## 7. 关键约束（红线）

1. **合规**：禁止采集知网等收费数据库、禁止绕过验证码/登录、禁止采集个人隐私字段；新数据源必须在 `data-plane/collector/sources/` 注册 `robots_allowed / license / rate_limit`，缺失则任务不得启动。
2. **限速**：单域名 ≤ 1 req/s、并发 ≤ 2，遵守 `Crawl-delay`。
3. **密钥**：禁止硬编码密钥，统一走环境变量 `ASP_*`。
4. **测试**：清洗、消歧、检索排序、统计计算四类核心模块中至少 3 个行覆盖率 ≥ 80%。
5. **规范先行**：无对应 SPEC 的模块代码不得合并。
6. **双组独立**：独立产出期内两组不得共享提示词与产出；最终只提交由整合人合并的一份综合版本。
7. **提示词留痕**：任何由 AI 生成的产出，其提示词必须先落盘到 `prompts/` 并登记进资产清单；**未登记的 AI 产出不得合并**（任务书三·（六））。

## 8. 提示词资产管理（prompt 即源码 · 交付证据）

任务书三·（六）：**所有用于开发的提示词与规范模板纳入版本管理**，并建立提示词资产清单（用途、版本、效果评估）。
交付证据 = `prompts/README.md` 的资产清单 + `prompts/_evaluation/效果评估记录.md` 的评估流水。

- **凡 AI 产出必留痕**：提示词必须落盘 `prompts/<类别>/` 并登记清单，聊天记录里的提示词不算资产。
- **四类目录**：`analysis/` `codegen/` `review/` `test/`；模板在 `_templates/`，评估流水在 `_evaluation/`。
- **命名**：`PRM-<类别>-<三位序号>-<中文短名>.md`；序号只增不复用，废弃要标「已废弃」。
- **文件头必须含 YAML 元信息**：`id / category / purpose / version / model / owner / created / lastEvaluated / effectScore / inputs / outputs / relatedSpec / notes`。
- **效果评估不许糊弄**：未用过的写 `待评估`；用过的必须给**实际数字**（一次通过率、人工修正处数、返工轮次）与**失效模式**，数字取自真实执行输出，禁止编造。
- **规范模板同属资产**：`specs/_templates/`、`.github/*TEMPLATE*`、`docs/10-过程记录/_templates/` 的改动同样走 PR 与评审。
- **双组独立期**：两组各自维护自己的提示词，**不得共享**；合并阶段必须对比两套提示词并写入合并记录。

## 9. Agent 工作方式

- **上下文**：只读取当前任务相关的 SPEC + 目标目录；不要整仓库投喂（规避上下文污染/分心）。
- **防御性提示**：明确输入输出与边界条件；先列出依赖文件再动手；生成强类型代码（TS strict / Java 泛型 / Python type hints）。
- **人工检查点**：预计 > 1 小时的长任务、以及涉及数据口径 / 权限规则 / 合规判断的产出，必须停下等待人工确认。
- **审查分工**：AI 负责格式、命名、明显 bug、性能反模式、安全隐患；人负责业务规则、算法取舍、数据口径、合规判断。
- 产出代码后必须：提示词入库登记 → 跑对应测试 → 更新 SPEC（若行为变更）→ 在 PR 中引用 SPEC 编号。
- 协作细则（怎么建分支、怎么写 PR、怎么报缺陷、测试怎么做、文档怎么写）见 `docs/09-协作规范/`；其中 07 篇是 AI 使用规范，动手前必读。

## 10. 常见陷阱

- ES 索引只写版本化索引名并读写别名，**不要**直接写别名（重建会丢数据）。
- 采集任务必须幂等：`taskId + shardId` 为幂等键，重放不得产生重复数据。
- 时间字段统一 UTC 存储、ISO-8601 传输。
- 成果表是继承模型（`out_output` 主表 + 类型扩展表），新增成果类型需同时改主表判别列、扩展表与 ES Mapping。
