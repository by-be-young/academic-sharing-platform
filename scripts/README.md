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

### 提交文档生成（需 pandoc）

在仓库根执行：

```bash
python scripts/build-submission-docs.py
```

把 `docs/` 下的 Markdown 事实源整理为 6 份 Word 提交稿（作业1 需求调研报告、作业2 SRS 与 SPEC 汇编、
作业1/作业2 通用提交材料三件），样式套用 `docs/00-任务书/软件系统分析与设计-文档参考模板.docx`。
脚本从自身位置定位仓库根，中间稿写入源文件同目录并在生成后删除；`.docx` 一律是**生成物**，
改 Markdown 后重新运行即可。封面人员信息、目录域更新与打包命名仍需人工完成。

两个已踩过的坑，改动前务必留意：正文分页符与目录域以 raw OpenXML 注入，输入方言必须支持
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
