# 格物志 · SCHOLARIS

> 学术成果分享平台，《软件系统分析与设计》课程实践项目。
> “格物”理清多源成果，“志”为成果与学者立档。

目标链路：采集 → 清洗/去重/消歧 → 入库与检索 → 学者门户/认领 → 统计分析。
采用单仓多模块：Vue + TypeScript 前端、Java 业务服务、Python 数据面。

## 当前状态与快速开始

**当前处于代码编写第二阶段收口阶段。** 第一阶段两组代码已按[双组合并建议](docs/10-过程记录/合并建议/代码编写第一阶段双组合并建议/代码编写第一阶段双组合并建议.md)合并入 `develop` 统一基线，第二阶段双组代码已完成整合：Vue 门户覆盖首页、检索、成果详情、学者门户与认领、工作台、统计、管理后台、登录注册等 22 个页面视图；Java 九个 Maven 子模块（网关、认证、学者、检索、成果、管理、统计、公共基线与 asp-core）已落地并经 Maven 验证；Python 数据面实现采集与限流状态机、清洗/去重/消歧、增量归并、索引投影、统计快照与 OpenAlex 真实源接入；本地 Compose 编排包含 MySQL、Elasticsearch、Redis、RabbitMQ 与 S3Mock（MySQL 36 表基线、Flyway BASELINE 1、ES IK/Pinyin 模板与索引均已实跑）。第二阶段 12 个一天级任务（C2-01～C2-12）的分工见[代码编写第二阶段分工安排](docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md)，各规范实现与测试落点见[规范索引](specs/README.md)。
架构目录树是目标规划；可用命令和开发缺项见[项目现状与开发导航](docs/项目现状与开发导航.md)。

需要 Git、Node ≥ 20、npm。在仓库根执行：

```bash
npm install
npm run check:docs
npm run typecheck
npm run dev
```

访问 Vite 输出地址，默认 `http://localhost:5173`；生产检查用 `npm run build`，
预览用 `npm run preview`。文档门禁与其测试不需安装依赖：
`npm run check:docs`、`npm run test:docs`。
UI 设计与可打开原型见 [UI 设计入口](docs/05-构件设计/ui/README.md)。浏览器原型检查为 npm run check:ui，需环境提供 Playwright 与 Chrome，见 tools/ui/README.md。
`make` 目标按已落地工程逐步启用，新人按项目现状导航选择实际存在的验证命令。

## 仓库与远程同步

**GitHub 是主仓库，华为云 CodeArts Repo 是备份仓库。** 本地克隆后，默认
`origin` 应指向 GitHub；华为云使用单独的 `backup` 远程。日常开发、拉取、分支
与 PR 均以 GitHub 为准：

```bash
git fetch origin
git pull --ff-only
git push origin <branch>
```

阶段性合并到 GitHub 后，由整合人将同一提交同步到华为云备份：

```bash
git push backup <branch>
```

同步后应核对两个远程的提交号；备份仓库不得反向作为日常拉取来源，也不得在两个
仓库分别产生不同历史。

## 十人项目组协作

团队为 **项目组 10 人**；岗位与姓名已按 2026-10-21 拟分工记录在[岗位说明](docs/10-过程记录/分组名单.md)。
成员覆盖前端、后端、爬虫与测试；PR 按现有岗位安排协调，Agent 不重新分配人员。
共同需求、已确认契约、模板和环境共享；每阶段核心成果按共享任务台账认领的任务独立完成，冻结后对照、
真实讨论、修改综合稿与交叉复核。日常按模块分工，最终由整合人负责提交唯一综合版本。
任务发布与认领在团队共享文档进行；仓库不再新建任务卡，已有完整任务卡保留。

个人分支 `feature/*` → `integration/*` → develop → master；
不直推受保护分支。过程证据包括原始版本、提示词、差异表、纪要、合并取舍与复核。
共同规范维护按团队成果登记。流程详见[00 团队协作与阶段合并机制](docs/09-协作规范/00-团队协作与阶段合并机制.md)。

## 成员与 Agent 入口

| 需要做什么 | 入口 |
| --- | --- |
| 新成员快速进入项目 | [01 项目上手指南](docs/09-协作规范/01-新人入门与本地环境.md)：环境、模块入口、任务/PR、验证与接续 |
| 认领任务、接续开发 | [08 任务拆解与 Agent 交接](docs/09-协作规范/08-任务拆解与Agent交接.md) |
| Agent 必须遵守的约束 | [AGENTS.md](AGENTS.md)，再读目标目录 AGENTS/README |
| 人的分支与评审流程 | [贡献指南](CONTRIBUTING.md)、[协作规范索引](docs/09-协作规范/README.md) |
| 课程交付与过程索引 | [文档索引](docs/README.md)、[过程记录](docs/10-过程记录/README.md) |
| 行为、通信与提示词 | [SPEC](specs/README.md)、[契约](contracts/README.md)、[提示词](prompts/README.md) |

让新 Agent 从根 AGENTS 与共享任务台账开始，不必复制整仓库或之前的聊天。
Claude/Copilot 有薄入口；其他工具显式读取 AGENTS。全部持久化路径相对仓库，
`check:docs` 检查机器路径、链接、提示词登记和入口存在；人工评审负责规则正确性与真实证据。

## 仓库地图

```text
apps/        web 门户与 packages/ui-tokens（npm workspaces 根在仓库根）
services/    Java 业务服务（网关、认证、学者、检索、成果、管理、统计、公共基线、asp-core）
data-plane/  Python 采集、ETL、索引投影与统计快照
specs/       行为规范与代码/测试映射
contracts/   OpenAPI / AsyncAPI / Schema
docs/        课程交付、09-协作规范、10-过程记录
prompts/     实际提示词、资产清单与评估
scripts/     文档检查、契约检查与打包脚本
tests/       跨模块测试（单元、ETL、契约）
infra/       本地 Compose、数据库基线与部署编排
tools/       UI 检查与辅助工具
data/        样本与种子；原始抓取数据不入库
```

完整架构与 ADR 见[项目框架与架构设计](docs/01-项目框架与架构设计.md)。

后端连通性启动见 [asp-core](services/asp-core/README.md)：JDK 25，在 `services` 运行
`./mvnw.cmd -pl asp-core spring-boot:run`，访问 `http://localhost:8080/ping`；无需数据库或其他中间件。

## 开源协议

本项目原创的代码、文档与设计成果采用 **MIT + No Capture License（MITNC-1.1）**，条款全文见 [LICENSE](LICENSE)，协议源自 [the-shop/mitnc v1.1](https://github.com/the-shop/mitnc/tree/v1.1)。该许可基于 MIT 许可，向除排除对象（Excluded Party）之外的任何人授予使用、复制、修改、合并、发布、分发、再许可和销售本作品的权利，并明确保留文本与数据挖掘权利；排除对象指其控制集团利用公开第三方作品训练或委托训练通用或基础 AI 模型，并对该模型或其系列实施「不对称研究限制」（阻止或降级公众的合法科研与 AI/ML 研究，同时让内部或特权模型不受限制）或「不对称 VIP 门控」（向小范围受邀或独家伙伴提供前沿模型或能力层级，却未按公开、非歧视条款向公众提供实质等同能力）的实体，以及为其行事的员工与承包商和由其运行或为其运行的相关自动化系统。

MITNC-1.1 属于源代码可用许可，并非 OSI 定义的开源许可证。第三方代码、素材与数据仍按各自原许可执行，详见 [NOTICE](NOTICE) 与[前端视觉素材与开源借鉴许可清单](docs/05-构件设计/ui/素材许可清单.md)。
