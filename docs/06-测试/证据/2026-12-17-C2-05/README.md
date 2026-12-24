# C2-05 验证证据

- 日期：2026-12-17 17:49:04 +08:00
- 分支：`B-C2-05`；验证时 HEAD：`c8f9d7d60a2b239a79f257cf63ba584dc0bc717d`
- 实现提交：`1703131dcff3c80d5731c7568b3ebc3d4cfc665b`
- 验证程序：[scripts/check-c2-05.mjs](../../../../scripts/check-c2-05.mjs)
- 执行命令：`node scripts/check-c2-05.mjs --html <报告路径> --png <截图路径> --browser <本机 Edge/Chrome 可执行文件>`；浏览器路径由运行时提供，不写入仓库
- 结果：`PASS`。Maven `BUILD SUCCESS`；`scholar-service` 33 项测试通过、0 失败、0 错误、1 项 MySQL 专属用例跳过；`commons` 5 项通过；C2-05 HTTP 8 个必需场景全部通过。
- 证据文件：[验证报告](./check-c2-05-01.html)、[验证截图](./check-c2-05-01.png)
- 环境边界：HTTP 测试使用 H2 MySQL 模式、认证替身与 ES 替身；真实 MySQL 并发命名锁、真实网关/ES 联调及 C2-08 前端接入未在本轮执行。
- 关联交接：[C2-05 交接](../../../10-过程记录/交接/C2-05-20261216-B组交接.md)
