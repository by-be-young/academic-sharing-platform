---
id: PRM-CODEGEN-048
category: codegen
purpose: 将 develop 前端整体切换为 A 组实现并沿用主分支背景底色与信号黄
version: "1.0.0"
model: Doubao Work Agent
owner: 吴昌骏
reviewer: 吴昌骏
reviewStatus: 待人工复核
created: "2026-12-25"
lastEvaluated: "2026-12-25"
effectScore: 4
inputs: ["apps/web@aab2487", "apps/packages/ui-tokens@aab2487", "develop@c4158a25 背景底色与信号黄"]
outputs: ["apps/web", "apps/packages/ui-tokens", "apps/web/public/mark.svg", "docs/06-测试/C2-12前端统一优化测试报告.md"]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 仅保留主分支背景底色 #f3f3f0/#0b0c0d 与信号黄 #ffd600/#f0c400/#ffe94d；其余页面、组件、样式与令牌取 A 组 aab2487，信号黄上的文字色仍取 A 组 #122e32。
---

按用户“除了背景底色、提示色的黄色色号之外，全采用 A 组前端到 develop”的要求，将 `apps/web` 与 `apps/packages/ui-tokens` 整体恢复为 A 组 `aab2487` 的前端实现，移除只在 B 组前端使用的组件、组合式函数、数据与测试；在 A 组令牌上仅替换亮暗背景底色与信号黄三档及底纹色，站点标记的日轮同步改为信号黄，更新入口页主题色、令牌说明和 C2-12 测试报告中已删除源码文件的链接。验证类型检查、前端构建、A 组 38 项 Vitest 与文档链接检查，不改变后端、数据面与用户未提交文件。