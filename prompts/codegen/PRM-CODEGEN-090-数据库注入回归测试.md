---
id: PRM-CODEGEN-090
category: codegen
purpose: 为数据库访问补充 SQL 注入回归测试：验证恶意标识被拒绝、恶意文本按字面值存储、认证查询使用占位符绑定
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [services/output-service/src/main/java/com/asp/output/infrastructure/persistence/JdbcOutputs.java, services/output-service/src/main/java/com/asp/output/infrastructure/persistence/JdbcCorrections.java, services/scholar-service/src/main/java/com/asp/scholar/infrastructure/persistence/JdbcProfiles.java, services/scholar-service/src/main/java/com/asp/scholar/infrastructure/persistence/JdbcScholarWrites.java, services/auth-service/src/main/java/com/asp/auth/infrastructure/JdbcAccounts.java]
outputs: [services/output-service/src/test/java/com/asp/output/infrastructure/persistence/SqlInjectionRegressionTest.java, services/scholar-service/src/test/java/com/asp/scholar/SqlInjectionHttpRegressionTest.java, services/auth-service/src/test/java/com/asp/auth/infrastructure/SqlInjectionBindingTest.java]
relatedSpec: specs/security/SPEC-SEC-001-认证鉴权与权限模型.md
notes: 覆盖输出读/纠错、学者门户写接口与认证账号查询；H2 MySQL 兼容模式与真实 HTTP 端口验证字面值存储和表结构不变，auth 侧捕获 SQL 与绑定参数确认无字符串拼接
taskId: 数据库注入回归测试
group: 共同维护
stage: 代码编写第二阶段
baseline: 44c1b279
---

# 数据库注入回归测试

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户提问“我们的数据库能不能防注入？”并授权“可以进行注入测试”，随后要求“保留在仓库”
> **下游文档**：`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

针对已上线的成果、学者门户与认证服务，固化 SQL 注入回归用例，避免后续新增查询或调整动态 SQL 时出现字符串拼接或漏绑定占位符。

## 2. 提示词正文

```text
可以进行注入测试
保留在仓库
```

## 3. 边界与验证

- `output-service`：H2 MySQL 模式加载 V1 基线与 V3 迁移，覆盖布尔注入、堆叠 DROP、UNION、注释绕过、十六进制与 SLEEP 载荷；成果读接口拒绝非法 ID，纠错写入按字面值保存且表行数不变。
- `scholar-service`：通过真实 Spring Boot HTTP 端口写入门户姓名、成果标题、摘要、关键词、期刊名与来源地址；恶意文本按字面值保存，未编码的非法来源 URL 被 400 拒绝，恶意路径 ID 返回 404。
- `auth-service`：Mockito 捕获 `JdbcAccounts` 发出的 SQL 与绑定参数，确认查询恒为 `?` 占位符、恶意用户名与哈希仅作为参数值传入。
- 验证：`output-service` 2 项、`scholar-service` 1 项、`auth-service` 2 项注册测试通过；未在真实 MySQL 实例复跑，沿用项目 H2 MySQL 兼容模式测试约定。