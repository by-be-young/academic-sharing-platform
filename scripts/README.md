# scripts/ — 开发与运维脚本

统一存放**可重复执行**的环境、检查与运维脚本。优先使用已有跨平台运行时；
确需 Shell 脚本时 Windows 用 .ps1、Linux/macOS 用 .sh，并保持行为一致。先读本目录 AGENTS。

## 现状（当前可用）

`node scripts/check-c1-01.mjs` 验证本地 Web、网关和学者服务。启动命令见 [Java 服务说明](../services/README.md)。只验证 HTTP 路由时可加 `--http-only`。

`node scripts/check-c1-02.mjs` 在新建的独立测试库和 Redis 前缀上验证认证、刷新、撤销及权限。脚本生成合成凭据并启动/停止测试进程，仅打印测试结果。依赖与端口见 [认证服务说明](../services/auth-service/README.md)。

`node scripts/check-c2-05.mjs` 在 `services` 下运行 `scholar-service` 的 Maven `verify`，解析 `ScholarWriteHttpTest` 的 8 个必需 HTTP 场景并输出结论。需要报告或截图时再传 `--html <路径> --png <路径> --browser <本机 Edge/Chrome 可执行文件>`；浏览器路径由运行时提供，不写入仓库。截图依赖本机 Chromium 系浏览器，报告只写入传入路径。

### 文档与 Agent 规范检查

在仓库根执行，Git + Node ≥ 20 即可，不依赖 node_modules：

```bash
npm run test:docs
npm run check:docs
```

check-docs.mjs 根据自身位置定位根目录，读取当前工作区 Git 跟踪及未忽略文本，不访问其他分支、
工作树、远端网站或真实 .env。也可从 scripts 目录执行 `node check-docs.mjs`。

| 检查项 | 覆盖 |
| --- | --- |
| 可移植路径 | 常见机器盘符/UNC/Unix 目录/主目录/文件 URI；Markdown 本地根路径/越界 |
| 本地链接 | 真实行内 Markdown 文件/图片链接存在；代码示例与占位符跳过 |
| 文档标题 | 代码块外不允许多个一级标题 |
| 提示词 | 必需 YAML 字段、分类/ID/文件名、唯一登记与资产链接 |
| 规范入口 | 根/目录 Agent 入口、现状/交接规范与台账存在 |
| 包管理 | 根目录禁止另一套包管理配置/锁文件 |

不检验远端网址、锚点、完整 Markdown/YAML 语义、全部机器目录/动态路径、业务正确性或真实独立讨论/人工签字。
输出为相对文件/行号，失败非零。负例测试验证路径拒绝与误报、断链/越界/编码、漏登记/空字段/重复 ID。
GitHub 工作流 docs.yml 调用同样命令；当前课程 CodeArts 流水线需维护者接入，
平台保护和 Required Check 也需有权限的人确认，仓库文件不等同于它们已启用。

### 接口设计契约检查

在仓库根执行 `node scripts/build-api-bundle.mjs`，从分域 YAML 生成认证 JSON、聚合 JSON 和单文件 OpenAPI YAML。
同一命令加 `--check` 可检查聚合是否与输入一致。Python 环境需安装 PyYAML 和 jsonschema。
如需明确解释器路径，可在运行时设置 `API_CONTRACT_PYTHON`。生成器显式按 UTF-8 解码标准输入 JSON，保持 Windows 与其他系统的中文聚合一致。

修订说明（2026-12-17，雷俊杰）：C2-02 契约聚合验证修复 Python 标准输入编码，原生成与检查命令保留。

- `python scripts/check-api-drafts.py` 检查操作数、引用、Schema、示例、聚合一致性及事件角色和幂等键。
- `python scripts/check-api-decisions.py` 检查标识、材料、错误码、分页与快照、多值筛选、认证和审核等约束的边界；包括申请快照必填、材料限定授权、治理依据结构和专属日期精度。

检查读取本地文件。契约结构、业务实现与联调各有对应的验证入口，见[契约索引](../contracts/README.md)。

### 提交文档排版

