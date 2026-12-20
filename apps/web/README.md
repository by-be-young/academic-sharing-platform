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
| 学者门户 | /scholars/:id | 门户、研究领域、计数与按类型分页的成果时间线 |
| 成果详情 | /outputs/DEMO-0001 | 元信息、作者、关键词、复制引用、来源缺失与推荐状态样张 |
| 认领申请 | /claim | 三步表单、材料元信息校验、申请预览 |
| 申请反馈 | /claim/status | 已提交、验证中、补件、过期、挂起、待审、通过、驳回、撤销 |
| 门户维护 | /profile/manage?scholar=学者ID | 版本化资料保存、可见性与完善提示 |
| 统计分析 | /stats | 输入领域代码，按年份与机构查看总览、排名、趋势和预测；填入学者 ID 后查询网络、中心度与路径 |
| 采集管理 | /admin/collection | 状态筛选、新建、停止与失败重开预览 |
| 认领审核 | /admin/claims | 清单、理由、自审回避和状态冲突 |
| 数据治理 | /admin/governance | 候选比较、影响与处理意见预览 |
| 审计记录 | /admin/audit | 固定操作样张过滤与详情 |
| 权限范围 | /admin/access | 四类逻辑权限只读说明 |
| 登录样张 | /login | 只读演示账号、角色入口与登录结果样张 |
| 能力目录 | /docs | 对应页面与能力范围，未发布业务 API |

未知路径、未知学者和未知成果均有缺失反馈。
全部人物、机构、成果和操作均为明确标记的虚构样例；没有登录会话、对象权限、网关业务客户端或真实持久化。
认领文件只保留名称与大小，不读取或上传内容。审核、采集和治理预览不更改公开档案，也不生成真实授权或审计。
大部分操作在离开页面或刷新后清空；检索条件和申请反馈样张状态保存在 URL，主题偏好保存在本地。
统计机构表、路径和热点为独立固定设计样张，页面明确区分其数据范围；不要混入真实统计。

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
Vitest 已列入开发依赖。浏览器验收另需 Playwright 和 Chrome。
截图与机器报告默认输出 build/ui；已归档证据见 [UI 原型验证报告](../../docs/06-测试/UI原型验证报告.md)。
完整设计交付见 [UI 设计入口](../../docs/05-构件设计/ui/README.md)，可直接打开离线截图浏览。

## C2-09 认领与管理工作台

经网关登录后进入认领、反馈和五个管理页面。上传会发送真实文件，操作由服务端核验权限。安装数据面测试依赖后从仓库根运行 `python scripts/generate_workbench.py` 生成客户端。验证见[前端验收](../../docs/10-过程记录/交接/C2-09-A组前端验收.md)。
