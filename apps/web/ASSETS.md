# Web 视觉素材与许可清单

2026-12-25 · C2-12 · 对应 [站点声明](public/NOTICE.txt)。路径相对本文件。自建项按项目内部使用，未授予第三方再分发许可。

| 使用位置 | 可复核来源 | 使用依据 |
| --- | --- | --- |
| 首页品牌字 | [wordmark.svg](src/assets/brand/wordmark.svg)、[HomeView.vue](src/views/HomeView.vue)、[home.css](src/styles/home.css)，上排削角重体「格物」、下排「志」与 SCHOLARIS 墨块 | 2026-12-29 参考《明日方舟：终末地》工业标识排布自绘：汉字轮廓取自开源 Noto Sans SC Black（SIL OFL 1.1）并作 45° 削角转曲，英文取自系统 Bahnschrift 转曲；内联为 SVG，随 currentColor 适配主题，项目自用，不复制终末地标志 |
| 顶栏与重绘标志 | [mark.svg](public/mark.svg)，满版切角墨块内嵌套等高线方框与信号黄楔形光束 | 2026-12-29 改为无文字纯几何图形标志：由项目自绘两重等高线方框、中心白点与左下角信号黄斜向光束，与首页字标共用切角墨块和信号黄语言，用于顶栏品牌、页脚、favicon 与站点图标，项目自用 |
| 学科模型、地层、林木和仪器 | [terrain.ts](src/components/terrain.ts)、[TerrainScene.vue](src/components/TerrainScene.vue)，名称取 [demo.ts](src/data/demo.ts) | 自建 Canvas 正交投影与 SVG 标尺，未加载外部模型 |
| 分区盘、导航和工具图标 | [AppHeader.vue](src/components/AppHeader.vue)、[atlas.css](src/styles/atlas.css) | 自建 SVG 路径和 CSS 几何图形 |
| 图内点阵和切换箭头 | [app.css](src/styles/app.css) 的 plot-surface、[PlotFrame.vue](src/components/PlotFrame.vue) | 本项目 CSS 与系统字符 |
| 统计趋势与预测图表 | [TrendChart.vue](src/components/TrendChart.vue)、[ForecastChart.vue](src/components/ForecastChart.vue)、[stats.css](src/styles/stats.css) | UI-P3 自建 SVG/CSS 图形，斜纹用 SVG pattern，无位图与外部图表库 |
| 机构排名条形榜与统计面板 | [StatsPanel.vue](src/components/StatsPanel.vue)、[StatsInstitutionsView.vue](src/views/StatsInstitutionsView.vue)、[StatsOverviewView.vue](src/views/StatsOverviewView.vue) | UI-P3 自建 CSS 条形榜与占比环图例，数值随快照变化 |
| 工作台外壳与模块图形 | [WorkbenchLayout.vue](src/layouts/WorkbenchLayout.vue)、[WorkPanel.vue](src/components/WorkPanel.vue)、[ClaimQueue.vue](src/components/ClaimQueue.vue)、[workbench.css](src/styles/workbench.css) | UI-P4 自建 CSS 与内联 SVG（状态灯、进度条、影响三环、字段 diff 表），复用自绘图标，无位图与外部库 |
| 首页学科地形缩略图与占比图形 | [DisciplineThumb.vue](src/components/DisciplineThumb.vue)、[HomeView.vue](src/views/HomeView.vue)、[home.css](src/styles/home.css) | UI-P5 自建内联 SVG（三套等轴测地形，320×140 视框）与 CSS 条形/面板；复用 Icon、TypeSeal 与 ScholarAvatar，无位图、渐变与外部动画库 |
| 登录身份通行证、能力目录插画与 404 点阵 | [LoginView.vue](src/views/LoginView.vue)、[DocsView.vue](src/views/DocsView.vue)、[PlaceholderView.vue](src/views/PlaceholderView.vue)、[motion.css](src/styles/motion.css) | UI-P6 自建内联 SVG/CSS 图形（轨道、ID 核心、折线轨道、镜头与柱图、重叠缩写圈、三步轴、运行条、404 点阵与切角印章）；共享过渡使用浏览器原生 View Transitions，无位图、渐变与外部库 |
| 合作连线、节点、选中环 | [ScholarNetwork.vue](src/components/ScholarNetwork.vue) | UI-P3 升级的全 SVG 合作网络，节点错峰、焦点脉冲与路径高亮；内容随快照变化 |
| 按钮纹理、网格、点阵、等高线 | [tokens.css](../packages/ui-tokens/tokens.css) 的 action-texture、action-texture-inv、grid、dots、contour-a、contour-b | 基线 9b6da36 项目内嵌 SVG |
| 既有结果卡及旧版顶栏的图形 | [ResultCard.vue](src/components/ResultCard.vue)、[TopBarV2.vue](src/components/TopBarV2.vue) | 基线 9b6da36 项目内联 SVG |
| 线性图标集（69 个） | [icons.ts](src/components/icons.ts)、[Icon.vue](src/components/Icon.vue) | UI-P0 自绘 SVG 路径，UI-P2 补 7 个档案字段图标；24px 网格、1.5px 描边，未引用外部图标库 |
| 空状态图形（5 种） | [EmptyArt.vue](src/components/EmptyArt.vue) | UI-P0 自绘几何线条插画，未使用渐变与外部图片 |
| 档案域图形组件（占比环、年份直方图、步骤条、时间轴、类型方章、状态徽章、缩写圈） | [RingGauge.vue](src/components/RingGauge.vue)、[YearHistogram.vue](src/components/YearHistogram.vue)、[StepRail.vue](src/components/StepRail.vue)、[TimelineRail.vue](src/components/TimelineRail.vue)、[TypeSeal.vue](src/components/TypeSeal.vue)、[StatusBadge.vue](src/components/StatusBadge.vue)、[ScholarAvatar.vue](src/components/ScholarAvatar.vue) | UI-P2 自绘 SVG 与 CSS 图形，样式在 [archive.css](src/styles/archive.css)，未使用位图、渐变与外部图标 |
| 正文、标题、数字和操作符号 | 系统 UI 和等宽字体栈，见 [视觉规范](../../docs/05-构件设计/ui/视觉规范.md) | 使用操作系统字体许可，未打包或远程加载字库；品牌字标仅将 Noto Sans SC Black（SIL OFL 1.1）与 Bahnschrift 字形轮廓转为矢量路径，未分发字体文件 |
| 历史印章原图、裁切版 | [原图](src/assets/brand/logo-original.png)、[裁切版](src/assets/brand/logo.png) | b4e2ece 归档的本项目品牌，限本项目，现行顶栏与站点图标已换用新标志 mark.svg |
| 站点图标位图 | [16](public/favicon-16x16.png)、[32](public/favicon-32x32.png)、[180](public/apple-touch-icon.png)、[ICO](public/favicon.ico) | 2026-12-29 由标志 mark.svg 导出（Apple 图标为满版墨底），限本项目 |
| 首页和帮助文字 | [首页](src/views/HomeView.vue)、[导航帮助](src/components/AppHeader.vue)、[页脚](src/components/AppFooter.vue) | 本项目编写 |

## 参考范围与核查

[YHMX 程序入口](https://github.com/Yhmx6/YHMX/blob/bf356537acc4a16eaa1f3c57a5946316db4f0755/src/app.js) 将场景、导航与帮助分别组织。v3.1 同时参考该版本的 src/compass.js、src/wayfinding.css、src/scenes.js 和 src/chapters.js，自行实现分区盘、切角反馈、学科切换与转场。[MIT](https://github.com/Yhmx6/YHMX/blob/bf356537acc4a16eaa1f3c57a5946316db4f0755/LICENSE) 适用于该项目代码。其 CC BY-NC 4.0 视觉素材、文档正文及第三方字体、标志均未引入。

v3.0 核查时通过 GitHub 递归树接口取得上述版本的 416 个文件对象。对本仓库 Git 跟踪及未忽略的新文件比对 Git blob 指纹，文本额外按 LF 换行复核。逐项查看前端新增文件、静态引用、内嵌 SVG 和正文差异。指纹比对检测相同文件，片段和改写需结合来源及变更审阅。
