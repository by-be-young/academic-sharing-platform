# B 组二阶段部署与恢复

在仓库根准备 Docker Compose v2、JDK 25、Node 24 和 Python 3.12。以下命令在 PowerShell 运行。Linux 下将 Maven Wrapper 换成 `sh mvnw`。首次启动使用独立的 `scholaris-b2` 项目和空卷。

```powershell
npm ci
npm run typecheck
npm run test --workspace @asp/web
npm run build
Set-Location services
.\mvnw.cmd -B -ntp verify
Set-Location ..
python -m pip install -e "./data-plane[test,mysql,mq]"
python -m pytest tests/unit tests/etl tests/events tests/collector tests/bulk -q
python scripts/stage2.py init
python scripts/stage2.py config
python scripts/stage2.py build
python scripts/stage2.py up
python scripts/stage2.py ps
```

`init` 按 [环境模板](../../infra/compose/stage2/env.example) 生成随机密钥，保存在 Git 忽略的 `.c204b.local/runtime.env`。再次运行会保留原配置。限制该目录访问权限，持久卷与密钥配套保管，禁止上传目录或打印展开的 Compose 配置。构建仅复制清单中的源码、映射和产物。CI 在 push 和 PR 运行四类门禁，见 [stage2.yml](../../.github/workflows/stage2.yml)。

[编排](../../infra/compose/stage2/compose.yaml)启动 MySQL、Redis、RabbitMQ、ES 以及认证、门户、检索、成果、管理、统计、网关和前端。MySQL 空卷按基线、认领、管理顺序初始化，数据面首次启动时建立索引、发布公开参考快照并随后消费事件。认证和业务服务就绪后启动网关，最后开放 [本机前端](http://127.0.0.1:18081)。共 13 个容器。单节点开发编排关闭 ES 磁盘水位检查（`cluster.routing.allocation.disk.threshold_enabled=false`），以兼容磁盘紧张的本机与 CI 环境；仓库模板保持生产口径。空库不自动创建登录账号。

## 日常维护

- 再次执行 `up` 检查就绪。代码变化后先重建对应产物，再运行 `build` 和 `up`。用 `down` 停止本项目并保留卷。回滚先切回已验证版本的构建产物和配套配置。
- 失败时脚本返回非零。执行 `python scripts/stage2.py logs` 查看末尾日志。构建失败检查 JAR、dist 和镜像源。MySQL 检查迁移与原卷密码，ES 检查内存和插件，网关检查各依赖的健康状态。端口占用时调整 ASP_WEB_PORT，按新端口重启。日志按 10 MB × 3 轮转。
- 运行 `python scripts/stage2.py backup` 生成最近一次 MySQL 逻辑备份 `.c204b.local/asp.sql`。按[备份策略](./README.md#7-备份与恢复)另存日备份和周备份。单独保管材料、管理状态、统计和对象存储卷。SQL 不包含这些文件。
- 运行 `python scripts/stage2.py restore` 在独立项目 scholaris-b2-drill 恢复，核对表名、成果行数和业务抽样。检查完执行 `python scripts/stage2.py stop-drill` 删除演练卷。该命令只处理演练项目。正式切换前停止写入，按运维总览核对后再切换。
- 运行 `python scripts/stage2.py rebuild --version 2` 从当前事实库重建索引。每次使用未占用的新版本，核对文档数、字段和读别名。失败保留旧版本，回退命令见[数据面说明](../../data-plane/README.md)。

## 验证记录

2026-12-20 在 B 组分支 4e5a7be8 由 GitHub Actions Stage 2 verification #16 从零启动 13 个容器并全部健康；备份恢复与索引重建当前未在实机演练，列入 C2-10 报告未执行项。

## 学者认领投影

单节点 ETL 启动时从学者与有效门户授权生成检索所需的 scholar_id 和 claim_status，核对数量后切换 asp_scholars 读别名。认领与撤销后如需立即同步，在仓库根手动执行以下命令。每次生成独立版本，旧索引保留供核对，注意检查磁盘余量。投影仅供成果检索读取认领状态。

```powershell
docker compose --env-file .c204b.local/runtime.env -p scholaris-b2 -f infra/compose/stage2/compose.yaml exec -T etl python scholar_projection.py
```
