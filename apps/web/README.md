# apps/web — 格物志 · 学术门户 前端

Vue 3 + TypeScript strict + Vite，使用 Vue Router、Pinia 与 npm workspaces。
采用学科地形 v3.1，壳层、各域与首页按视觉规范 v3.7，取值唯一来源为 @asp/ui-tokens；见[设计说明书](../../docs/05-构件设计/ui/UI设计说明书.md)和[视觉规范](../../docs/05-构件设计/ui/视觉规范.md)。

## 启动与构建

在仓库根执行（Node >= 20）：

- npm install：安装既有依赖。
- npm run dev：启动开发预览，默认 http://localhost:5173，以终端实际输出为准。
- npm run typecheck：类型检查。
- npm run build：类型检查与生产构建。
- npm run check:docs：文档门禁。
- npm run test --workspace @asp/web -- --run：Vitest 组件与路由冒烟测试（jsdom 环境，用例在 `src/__tests__`）。

npm run preview 预览构建产物。正式静态部署须配置 Vue Router history 回退，刷新子路由应返回入口页。

## 页面与地址

入口收敛为总览、档案、统计、工作台四个主页面，子页面按域挂在主页面之下。

| 页面 | 规范路由 | 页面功能 |
| --- | --- | --- |
| 首页 | / | 品牌与检索入口、四枚快捷入口、档案概览、学科地形缩略图与最近归档卡片 |
| 成果档案 | /archive/outputs | 查询、类型/学科/年份、排序、分页、URL 恢复及无效条件 |
| 学者目录 | /archive/scholars | 姓名、机构与领域查询 |
| 学者门户 | /archive/scholars/:id | 门户、研究领域、计数与按类型分页的成果时间线 |
| 成果详情 | /archive/outputs/:id | 元信息、作者、关键词、复制引用、来源缺失与推荐状态 |
| 认领申请 | /archive/scholars/:id/claim | 提交认领及证明材料 |
| 申请反馈 | /workbench/claims | 已提交、验证中、补件、过期、挂起、待审、通过、驳回、撤销 |
| 门户维护 | /workbench/profile?scholar=学者ID | 版本化资料保存、可见性与完善提示 |
| 统计总览 | /stats/overview | 领域与年份范围、三张 KPI 块、四类成果占比环与未知项 |
| 机构排名 | /stats/institutions | 类型芯片、条形榜与表格切换、固定快照翻页 |
| 趋势与预测 | /stats/trends | 领域趋势与同比、预测斜纹柱、方法与误差对比 |
| 合作网络 | /stats/network | 学者合作网络、度中心度、合作路径与节点列表 |
| 采集管理 | /workbench/admin/collection | 状态筛选、新建、停止与失败重开 |
| 认领审核 | /workbench/admin/claims | 清单、理由、自审回避和状态冲突 |
| 数据治理 | /workbench/admin/governance | 候选比较、影响与处理意见 |
| 审计记录 | /workbench/admin/audit | 记录过滤与详情 |
| 权限范围 | /workbench/admin/access | 按账号权限查看和管理 |
| 账号登录 | /login | 深色身份通行证视觉、登录表单与已登录身份入口 |
| 能力目录 | /docs | 五域折线轨道头图与 Bento 能力卡，直达业务入口 |

