---
id: PRM-CODEGEN-035
category: codegen
purpose: 在代码第二阶段 B 组独立分支上参照 YHMX 的 MIT 代码与结构收口全站前端视觉与交互，并回填视觉规范 v3.0
version: "1.0.0"
model: "Claude Opus 5.5 (Antigravity)"
owner: 王立斌
created: "2026-12-22"
lastEvaluated: "2026-12-22"
effectScore: 4
inputs: [共享任务台账 C2-12, docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md §6 C2-12, docs/05-构件设计/ui/视觉规范.md v2.2, apps/AGENTS.md, apps/web/README.md, apps/packages/ui-tokens/tokens.css, apps/web/src/**, YHMX @ bf356537acc4a16eaa1f3c57a5946316db4f0755 的 LICENSE、NOTICE.txt 与 src/altitude.js、src/app.js]
outputs: [apps/packages/ui-tokens/tokens.css, apps/web/src/App.vue, apps/web/src/components/*, apps/web/src/composables/*, apps/web/src/lib/*, apps/web/src/router/index.ts, apps/web/src/styles/*, apps/web/src/__tests__/*, NOTICE, docs/05-构件设计/ui/素材许可清单.md, docs/05-构件设计/ui/视觉规范.md, docs/06-测试/C2-12前端统一优化测试报告.md, docs/10-过程记录/交接/C2-12-20261222-交接.md]
relatedSpec: docs/05-构件设计/ui/视觉规范.md、docs/05-构件设计/ui/UI设计说明书.md
notes: 只借鉴 YHMX 的 MIT 代码与结构；CC BY-NC 4.0 的场景图、模型渲染图、海报、截图与 README/指南正文一律不复制；YHMX 名称与标识不进入界面。不改契约、SPEC、DDL 与页面业务字段，不引入需要密钥的第三方服务。
taskId: "C2-12"
group: "B"
stage: "代码编写第二阶段"
baseline: "94f1667"
---

# B 组 C2-12 前端统一优化与 YHMX 借鉴

在独立分支 `feature/frontend/c2-12-b`（基线 `group-b/stage2-code` @ `94f1667`，已包含 C2-08、C2-09 真实接口接入）上，把 16 个具名页面收为一套统一的整站体验。

## 任务

1. 核许可：读取 YHMX 的 `LICENSE`（MIT）与 `NOTICE.txt`，区分可复用的代码（JS/CSS/着色器/程序化几何/交互逻辑）和不得复制的 CC BY-NC 素材与正文；在 `docs/05-构件设计/ui/素材许可清单.md` 和根 `NOTICE` 逐项登记。
2. 全局壳层：按“门户 / 学者 / 管理”三个分区重做导航（分区切换 + 分区内页签、窄屏底部分区栏与抽屉），统一页脚、路由过渡、亮/暗主题、版面栅格与字号阶梯，全部取值收回 `tokens.css`。
3. 画布视觉层：移植 YHMX `traceContours` 的等值线追踪思路，建立共用画布基座（DPR 适配、尺寸监听、主题取色、减弱动效），首页地形与统计页网络图共用同一套绘制与交互方式；加载、空态、失败态共用一个状态组件。
4. 交互与可访问性：全局快捷键分发（忽略修饰键、输入法合成与可编辑区，Esc 先关浮层再失焦）、`?` 快捷键说明面板、分区内上一页/下一页、横向手势翻页、焦点可见、`prefers-reduced-motion`。
5. 移除 C2-08/C2-09 接入后已过时的“全部为虚构样例”横幅与“未连接业务服务”页脚说明；首页仍使用静态样例的区域保留明确标注。
6. 回填 `docs/05-构件设计/ui/视觉规范.md` 为 v3.0，写明相对 v2.2 的差异与保留项；补测试报告、交接单、AI 日志与评估记录。

## 约束

- 不改后端契约与业务字段；不直连数据库/ES/MQ；不引入新的运行时依赖与需要密钥的服务。
- 组件保留中文职责注释，TS strict；复用 `ActionButton`、`StatePanel`、`PageHeading` 等既有组件。
- 移植的 MIT 代码在文件头保留 YHMX 版权与许可声明。
- 验证：`npm run typecheck`、`npm run build`、`npm run test --workspace @asp/web`、`npm run check:docs`、`npm run check:ui`、`git diff --check`；未执行项注明原因。
