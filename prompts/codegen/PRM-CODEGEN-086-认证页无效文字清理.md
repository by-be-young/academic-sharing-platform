---
id: PRM-CODEGEN-086
category: codegen
purpose: 移除注册页与登录页的无效说明文字，清理对应的无用样式、测试断言与 UI 文档描述
version: 1.0.0
owner: 吴昌骏
model: 未提供
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/RegisterView.vue, apps/web/src/views/LoginView.vue, apps/web/src/styles/access.css, apps/web/src/__tests__/register-view.spec.ts, docs/05-构件设计/ui/UI设计说明书.md, docs/05-构件设计/ui/pages/00-通用约定.md]
outputs: [注册页与登录页无效文字清理, access.css 无用规则移除, 注册页单测同步, UI 设计文档与通用约定同步]
relatedSpec: docs/05-构件设计/ui/pages/00-通用约定.md
notes: 仅删除说明性冗余文字，保留表单校验、占位提示、权限图例与所有交互逻辑
taskId: 认证页无效文字清理
stage: 代码编写第二阶段
group: 共同维护
baseline: bf9c52bf
---

# 认证页无效文字清理

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户界面走查截图与“这两行无效文字去除。其他无效文字也一样”
> **下游文档**：UI 设计说明书、页面通用约定、评估流水、AI 使用日志

## 实际提示词

1. 这两行无效文字去除。其他无效文字也一样

## 边界与验证

- 删除注册页左侧通行证底部说明“注册后可申请认领学者门户；管理权限由管理员按需授予。”，保留“建立通行身份”标题与权限图例。
- 删除登录页与注册页表单底部“令牌仅在当前会话内存保管 / 不保存明文密码”提示行。
- 同步删除登录页左侧说明“登录后可查看申请进度和已授权的功能。”与注册页登录后的零权限提示“新账号默认没有管理权限，如有需要请联系管理员授予。”。
- 清理 `access.css` 中仅服务上述文字的 `.access-visual-foot p`、`.access-meta`、`.access-note` 规则；保留密码规则提示 `access-hint` 与全部表单校验、交互逻辑。
- 同步注册页单测断言、UI 设计说明书与页面通用约定；以相关前端单测、`vue-tsc --noEmit`、`vite build` 与 `npm run check:docs` 验证。