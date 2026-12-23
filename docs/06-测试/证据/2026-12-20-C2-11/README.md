# C2-11 本地回归证据

执行人邹恒洲，B 组，日志日期 2026-12-20。仓库 94f1667d 加本分支工作区修复。Windows、Docker Compose 5.1.1、JDK 25、Node 24.16、Python 3.12.14、MySQL 8、ES 8.15.3。数据版本为该提交的 data-plane/config/c2-03-synthetic-catalog.json。原始运行目录 build/c211，以下文件仅保留合成标识和测试结果。

| 入口 | 期望 | 实际与归档 |
| --- | --- | --- |
| Maven、pytest、Web、bulk | 构建成功，隔离用例逐项补跑，四类合计至少一万 | [执行-01](执行-01.txt) 分段摘录，含首次失败、复测、各模块覆盖率和恢复查询计数 |
| c211_stack.py | 13 个服务健康，重抓幂等，门户绑定、治理回读和审计一致 | [网关-01](网关-01.csv) 按时间保留 20 次非性能请求，业务断言见执行摘要 final.log |
| c211_gateway.performance | 每类 1 次预热、40 次正式请求，每次校验响应体、状态和 trace | [性能-02](性能-02.csv) 加锁复测共 123 行，每组第一行预热，均为 200。首次不完整性能明细未混入 |

## 复现

先按[B 组部署](../../../07-部署与运维/B组二阶段部署.md)完成依赖安装、前端构建、Maven verify、init、config 和 build。使用空白独立 Docker 环境，端口 18082 空闲。下列命令从仓库根执行。

```powershell
python -m pip install bcrypt==4.3.0 pytest-cov
$env:ASP_TEST_PYTHON = (Get-Command python).Source
$env:PYTHONPATH = "$PWD/data-plane"
python -m pytest tests/unit tests/etl tests/events tests/collector tests/bulk -q --cov=etl --cov=collector --cov=bulk
python -m bulk --work-dir build/c211/bulk
python -u tests/e2e/c211_stack.py
python -X utf8 tests/e2e/c211_evidence.py
```

最后一条只复算本目录归档。上一条才会执行整链，生成 build/c211/evidence.jsonl；项目或卷已存在时中止。采集由一次性容器执行，管理队列使用合成夹具，认领上传使用最小 PDF 测试字节，仅验证接口流程。备份演练另在 scholaris-b2 项目依次执行 python scripts/stage2.py backup 和 restore，查询恢复库 out_output 行数。

在 services 目录用以下命令采集 Java 行覆盖率，需先在 Maven 本地仓库备好 JaCoCo 0.8.14 runtime。MySQL 补测使用独立测试库并按 ClaimHttpTest 的测试基类设置连接。

```powershell
$agent="$HOME/.m2/repository/org/jacoco/org.jacoco.agent/0.8.14/org.jacoco.agent-0.8.14-runtime.jar"
.\mvnw.cmd -B -ntp "-DargLine=-javaagent:${agent}=destfile=target/jacoco.exec,append=false" clean verify org.jacoco:jacoco-maven-plugin:0.8.14:report
.\mvnw.cmd -pl scholar-service -am "-Dtest=ClaimHttpTest#mysqlReturnsRetryAfterDuringSameKeyTransaction" "-Dsurefire.failIfNoSpecifiedTests=false" test
```

其余 6 项在根目录使用 python -m pytest -q 分别指定 tests/etl/test_mysql.py（ASP_ETL_NATIVE_MYSQL=1，mysqld 在 PATH）、tests/collector/test_admin_live.py（ASP_ADMIN_LIVE=1）和 tests/etl/test_output_search_live.py（ASP_SEARCH_TEST_ES 指向独占、已装 IK 的 ES 测试实例）。确认报告显示 passed，跳过项不计通过。
