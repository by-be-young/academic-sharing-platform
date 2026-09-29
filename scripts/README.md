# scripts/ — 开发与运维脚本

统一存放**可重复执行**的环境与运维脚本。Windows 使用 `.ps1`，Linux/macOS 与 CI 使用 `.sh`，两者行为保持一致。

## 现状（当前可用）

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
| `bootstrap.ps1` / `.sh` | 新成员环境初始化：检查 Git/Docker/JDK 21/Maven/Node/Python 版本，安装依赖 |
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
