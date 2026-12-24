# Web 视觉素材与许可清单

2026-12-24 · 第二阶段双组整合 · 对应 [站点声明](public/NOTICE.txt) 与 [项目素材许可清单](../../docs/05-构件设计/ui/素材许可清单.md)。路径相对本文件；自建项按项目内部使用，未授予第三方再分发许可。

| 使用位置 | 可复核来源 | 使用依据 |
| --- | --- | --- |
| 品牌主标识与历史归档 | [logo.png](src/assets/brand/logo.png)、[logo-original.png](src/assets/brand/logo-original.png) | 项目品牌标识，限本项目；为视觉体系主标识 |
| 品牌辅助标记 | [mark.svg](public/mark.svg)，两个折线山脊与一轮圆日 | 项目自建 SVG，由主标识视觉体系提炼，限本项目；作为从属辅助标记保留 |
| 站点图标 | [16](public/favicon-16x16.png)、[32](public/favicon-32x32.png)、[180](public/apple-touch-icon.png)、[ICO](public/favicon.ico) | 由主标识导出，浏览器标签页与快捷方式的主图标 |
| 首页学科地形 | [TerrainCanvas.vue](src/components/TerrainCanvas.vue) 与 [contours.ts](src/lib/contours.ts) | 项目自建 Canvas/SVG 程序化图形；等值线算法按 MIT 移植并保留声明 |
| 合作网络图 | [ScholarNetworkGraph.vue](src/components/ScholarNetworkGraph.vue) | 项目自建 Canvas + SVG；节点与边来自统计服务快照 |
| 统计与详情图表 | [StatsView.vue](src/views/StatsView.vue)、[FieldForecastPanel.vue](src/components/FieldForecastPanel.vue) 等 | 项目自建 SVG/HTML，按接口返回值绘制 |
| 按钮纹理、网格、点阵、等高线 | [tokens.css](../packages/ui-tokens/tokens.css) 的纹理与等值线令牌 | 项目内嵌 SVG，含 MIT 借鉴部分，见项目许可清单 CODE-03 |
| 正文、标题、数字和操作符号 | 系统 UI、宋体和等宽字体栈，见 [视觉规范](../../docs/05-构件设计/ui/视觉规范.md) | 使用操作系统字体许可，未打包或远程加载字库 |
| 壳层、按钮与页面文案 | [AppHeader.vue](src/components/AppHeader.vue)、[AppFooter.vue](src/components/AppFooter.vue)、[HomeView.vue](src/views/HomeView.vue) | 项目编写 |

## 参考范围与核查

[YHMX 程序入口](https://github.com/Yhmx6/YHMX/blob/bf356537acc4a16eaa1f3c57a5946316db4f0755/src/app.js) 将场景、导航与帮助分别组织。本项目借鉴其 MIT 许可代码的等值线追踪、快捷键与过渡曲线实现（见项目素材许可清单 CODE-01～CODE-03），不引入其 CC BY-NC 4.0 视觉素材、文档正文及个人标识。YHMX 的 MIT 许可适用于其代码；`src/mark.svg` 等个人标识未复制进本仓库。

项目许可主清单：[docs/05-构件设计/ui/素材许可清单.md](../../docs/05-构件设计/ui/素材许可清单.md)。
