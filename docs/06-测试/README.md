# 06-测试

本目录保存测试设计、执行记录、覆盖率与 AI 修正案例。测试结果只写实际执行的命令与输出；设计稿、历史原稿和未运行项分别标注。

## 目录

| 文件 | 用途 | 版本/状态 |
| --- | --- | --- |
| [测试计划-核心链路.md](./测试计划-核心链路.md) | 八条链路、九项创新、非功能与退出标准 | v1.1 |
| [测试矩阵-采集ETL统计.md](./测试矩阵-采集ETL统计.md) | 采集、ETL、统计验收条件与用例矩阵 | v0.3 |
| [UI原型验证报告.md](./UI原型验证报告.md) | 页面、交互、无障碍与截图证据 | v1.1 |
| [验收报告-核心链路.md](./验收报告-核心链路.md) | 静态门禁、环境就绪、八条链路与 C1-01 复测批次 | v1.3 |
| [覆盖率报告.md](./覆盖率报告.md) | 清洗/消歧/排序/统计四类覆盖率口径与实测 | v1.1，C1-04 两类已达标，课程四类指标仍未达标 |
| [AI修正案例.md](./AI修正案例.md) | 三例真实人工修正与可复用规则 | v1.0 |
| [证据/](./证据/) | 截图、报告、运行输出等原始证据 | 按批次归档 |

## 执行入口

```powershell
npm run check:docs
npm run test:docs
npm run typecheck
npm run build
node scripts/build-api-bundle.mjs --check
python scripts/check-api-drafts.py
python scripts/check-api-decisions.py
```

C1-01 从仓库根运行 `node services/smoke-local.mjs` 验证 Web、网关和存储就绪。命令顺序见[服务启动说明](../../services/README.md)，实测结果见[复测证据](./证据/20261202-c1-01-a/README.md)。业务测试和覆盖率验收随各实现任务推进。

C1-02 从仓库根运行 `node --test tests/integration/auth/c1-02.test.mjs`，验证认证会话和网关权限。启动配置见[认证服务说明](../../services/auth-service/README.md)，两条验证链路见[验收证据](./证据/20261203-c1-02-a/README.md)。

## 证据命名

`证据/<批次日期>-<范围>/<命令或页面>-<序号>.<扩展名>`，同目录附 `README.md` 写明命令、环境、数据版本、期望、实际与执行人。报告中的每个通过项必须能指向证据文件。
