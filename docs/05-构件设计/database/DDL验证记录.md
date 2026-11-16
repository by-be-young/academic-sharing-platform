# DDL 实跑验证记录

| 项 | 内容 |
| --- | --- |
| 验证对象 | `sql/V1__init_schema.sql`（24 张表、217 个字段） |
| 执行时间 | 2026-11-16 |
| 执行环境 | 本机 MySQL **9.4.0**（`D:\MySQL`），临时库 `asp_ddl_check`，验证后已删除 |
| 执行账号 | 临时账号 `ddlcheck`（仅该库权限） |
| 结论 | **通过**：24 表全部建成，无语法错误；主键、唯一键、索引、默认值、事务行为均符合预期 |

> 说明：目标环境是 MySQL 8.0，本机为 9.4。语法与结构验证有效；8.0 特有行为（如 `mysql_native_password` 认证插件）不在本次范围。

## 一、执行结果

| 检查项 | 期望 | 实测 | 结论 |
| --- | --- | --- | --- |
| 表数量 | 24 | **24** | ✅ |
| 无主键的表 | 0 | **0** | ✅ |
| 字段总数 | 217 | **217** | ✅ |
| JSON 字段 | 10 | **10** | ✅ |
| 唯一键（不含 PK） | 18 | **18** | ✅ |
| 索引总数（含 PK） | — | **68** | ✅ |
| 字符集 / 排序规则 | utf8mb4 / utf8mb4_0900_ai_ci | 一致 | ✅ |
| 建表语句报错 | 0 | **0**（`exit=0`） | ✅ |

## 二、功能验证

| # | 验证内容 | 语句 | 结果 |
| --- | --- | --- | --- |
| 1 | 默认值生效 | `INSERT INTO sch_institution (id,name,name_norm) VALUES (1,'测试大学','测试大学')` | `deleted=0`、`version=0`、`created_at` 自动填充 ✅ |
| 2 | 类型默认值 | `INSERT INTO out_output (id,output_type,title,doi) VALUES (10,'paper','测试论文','10.1234/test')` | `date_precision='day'`、`deleted=0`、`version=0` ✅ |
| 3 | 主表 + 扩展表一对一 | `INSERT INTO out_paper (output_id,venue,citation_count) VALUES (10,'测试期刊',5)` 后 JOIN | 联接成功，`venue` 正确 ✅ |
| 4 | 唯一约束生效 | 重复插入相同 `doi` | 报 `ERROR 1062 … for key 'out_output.uk_output_doi'` ✅（符合预期） |
| 5 | 事务与回滚 | `START TRANSACTION; UPDATE …; ROLLBACK` | 回滚后数据未变 ✅ |

## 三、未覆盖项

| 项 | 原因 | 建议 |
| --- | --- | --- |
| MySQL 8.0 精确行为 | 本机只有 9.4 | 实现阶段在 RDS for MySQL 8.0 或 Docker `mysql:8.0` 上再跑一次 |
| 大数据量导入（100 万级） | 未造数据 | 实现阶段用批量插入压测索引与写入耗时 |
| 字符集极端场景（emoji、生僻字） | 未测 | 需要时补 `utf8mb4` 四字节字符用例 |
| 外键约束 | 设计上不建物理外键 | 引用完整性由应用层保证，不在 DDL 层验证 |

## 四、复现命令

```powershell
# 1) 建临时库与账号（root 执行一次）
CREATE DATABASE IF NOT EXISTS asp_ddl_check CHARACTER SET utf8mb4;
CREATE USER IF NOT EXISTS 'ddlcheck'@'localhost' IDENTIFIED BY 'DdlCheck#2026';
GRANT ALL PRIVILEGES ON asp_ddl_check.* TO 'ddlcheck'@'localhost';

# 2) 执行 DDL
$env:MYSQL_PWD="DdlCheck#2026"
Get-Content .\sql\V1__init_schema.sql -Raw -Encoding utf8 |
  & "D:\MySQL\bin\mysql.exe" -u ddlcheck --default-character-set=utf8mb4 asp_ddl_check

# 3) 校验
& "D:\MySQL\bin\mysql.exe" -u ddlcheck -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='asp_ddl_check';" asp_ddl_check

# 4) 清理
& "D:\MySQL\bin\mysql.exe" -u ddlcheck -e "DROP DATABASE asp_ddl_check;"
```
