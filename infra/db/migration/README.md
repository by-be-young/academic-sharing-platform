# 数据库迁移

本目录保存**全库基线**迁移，是 36 表事实源的唯一建库入口。开发编排另设一次性 `flyway` 服务，在 MySQL 健康后建立并校验 `flyway_schema_history`。

| 文件/服务 | 作用 | 说明 |
| --- | --- | --- |
| `V1__baseline.sql` | 建库基线 | MySQL 8.0.45 实跑零错误；36 表、267 列、30 CHECK；不得直接改历史基线，变更走新版本 |
| `V3__admin_governance_state.sql` | 管理状态增量 | 创建 `adm_governance_state`，与成果服务的 V3 属于不同脚本目录 |
| 开发编排 `flyway` | 建立迁移历史 | `flyway/flyway:10-alpine`，`baselineOnMigrate=true`、`baselineVersion=1`；空卷由 MySQL 入口先执行 V1，再由 Flyway 记录 BASELINE 1；已有历史时校验并执行尚未应用的增量 |

## 执行规则

1. 空库先执行基线；Flyway 以 `baselineOnMigrate=true`、`baselineVersion=1` 建立 `flyway_schema_history` 的 BASELINE 记录；已有库由 Flyway 校验历史，基线版本一致后只执行后续增量。
2. 现有学者与成果服务增量位于 `services/<service>/db/migration/`，只允许创建/修改**本域前缀**的表：`sch_`、`out_`、`clm_`、`col_`、`sys_`、`sta_`。
3. 跨域 DDL、表结构重命名、枚举扩展先更新数据库设计说明书与 SPEC，再由数据库负责人合并到基线；不在服务启动时隐式建表。
4. 迁移脚本只前进不后退；回滚用新迁移或备份恢复，不写 `undo` 脚本。
5. 每个脚本在空库与已有库各执行一次，记录命令、退出码、表数/列数/约束数与 `flyway_schema_history` 结果。

## 本地与云端

- 本地开发：Compose 的 MySQL 数据卷为空时自动执行 `V1__baseline.sql`；MySQL 健康后 `flyway` 服务记录 BASELINE 1 并执行本目录的 V3。已有卷用 `down -v` 重建前确认数据可丢弃。
- 本机 MySQL：按 `docs/07-部署与运维/README.md` §4.1 手工执行。
- [联调](../../compose/stage2/compose.yaml)和 [ECS](../../deploy/docker-compose.yml) 使用 MySQL 空卷初始化脚本，按挂载顺序执行基线、学者 V2、管理 V3、成果 V3。两份 V3 通过不同的挂载文件名排序，不能合入同一个 Flyway 扫描目录。已有卷重启不会补跑这些脚本。
- 实测（2026-11-30）：`flyway info` 显示 V1 Pending；以 `baselineOnMigrate=true` 执行 `migrate` 后，`flyway_schema_history` 写入 `version=1, type=BASELINE, success=1`，再次 `migrate` 输出 `Schema is up to date`。

## 变更记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-30 | 吴昌骏 | 建立迁移目录说明，统一全库基线与服务增量口径 |
| 2026-11-30 | 吴昌骏 | 补 Compose `flyway` 一次性服务与 BASELINE 1 实测结果 |
| 2026-12-29 | 吴昌骏 | 说明开发编排的 V3 迁移及联调和 ECS 的初始化顺序 |
