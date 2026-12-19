# apps/web — 格物志 · 学术门户 UI 原型

Vue 3 + TypeScript strict + Vite，使用 Vue Router、Pinia 与 npm workspaces。
采用档案工业风，取值唯一来源为 @asp/ui-tokens；见[设计说明书](../../docs/05-构件设计/ui/UI设计说明书.md)和[视觉规范](../../docs/05-构件设计/ui/视觉规范.md)。

## 启动与构建

在仓库根执行（Node >= 20）：

- npm install：安装既有依赖。
- npm run dev：启动开发预览，默认 http://localhost:5173，以终端实际输出为准。
- npm run typecheck：类型检查。
- npm run build：类型检查与生产构建。
- npm run check:docs：文档门禁。
- npm run test --workspace @asp/web -- --run：Vitest 组件与路由冒烟测试（jsdom 环境，用例在 `src/__tests__`）。

npm run preview 预览构建产物。正式静态部署须配置 Vue Router history 回退，刷新子路由应返回入口页。

## 16 个页面

| 页面 | 路由 | 本地交互 |
| --- | --- | --- |
| 首页 | / | 关键词入口、领域与最新档案 |
| 成果档案 | /search | 查询、类型/学科/年份、排序、分页、URL 恢复及无效条件 |
| 学者目录 | /scholars | 姓名、机构与领域查询 |
| 学者门户 | /scholars/S002 | 真实接口：基础档案、panelStatus、成果列表/时间线、合作者分页与完善提示 |
| 成果详情 | /outputs/DEMO-0001 | 元信息、作者、关键词、复制引用、来源缺失与推荐状态样张 |
| 认领申请 | /claim | 真实接口：材料上传、申请快照与幂等提交；空材料进入待补件 |
| 申请反馈 | /claim/status | 真实接口：我的申请、原单补件、申诉提交与结果 |
| 门户维护 | /profile/manage | 真实接口：门户资料、可见性、完善度与关联成果；新增成果最小表单 |
| 统计分析 | /stats | 真实接口：总览、机构排名（固定快照分页）、领域趋势、合作网络/路径/中心度、预测与相关成果 |
| 采集管理 | /admin/collection | 真实接口：六态任务、新建、数据源准入校验、停止与失败重开 |
| 认领审核 | /admin/claims | 真实接口：待审核队列、申请详情、三项审核与申诉审核 |
| 数据治理 | /admin/governance | 真实接口：治理队列、影响预览与执行对照 |
| 审计记录 | /admin/audit | 真实接口：过滤分页、脱敏前后值 |
| 权限范围 | /admin/access | 真实接口：四类逻辑权限授予与撤销 |
| 登录样张 | /login | 只读演示账号、角色入口与登录结果样张 |
| 能力目录 | /docs | 对应页面与能力范围，未发布业务 API |

未知路径、未知学者和未知成果均有缺失反馈。
页面 01～11、14 与门户维护页通过网关 HTTP 访问真实接口，不直连数据库、ES 或 MQ；首页、登录与部分静态样张仍保留原型交互，不能视为业务接口验收。
已接入页面的写操作携带 `Idempotency-Key` 与当前版本，失败按 401、403、409、413、415、422 与通用错误分别呈现。
认领材料由服务端私有存储并逐次对象鉴权；审核、采集与治理变更由服务端校验权限、版本与审计，不以前端显示替代服务端鉴权。
检索条件、统计范围、相关成果深链与认领反馈的申请标识由 URL 重建；主题偏好保存在本地。

## 共用结构

- src/data/demo.ts：强类型虚构档案。
- src/views：路由级页面原型；复杂页面懒加载。
- ActionButton、PageHeading、OutputList、AdminNav、PreviewBoundary：共用行动、标题、记录、管理导航和公共状态。
- src/styles/app.css：消费项目令牌的响应式布局。
- src/composables/useTheme.ts：主题持久化、圆环揭示与减少动效降级。

## 原型验收

同业务路径可附加 uiState=loading、error、forbidden、empty 检查公共状态。
这些参数只切换样张，不是服务响应或权限控制；错误重试移除 uiState 并保留查询。
成果检索以 /search?type=paper 开始，确认分页、过滤回第一页、刷新、前进后退和非法参数。
认领反馈用申请标识参数 `/claim/status?id=...`；旧 `status` 样张参数不再驱动真实申请状态。
认证页面仍为只读演示；管理页在未登录或缺少对应权限时按服务端 401/403 展示禁止访问，不显示为无数据。

运行 npm run check:ui 前提供环境可用的 Playwright 和 Chrome，说明见 [UI 验证工具](../../tools/ui/README.md)。
Vitest 组件、路由与客户端测试已接入，E2E 仍需环境中的 Playwright/Chrome；浏览器原型验收不能替代真实接口接入测试。
截图与机器报告默认输出 build/ui；已归档证据见 [UI 原型验证报告](../../docs/06-测试/UI原型验证报告.md)。
完整设计交付见 [UI 设计入口](../../docs/05-构件设计/ui/README.md)，可直接打开离线截图浏览。
