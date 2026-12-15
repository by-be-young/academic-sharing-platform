# C1-10 首阶段隔离验收

从仓库根目录运行。使用 PowerShell 7、JDK 25、Docker Engine 与支持 Linux amd64 容器的 Docker Compose。首次准备会拉取两个 A 组已发布提交并下载 Maven、镜像和 Python 依赖。

```powershell
.\scripts\c110.ps1 prepare
$project = 'c110-<prepare 返回的项目后缀>'
.\scripts\c110.ps1 config -Project $project
.\scripts\c110.ps1 up -Project $project
.\scripts\c110.ps1 test -Project $project
.\scripts\c110.ps1 status -Project $project
.\scripts\c110.ps1 down -Project $project
```

`prepare` 把当前服务工作区文件和两个固定功能分支的服务目录装配到 `build/c110/<project>/source`。当前工作区的 Git 分支、索引与文件保留原状。验收输入清单记录 Git 基线、远端提交和学者工作区文件摘要。

`up` 启动独立网络中的 MySQL、Redis、RabbitMQ、Elasticsearch、MinIO、网关与各业务服务。仅 Compose 内的测试 runner 访问网关。首次初始化将 V1 基线和认领 V2 应用于 `c110_acceptance`。已公开成果、合成来源与用户角色由测试工厂初始化。原始合成快照经该项目独占 MinIO 进入 ETL，HTTP 请求与业务权限检查走实际网关和服务。

ETL 用例调用固定 C1-06 提交中的参考快照发布入口，从本项目的 MySQL 事实生成学者、机构、领域与许可映射。成果服务通过只读挂载和 `ASP_OUTPUT_REFERENCES` 读取该快照。重置项目时一并清理快照卷。

MinIO 通过 [固定 SHA-256 的官方发布二进制](minio.Dockerfile) 构建。首次可能需要数分钟，后续构建复用 Docker 缓存。镜像、网络、数据卷和容器名称由 `c110-<随机后缀>` 项目隔离，宿主机不发布共享中间件端口。首次 Maven 依赖下载中断后，可用 `resume -Project $project` 继续已生成输入的项目。

## 重置与关闭

`test` 需要空的隔离数据集。复测从同一输入清单和镜像重建数据卷。

```powershell
.\scripts\c110.ps1 reset -Project $project
.\scripts\c110.ps1 test -Project $project
.\scripts\c110.ps1 down -Project $project
```

`reset` 校验项目名称和 `prepare` 生成的本地清单，再移除此项目的容器及卷并重启。 `down` 关闭该项目并保留命名数据卷。每次 `test` 开始前将上次测试证据移入 `evidence/run-<UTC 时间>/`。

## 环境与证据

- `acceptance.env` 由脚本生成，包含运行目录、隔离测试口令、认证 RSA 密钥和私有材料密钥。Docker Compose 只加载此文件。服务使用现有 `ASP_*` 配置。
- Python 测试固定使用该项目网络上的 `gateway`、`mysql`、`rabbitmq`、`elasticsearch` 和 `minio`。API 流量仅使用网关地址。
- `inputs.json` 记录构建输入，`junit.xml` 记录测试结果，`trace.jsonl` 记录响应状态、traceId、合成任务标识和事务/事件证据。认证令牌、口令、Cookie 与材料内容仅在测试进程内流转。
- [测试入口](../../../tests/README.md) · [首阶段验收报告](../../../docs/06-测试/验收报告-代码第一阶段.md)
