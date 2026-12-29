---
id: PRM-CODEGEN-087
category: codegen
purpose: 修复线上偶发点击按钮不跳转、刷新后恢复的问题：前端识别懒加载分片失败并整页恢复到目标路由，部署侧保留旧哈希分片并原子替换静态目录
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/main.ts, apps/web/src/composables/viewTransition.ts, apps/web/src/components/SummaryList.vue, apps/web/src/views/ScholarsView.vue, infra/deploy/docker-compose.yml, infra/deploy/nginx.conf, infra/deploy/web.Dockerfile]
outputs: [apps/web/src/composables/navigationRecovery.ts, apps/web/src/__tests__/navigation-recovery.spec.ts, infra/deploy/publish-web.sh, docs/07-部署与运维/前端静态资源发布与恢复.md, 线上 web 发布]
relatedSpec: 无（前端发布韧性与部署方式修复，不涉及业务契约）
notes: 旧页签持有旧 index.html 时懒加载路由分片已随发布被删除导致 404 且导航静默失败；须同时保留旧 assets、原子切换 dist、并在前端恢复根因。vite:preloadError 不能 preventDefault，否则动态导入失败会被吞成 undefined 导致路由异常。
taskId: 线上偶发点击不跳转修复
group: 共同维护
stage: 代码编写第二阶段
baseline: e51b197d
---

# 前端发布分片保留与导航失败恢复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈线上偶发点击按钮无法跳转、刷新后恢复，要求排查代码与底层架构并修复
> **下游文档**：[前端静态资源发布与恢复](../../docs/07-部署与运维/前端静态资源发布与恢复.md)、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用于修复前端按内容哈希分包发布时的旧页签失效问题：发布整目录替换 `apps/web/dist` 会删除旧哈希 JS 分片，已打开页签点击懒加载路由时 `import()` 返回 404，路由导航中止且没有任何提示；刷新拿到新 `index.html` 后恢复。部署侧与前端侧需要同时修复。

## 2. 提示词正文

```text
偶发现象：有时候点击按钮无法跳转，但有时候刷新又可以了，排查一下哪些地方或是底层架构又问题
```

随后用户指示：

```text
修复吧
```

## 3. 边界与验证

- 部署侧：web 服务只读挂载宿主机 `apps/web` 目录，nginx 根目录指向挂载内 `dist`；`publish-web.sh` 将新构建与旧 `assets` 合并（同名以新构建为准，旧分片默认保留 14 天）后在同一文件系统内原子重命名切换，无需重建容器。
- 前端侧：`navigationRecovery.ts` 识别动态导入失败，`router.onError` 与 `vite:preloadError` / `unhandledrejection` 统一接管；首次失败整页打开目标路由，15 秒保护窗口内再次失败只显示刷新提示；`navigateShared` 失败走同一入口；成功导航清除标记与提示。
- 动态导入失败必须保留异常向上抛出（不 `preventDefault` `vite:preloadError`），否则 Vite 预加载辅助函数会把失败吞成 `undefined` 组件。
- 验证：前端 337 项单测通过（新增 4 项）、`vue-tsc --noEmit`、`npm run build`；本地构建上用 Playwright 注入 SearchView 分片首次 404 与持续 404，分别验证自动整页到 `/archive/outputs` 与只刷新一次后显示提示；临时目录用 Git Bash 验证 `publish-web.sh` 保留旧分片、替换 index 与清理过期文件。