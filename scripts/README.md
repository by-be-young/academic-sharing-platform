# scripts/ — 开发与运维脚本

统一存放**可重复执行**的环境、检查与运维脚本。优先使用已有跨平台运行时；
确需 Shell 脚本时 Windows 用 .ps1、Linux/macOS 用 .sh，并保持行为一致。先读本目录 AGENTS。

## 现状（当前可用）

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
平台保护和 Required Check 也需有权限的人确认，仓库文件不代表它们已启用。

### 提交文档排版

当前流程见[课程资料](../docs/00-课程要求/README.md#模板与历史材料)与根 [AGENTS.md](../AGENTS.md) §8：
Markdown → LaTeX → PDF → 人工转 Word。使用仓库课程报告模板，在对应源文件目录用 `xelatex` 编译两遍。
封面人员信息、目录域更新与打包命名仍需人工完成。

`build-submission-docs.py` 是旧版 pandoc 直出 Word 脚本；其引用的学校 Word 模板已移除，
输入/输出路径也仍为目录迁移前的位置，当前不可作为再生成入口。历史依赖与替代模板见上述课程资料。

`build-submission-tex.py` 是当前 LaTeX 转换入口：读取 Markdown 事实源，按课程模板生成同名 `.tex`
（封面、成员表、版本变更历史、目录、全边框表格、长表「（续表）」），再由 `xelatex` 编译两遍出 PDF。
内容以 Markdown 为准，`.tex` 为生成物，不手改。

```bash
# 仓库根执行；产物与源文件同目录
python scripts/build-submission-tex.py "docs/01&02-需求调研&需求建模/02-需求建模/提交材料/核心模块开发规范（SPEC）/核心模块开发规范（SPEC）.md"
cd "docs/01&02-需求调研&需求建模/02-需求建模/提交材料/核心模块开发规范（SPEC）"
xelatex -interaction=nonstopmode "核心模块开发规范（SPEC）.tex"
xelatex -interaction=nonstopmode "核心模块开发规范（SPEC）.tex"
```

脚本只依赖 Python 3 标准库；编译需 `xelatex`（MiKTeX/TeX Live，含 `ctex`）。长表在 MiKTeX 下会
打印可忽略的 `Infinite glue shrinkage` 提示，判读时以错误级别与页数、内容完整性为准。

旧脚本维护注意：正文分页符与目录域以 raw OpenXML 注入，输入方言必须支持
`raw_attribute`（用 `gfm+raw_attribute`，`gfm` 不含该扩展，会把这段 XML 当普通文本写进 docx）；
相对图片需显式 `--resource-path` 指向源目录，否则不会被嵌入文档。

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

### B 组需求分析提交稿

在仓库根执行 python scripts/build-analysis-b-submission.py。

该阶段适配器复用 build-submission-tex.py 的课程模板与转换器，仅生成需求分析报告的同名 LaTeX。版本历史来自各自 Markdown，未知封面信息保留 TODO，长标识符可折行，原 UML 图单独分页，不沿用旧作业分工与历史。

随后在报告源文件目录执行 xelatex -interaction=nonstopmode -halt-on-error 两遍，并逐页检查 PDF。报告 Word 仍由人工转换。按用户2026-11-02确认，B组AI声明及修改说明仅维护Markdown和已有Word，不再生成或保留其TeX/PDF。

2026-11-02：阶段适配器封面同步用户确认的B组需求分析职责和三对互评，导出版本对应报告v0.5。审核结论仍以Markdown及实际记录为准。
