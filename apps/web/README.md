# apps/web — 格物志 · 学术门户

Vue 3 + TypeScript strict + Vite，使用 Vue Router、Pinia 与 npm workspaces。
采用档案工业风，取值唯一来源为 @asp/ui-tokens；见[设计说明书](../../docs/05-构件设计/ui/UI设计说明书.md)和[视觉规范](../../docs/05-构件设计/ui/视觉规范.md)。

## 启动与构建

在仓库根执行（Node >= 20）：

- npm install：安装既有依赖。
- npm run dev：启动开发预览，默认 http://localhost:5173，以终端实际输出为准。
- npm run typecheck：类型检查。
- npm run build：类型检查与生产构建。
- npm run check:docs：文档门禁。

npm run preview 预览构建产物。正式静态部署须配置 Vue Router history 回退，刷新子路由应返回入口页。

## 16 个页面

| 页面 | 路由 | 本地交互 |
| --- | --- | --- |
| 首页 | / | 关键词入口、领域与最近归档。最近归档与成果检索共用网关数据 |
| 成果档案 | /search | 网关关键词、类型/领域/机构多选、年份区间、排序、分面与分页 |
| 学者目录 | /scholars | 网关姓名、机构与领域查询，A 组阶段基线尚缺后端学者检索 |
| 学者门户 | /scholars/:id | 基础档案、面板状态、成果筛选、时间线与独立辅助区域 |
| 成果详情 | /outputs/:id | 四类详情、署名、关键词、来源、推荐及局部失败重试 |
| 认领申请 | /claim | 三步表单、材料元信息校验、申请预览 |
| 申请反馈 | /claim/status | 已提交、验证中、补件、过期、挂起、待审、通过、驳回、撤销 |
| 门户维护 | /profile/manage | 信息与关联维护样张、本地预览与刷新恢复 |
| 统计分析 | /stats | 范围、快照状态、四类分布、固定排名、网络筛选、路径与热点样张 |
| 采集管理 | /admin/collection | 状态筛选、新建、停止与失败重开预览 |
| 认领审核 | /admin/claims | 清单、理由、自审回避和状态冲突 |
| 数据治理 | /admin/governance | 候选比较、影响与处理意见预览 |
| 审计记录 | /admin/audit | 固定操作样张过滤与详情 |
| 权限范围 | /admin/access | 四类逻辑权限只读说明 |
| 登录 | /login | 网关登录、退出和站内回跳，实际认证联调依赖 C1-02 |
| 能力目录 | /docs | 对应页面与能力范围，未发布业务 API |

未知路径、学者和成果均有缺失反馈。真实请求页面显示网关结果和追踪 ID。其他原型页面保留虚构样例横幅。
认领文件只保留名称与大小，不读取或上传内容。审核、采集和治理预览不更改公开档案，也不生成真实授权或审计。
大部分操作在离开页面或刷新后清空；检索条件和申请反馈样张状态保存在 URL，主题偏好保存在本地。
统计机构表、路径和热点为独立固定设计样张，页面明确区分其数据范围；不要混入真实统计。

## 共用结构

- src/data/demo.ts：强类型虚构档案。
- src/views：路由级页面原型；复杂页面懒加载。
- ActionButton、PageHeading、OutputList、AdminNav、PreviewBoundary：共用行动、标题、记录、管理导航和公共状态。
- src/styles/app.css：消费项目令牌的响应式布局。
- src/composables/useTheme.ts：主题持久化、圆环揭示与减少动效降级。

## C1-07 验收

在仓库根执行 `npm run test --workspace @asp/web -- --run`。浏览器测试执行 `npm run test:e2e --workspace @asp/web`，可通过 `ASP_CHROME_EXECUTABLE` 指向已安装的 Chrome，也可为 Playwright 安装 Chromium。连接隔离网关时设置 `ASP_C107_LIVE=1` 和 `ASP_GATEWAY_URL`。开发期由 Vite 代理，部署默认使用同源 API，可在前端模块加载前注入 `window.__SCHOLARIS_RUNTIME__.gatewayBase`。

服务、复现命令和交付证据见 [C1-07 交接](../../docs/10-过程记录/交接/C1-07-20261207-交接.md)。

## 原型验收

样例页面支持 `uiState` 状态预览。认领反馈可用 `/claim/status?status=rejected` 检查样例。运行 `npm run check:ui` 前启动 Vite，见 [UI 验证工具](../../tools/ui/README.md)。
截图与机器报告默认输出 build/ui；已归档证据见 [UI 原型验证报告](../../docs/06-测试/UI原型验证报告.md)。
完整设计交付见 [UI 设计入口](../../docs/05-构件设计/ui/README.md)，可直接打开离线截图浏览。