主页面入口 /archive 与 /workbench 落到默认子页面；/stats 与旧 `tab=ranking|trends|network` 重定向到对应统计子页并保留其余查询。旧地址 /search、/scholars、/scholars/:id、/outputs/:id、/claim、/claim/status、/profile/manage 与 /admin/* 重定向到规范地址并保留查询参数。

未知路径、未知学者和未知成果均有缺失反馈；未知路径与未接入模块使用点阵 404 图形加三枚图形入口。
首页档案概览、学科卡、最近归档与学科地形使用静态样例，全页只在概览面板右上保留一处「静态样例」图例；学科缩略图为自绘等轴测地形，不编码业务数值。业务页面经网关访问服务，认证和写入操作以实际权限为准。
另有开发期组件样张 `/ui-kit`，用于核对图标、图形组件与动效，不进入主导航。

## 共用结构

- src/data/demo.ts：强类型虚构档案。
- src/views：路由级页面；复杂页面懒加载。
- src/router/index.ts：四个主页面与子页面路由、旧地址重定向与滚动策略。
- src/layouts：档案、统计与工作台外壳，提供面包屑、子页面导航与统计范围条；工作台桌面用左侧模块导航，窄屏改为横向胶囊条。
- ActionButton、PageHeading、OutputList、PreviewBoundary：共用行动、标题、记录和公共状态。
- SubNav、Breadcrumb：子页面导航与层级回退。
- Icon、Segmented、Chip、MeterBar、SkeletonBlock、Drawer、EmptyArt：UI-P0 基础图形组件，路径表在 src/components/icons.ts，样张见 `/ui-kit`。
- 首页组件：HomeView、DisciplineThumb、CountUp，样式在 styles/home.css；App.vue 在路由就绪并完成一次 nextTick 后同时挂载主区与页脚，首屏回顶不等待过渡。
- 统计域组件：TrendChart、ForecastChart、StatsPanel、ScholarNetwork，样式在 styles/stats.css，范围状态在 composables/useStatsScope.ts。
- 工作台域组件：WorkPanel、ClaimQueue、WorkbenchLayout 与各模块视图，样式在 styles/workbench.css，含状态灯、进度条、影响三环与字段 diff 表。
- 共享元素过渡：composables/viewTransition.ts 在成果方章与学者头像处接入 `output:<id>`、`scholar:<id>` 共享键，styles/motion.css 定义 `asp-shared` 380ms 形变与根快照淡入淡出；不支持 View Transitions 或减少动效时直接导航。
- 次级页面：LoginView 身份通行证、DocsView 能力目录 Bento 卡与 PlaceholderView 404/未接入页，样式在各视图 scoped CSS。
- src/styles/app.css：消费项目令牌的响应式布局；home.css、archive.css、stats.css、workbench.css 与 motion.css 分别承载首页、档案域、统计域、工作台域与共享过渡样式。
- src/composables/useTheme.ts：主题持久化、圆环揭示与减少动效降级。
- src/composables/scroll-lock.ts：浮层打开期间锁定页面滚动并补偿滚动条宽度。

## C2-12 视觉和交互验收

在根目录运行 `npm run build` 后执行 `node tools/ui/check-atlas.cjs`。脚本使用外部 Playwright 和 Chromium，可通过 ASP_PLAYWRIGHT_MODULE 与 ASP_CHROME_EXECUTABLE 指定。生产包由临时本地服务提供，脚本拦截网关请求，覆盖失败、部分成功与四档视口，截图写入 build/ui。脚本同时核对旧地址重定向、首屏与滚动触发数字递增后的 CLS、首页快捷入口不裁切与跨页过渡的布局偏移（CLS 不超过 0.02），结果写入 build/ui/walkthrough.json；首页整页截图按 `home-<宽度>[-dark].png` 输出。

按 `G` 打开分区盘，方向键选择、回车进入、Esc 关闭。按 `?` 查看帮助，按 `/` 聚焦检索，按 `T` 切换主题。输入时暂停全局快捷键。
聚焦图框后按左右键，或在图面横滑。首页可拖动模型或角度尺调整方位，点刻度切换学科，双击回正。窄屏保留底栏与折叠菜单。详见[素材许可](ASSETS.md)和[视觉规范](../../docs/05-构件设计/ui/视觉规范.md)。

## 历史原型与状态预览

同业务路径可附加 uiState=loading、error、forbidden、empty 检查公共状态。
这些参数只切换样张，不是服务响应或权限控制；错误重试移除 uiState 并保留查询。
成果检索以 /archive/outputs?type=paper 开始，确认分页、过滤回第一页、刷新、前进后退和非法参数。

旧版 npm run check:ui 面向原型样张，说明见 [UI 验证工具](../../tools/ui/README.md)。
Vitest 已列入开发依赖。浏览器验收另需 Playwright 和 Chrome。
截图与机器报告默认输出 build/ui；已归档证据见 [UI 原型验证报告](../../docs/06-测试/UI原型验证报告.md)。
完整设计交付见 [UI 设计入口](../../docs/05-构件设计/ui/README.md)，可直接打开离线截图浏览。

## C2-09 认领与管理工作台

经网关登录后进入认领、反馈和五个管理页面。上传会发送真实文件，操作由服务端核验权限。安装数据面测试依赖后从仓库根运行 `python scripts/generate_workbench.py` 生成客户端。验证见[前端验收](../../docs/10-过程记录/交接/C2-09-A组前端验收.md)。
