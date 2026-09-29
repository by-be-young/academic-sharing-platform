# 格物志 · SCHOLARIS

> **学术成果分享平台** —— 面向科研从业人员的学术成果汇聚与脉络化平台。
> 《软件系统分析与设计》课程实践（一）项目仓库。

**「格物志」取意「格物致知」**：
**格物** —— 采集、清洗、去重、消歧，把散落各处的成果理清楚；
**志** —— 为成果立档、为学者立传，可检索、可追溯、可统计。

拉丁字标 **SCHOLARIS**（学者的 / 学术的）与拼音 **GEWUZHI** 并列使用。

## 核心能力

| 能力 | 说明 |
| --- | --- |
| 多源数据采集 | OpenAlex / DBLP / 公开项目与专利、获奖信息，合规限速抓取 + 快照可重放 |
| 数据治理 | 清洗归一、精确与模糊去重、学者消歧、增量更新、数据质量门禁 |
| 检索与发现 | 全文检索、分面过滤、相关性排序、搜索联想 |
| 学者门户 | 学者档案与成果展示、门户认领（含审核与防冒领机制） |
| 统计分析 | 排行榜、机构/领域统计、专家合作网络、领域热点时序、个性化推荐 |
| 管理后台 | 采集任务管理、认领审核、消歧工作台、审计日志 |
| Agentic Coding | 规范驱动开发（SDD）、AGENTS.md、提示词资产、AI 辅助测试与审查 |

## 架构一句话

**五层分层架构**（采集 → 处理 → 存储 → 服务 → 展现） × **事件驱动数据管道** × **逻辑微服务（渐进拆分）**，部署于华为云 ECS/CCE + RDS + CSS + OBS。

## 仓库结构（速览）

```text
├── package.json   前端工作区根（npm workspaces）
├── docs/          课程交付文档体系（调研/建模/分析/架构/构件/测试/部署/答辩）
├── specs/         SDD 模块开发规范（规范即源码，先写规范再写代码）
├── prompts/       提示词资产（含清单与效果评估）
├── contracts/     接口与事件契约（OpenAPI / AsyncAPI / JSON Schema）
├── apps/          前端：web 门户、admin-web 管理后台（pnpm workspace）
├── services/      Java 服务：gateway / auth / scholar / output / search / stats / admin
├── data-plane/    Python 数据面：collector / etl / analytics
├── tools/         数据模拟器、开发者 CLI
├── tests/         e2e / contract / performance
├── infra/         compose / docker / k8s / terraform / codearts / monitoring
└── data/          samples（样本）、seeds（种子）入库；raw（原始抓取）不入库
```

详细设计见 **[`docs/01-项目框架与架构设计.md`](docs/01-项目框架与架构设计.md)**。

## 快速开始

前端已可独立运行，**只需要 Node ≥ 20**（见 `.nvmrc`）：

```bash
npm install      # 仓库根目录执行一次（npm workspaces）
npm run dev      # 启动门户前端 → http://localhost:5173
```

其他命令：

```bash
npm run build     # 类型检查 + 生产构建（产出 apps/web/dist）
npm run preview   # 预览构建产物
npm run typecheck # 仅类型检查
```

完整链路（数据库 / 检索 / 采集）待后端服务与本地依赖就绪后启用：

```bash
cp .env.example .env
make up           # 本地全栈（MySQL / ES / Redis / RabbitMQ / MinIO）
make migrate && make seed
make simulate COUNT=12000 && make etl
make dev          # 服务 + 前端
```

> `make` 为 Linux / macOS / CI 的便捷入口；Windows 可直接执行 `Makefile` 中的对应命令。
> 后端服务尚未实现时，前端页面可正常浏览，仅接口请求会失败。

## 团队协作约定（摘要）

- **双小组合并**：两个 3–4 人小组结为 8–10 人大组，两组**独立产出**（独立期不共享提示词与产出）→ 差异对照 → 讨论迭代 → **整合人合并出一份综合版本**提交；
- **规范先行**：每个核心模块先写 `specs/SPEC-xxx`，PR 必须引用 SPEC 编号；
- **契约优先**：接口/事件先落 `contracts/`，再实现；
- **分支模型**：`master`（可发布）← `develop`（集成 · 默认分支）← `integration/*` ← `group-a/*` / `group-b/*`；
- **提交规范**：Conventional Commits，scope 带组标识（如 `search-a`）；
- **过程留痕**：讨论纪要、差异对照表、两组原始版本、合并记录统一归档到 `docs/10-过程记录/`；
- **合规红线**：不爬取收费数据库、不绕过访问限制、不采集个人隐私数据。

完整约定见 [`AGENTS.md`](AGENTS.md)；面向人的协作手册（怎么建分支、怎么提 PR、怎么报缺陷、测试怎么做、文档怎么写、AI 怎么用）见 [`docs/09-协作规范/`](docs/09-协作规范/README.md)。

## 文档索引

见 [`docs/README.md`](docs/README.md)。