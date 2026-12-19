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
| 认领申请 | /claim | 三步表单、材料元信息校验、申请预览 |
| 申请反馈 | /claim/status | 已提交、验证中、补件、过期、挂起、待审、通过、驳回、撤销 |
| 门户维护 | /profile/manage | 真实接口：门户资料、可见性、完善度与关联成果；新增成果最小表单 |
| 统计分析 | /stats | 真实接口：总览、机构排名（固定快照分页）、领域趋势、合作网络/路径/中心度、预测与相关成果 |
| 采集管理 | /admin/collection | 状态筛选、新建、停止与失败重开预览 |
| 认领审核 | /admin/claims | 清单、理由、自审回避和状态冲突 |
| 数据治理 | /admin/governance | 候选比较、影响与处理意见预览 |
| 审计记录 | /admin/audit | 固定操作样张过滤与详情 |
| 权限范围 | /admin/access | 四类逻辑权限只读说明 |
| 登录样张 | /login | 只读演示账号、角色入口与登录结果样张 |
| 能力目录 | /docs | 对应页面与能力范围，未发布业务 API |

未知路径、未知学者和未知成果均有缺失反馈。
页面 01～04、06 与门户维护页通过网关 HTTP 访问真实接口，不直连数据库、ES 或 MQ；首页与页面 05、07～10 仍保留静态样例/本地交互。
静态样例页与本地预览不建立登录会话、对象权限或真实持久化；认领文件只保留名称与大小，不读取或上传内容。
已接入页面的写操作携带 `Idempotency-Key` 与当前版本，失败按 403、409、422 与通用错误分别呈现。
检索条件、统计范围与相关成果深链保存在 URL，主题偏好保存在本地。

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
认领反馈用 status 参数，如 /claim/status?status=rejected；真实审核历史与业务状态尚未接入。

运行 npm run check:ui 前提供环境可用的 Playwright 和 Chrome，说明见 [UI 验证工具](../../tools/ui/README.md)。
Vitest 组件与路由测试已接入，E2E 仍需环境中的 Playwright/Chrome；浏览器原型验收不能替代 C2-08 的真实接口接入测试。
截图与机器报告默认输出 build/ui；已归档证据见 [UI 原型验证报告](../../docs/06-测试/UI原型验证报告.md)。
完整设计交付见 [UI 设计入口](../../docs/05-构件设计/ui/README.md)，可直接打开离线截图浏览。