当前流程见[课程资料](../docs/00-课程要求/README.md#模板与历史材料)与根 [AGENTS.md](../AGENTS.md) §8：
Markdown → LaTeX → PDF。使用仓库课程报告模板，在对应源文件目录用 `xelatex` 编译两遍。
封面人员信息需由实际人员确认；目录页码与打包命名按对应交付清单核对，仓库不保留 Word。

`build-submission-tex.py` 是当前 LaTeX 转换入口：读取 Markdown 事实源，按课程模板生成同名 `.tex`
（封面、成员表、版本变更历史、目录、全边框表格、长表「（续表）」），再由 `xelatex` 编译两遍出 PDF。
内容以 Markdown 为准，`.tex` 为生成物，不手改。

`build-logical-architecture.py` 复用上述转换器，为 [逻辑架构图详细说明](../docs/04-架构设计/逻辑架构图详细说明.md)
生成同版 LaTeX；沿用课程模板的项目组成员条目，岗位不当作本次贡献，作业占比记为未单独核算。作者、授权人、复核人均为张曹远臻，所有版本已复核，依据 2026-11-09 确认登记。
在仓库根执行 `python scripts/build-logical-architecture.py`，再按[架构入口](../docs/04-架构设计/README.md)编译两遍并检查 PDF。

`build-architecture-merge-advice.py` 复用逻辑架构说明生成器的课程模板函数，将[逻辑架构分支合并建议](../docs/10-过程记录/合并建议/逻辑架构分支合并建议/逻辑架构分支合并建议.md)派生为同名 LaTeX。在仓库根执行 `python scripts/build-architecture-merge-advice.py`，随后在 `docs/10-过程记录/合并建议/逻辑架构分支合并建议` 对同名 `.tex` 用 XeLaTeX 编译两遍；中间文件不提交。

```bash
# 仓库根执行；产物与源文件同目录
python scripts/build-submission-tex.py "docs/01&02-需求调研&需求建模/02-需求建模/提交材料/核心模块开发规范（SPEC）/核心模块开发规范（SPEC）.md"
cd "docs/01&02-需求调研&需求建模/02-需求建模/提交材料/核心模块开发规范（SPEC）"
xelatex -interaction=nonstopmode "核心模块开发规范（SPEC）.tex"
xelatex -interaction=nonstopmode "核心模块开发规范（SPEC）.tex"
```

脚本只依赖 Python 3 标准库；编译需 `xelatex`（MiKTeX/TeX Live，含 `ctex`）。长表在 MiKTeX 下会
打印可忽略的 `Infinite glue shrinkage` 提示，判读时以错误级别与页数、内容完整性为准。

图片同时限制版心宽度和正文高度并保持比例；版本历史及内容密集的短表允许跨页，续页重复表头。
表格保持正文同字号，长哈希和路径可断行。生成后仍须两遍编译并检查 PDF 页面，不以退出码代替版面检查。

### 架构调研报告排版

`build-architecture-research.py` 复用课程 LaTeX 转换器，将[架构调研 Markdown](../docs/04-架构设计/架构调研报告.md)生成同名 `.tex`，保留本报告参考资料的外部链接。封面使用十一月编制日期，成员表按现有岗位列示，占比记为未单独核算，不沿用需求分析阶段贡献数值。

```bash
python scripts/build-architecture-research.py
```

随后在 `docs/04-架构设计` 执行两遍 `xelatex -interaction=nonstopmode -halt-on-error 架构调研报告.tex`，并逐页渲染检查。脚本仅用 Python 标准库；不下载资料、不修改公共模板或其他阶段产物。

### 系统架构设计说明书排版

`build-system-architecture.py` 复用课程模板转换器，读取[系统架构设计说明书](../docs/04-架构设计/系统架构设计说明书.md)，生成同名 LaTeX；四列版本表与修订记录取自 Markdown，版本表后另页。成员表按现有岗位列示，作业占比写“本稿不核算”；作者、授权人、复核人均为张曹远臻，各版本均已复核。

```bash
python scripts/build-system-architecture.py
```

脚本使用 ReportLab 绘制五层逻辑架构和一期华为云部署说明示意图，再用 `pdftoppm` 生成同名 PNG 供正文引用；图示 PDF/PNG 位于 `docs/04-架构设计/diagrams`，属于说明书插图，不是 CodeArts Modeling 正式源文件。LaTeX 转换仅用 Python 标准库，绘图另需已有 ReportLab 与 Poppler；可用 `--tex-only` 或 `--diagrams-only` 分别执行。随后在文档目录执行两遍 `xelatex -interaction=nonstopmode -halt-on-error 系统架构设计说明书.tex`，由交付者逐页渲染检查。

### 需求分析成果打包

`package-analysis-submission.py` 严格读取三份 PDF、四张 PNG 与综合 PPT；缺项、空文件、PDF 文件头或损坏的 Office 容器返回失败，不以旧单组汇报代替。只在仓库内写压缩包，不递归清空暂存目录；组号与团队名不接受路径片段。

```bash
python scripts/package-analysis-submission.py --validate-only
python scripts/package-analysis-submission.py
```

默认输出 `dist/第十七组-格物志-需求分析成果.zip`，包含课程八项材料；`dist/` 不纳入版本库，源文档与独立产物保留。此脚本仅校验文件、PDF 头与容器，不能代替 PDF/PPT 视觉检查、CodeArts 平台验收或真实人工审核。CodeArts 检查跳过经明确授权，例外范围记在需求分析交付清单，不修改全项目通用流程。

### 前端

前端不依赖本目录的脚本，直接在**仓库根目录**执行 npm 命令即可（npm workspaces）：

```bash
npm install     # 安装全部前端依赖（根目录执行一次）
npm run dev     # 启动门户前端 → http://localhost:5173
npm run build   # 类型检查 + 生产构建
```

Node 版本要求 ≥ 20，见根目录 `.nvmrc`；版本不符时 `.npmrc` 的 `engine-strict` 会直接报错。

## 计划脚本清单（随实现补充）

| 脚本 | 用途 |
| --- | --- |
| `bootstrap.ps1` / `.sh` | 新成员环境初始化：检查 Git/Docker/JDK 25/Maven/Node/Python 版本，安装依赖 |
| `db-migrate.ps1` / `.sh` | 执行 Flyway 迁移并输出当前 schema 版本 |
| `index-rebuild.ps1` / `.sh` | 零停机重建 ES 索引：建新索引 → 全量回填 → 别名原子切换 → 校验 |
| `demo-reset.ps1` / `.sh` | 答辩演示前重置数据到已知状态（清库 → 迁移 → 种子 → 模拟数据 → 建索引） |
| `check-coverage.ps1` / `.sh` | 解析覆盖率报告，校验"核心模块 ≥ 80%"门禁 |
| `contract-verify.ps1` / `.sh` | 校验后端实现与 `contracts/openapi` 一致性 |

## 约定

- 脚本必须**幂等**且可重复执行；执行前打印将要做的变更；
- 禁止在脚本中硬编码凭证，统一读取 `.env` 与环境变量 `ASP_*`；
- 破坏性操作（清库、重建索引）必须要求显式确认参数（如 `-Force`）；
- `make` 目标是脚本的薄封装，两者保持同步。

### 历史逻辑架构建议

`build-architecture-merge-advice.py` 保留历史逻辑建议生成实现及原审核信息；旧文档和 PDF 按原来源归档。当前阶段稿使用下方独立入口，不通过该旧脚本更新。

### 阶段架构合并建议

`build-ab-architecture-merge-advice.py` 独立复用公共课程转换器并使用阶段成员表，将 [架构阶段合并建议](../docs/10-过程记录/合并建议/架构阶段合并建议/架构阶段合并建议.md)派生为同名 LaTeX。新稿直接嵌入各阶段两张正式原图，历史纵向逻辑图保留竖向页，其他图单页横向排版；来源外链在 PDF 中可点击。历史独立稿脚本保留原实现，不自动改写旧 PDF。

仓库根执行 `python scripts/build-ab-architecture-merge-advice.py`，随后在 `docs/10-过程记录/合并建议/架构阶段合并建议` 对 `架构阶段合并建议.tex` 执行两遍 `xelatex -interaction=nonstopmode -halt-on-error`。仅复用Python标准库及已有XeLaTeX；实际结果见TASK-architecture-006交接。

## 兼容接口检查入口

`node scripts/check-api-draft.mjs` 转发到分域和聚合的结构检查。加 `--self-test` 时也运行契约边界检查。

## A 组二阶段部署

从仓库根运行 `python scripts/stage2.py init` 生成隔离配置。构建、启动、备份恢复与排错见[部署步骤](../docs/07-部署与运维/A组二阶段部署.md)。
