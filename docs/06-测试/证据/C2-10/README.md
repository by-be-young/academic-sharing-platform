# C2-10 回归证据

- 后端：`services/mvnw.cmd -B -ntp verify` → BUILD SUCCESS，合计 132 项，0 失败、0 错误、2 跳过（admin 1、scholar 1）。各模块：admin 30、auth 12、commons 5、gateway 2、output 26、scholar 33、search 5、stats 19。
- 数据面：`python -m pytest tests/unit tests/etl tests/events tests/collector tests/bulk -q` → 184 passed、6 skipped（本机终端）。
- 前端：typecheck/build 通过；Vitest 7 文件 48 项通过。
- JaCoCo：stats 93.4%（482/516）、admin 76.9%（565/735）、scholar 76.9%（1582/2058）。
- 全栈：GitHub Actions Stage 2 verification #16（`4e5a7be8`）从零启动 13 个容器且全部健康，通过。
- 缺陷：C2-10-D01～D03 在 CI 启动阶段发现并修复，见报告第 5 节；D04 为前端合并冲突，已在 PR #52 修复。
