# apps/web — 格物志 · 学术门户前端

Vue 3 + TypeScript + Vite。设计令牌来自工作区包 `@asp/ui-tokens`（唯一来源），
视觉规范见 [`../../docs/01-项目框架与架构设计.md`](../../docs/01-项目框架与架构设计.md) §9.3。

## 运行

**推荐在仓库根目录执行**（npm workspaces，依赖统一安装一次）：

```bash
npm install       # 仓库根目录
npm run dev       # → http://localhost:5173
npm run build     # 类型检查 + 产出 apps/web/dist
npm run preview   # 预览构建产物
npm run typecheck # 仅类型检查
```

也可以只在本目录内操作：`cd apps/web && npm install && npm run dev`。

需要 Node ≥ 20（见根目录 `.nvmrc` / `engines`）。

开发服务器把 `/api` 代理到 `http://localhost:8080`（网关），与生产环境同构；
后端未启动时前端页面仍可正常浏览，只是接口请求会失败。

## 目录结构

```text
src/
├── main.ts                  # 应用入口：注入令牌样式、主题、路由、v-reveal 指令
├── App.vue                  # 外壳：载入信号条 + 滚动进度 + 顶栏 + 视图 + 页脚
├── router/index.ts          # 路由表（与设计文档 §9.2 一一对应）
├── styles/app.css           # 页面级样式（只消费令牌，不重定义）
├── components/
│   ├── ActionButton.vue     # 行动按钮（三态 + 三种尺寸 + 可选路由跳转）
│   ├── SwitchToggle.vue     # 滑块式切换按钮
│   ├── SectionHead.vue      # 区块标题（编号 ｜ 竖线 ｜ 标题 ｜ 引导线 ｜ 右侧插槽）
│   ├── CountUp.vue          # 数字滚动（tabular-nums）
│   ├── ScrollProgress.vue   # 顶部滚动进度条
│   ├── AppHeader.vue        # 顶栏导航
│   └── AppFooter.vue        # 页脚
├── composables/
│   ├── useTheme.ts          # 亮暗主题（localStorage 持久化 + 跟随系统）
│   └── useScrollProgress.ts # 滚动进度 / 已滚动标记 / UTC 时钟
├── directives/reveal.ts     # v-reveal：方向性裁剪揭示
├── data/home.ts             # 首页静态内容（待接入后端接口）
└── views/
    ├── HomeView.vue         # 首页（已完成）
    └── PlaceholderView.vue  # 未实现页面的占位视图
```

## 按钮使用约定

两族按钮的完整规范见设计文档 §9.3.7，代码里只用 `ActionButton`：

| 场景 | 用法 |
| --- | --- |
| 页面主行动（检索、开始认领） | `variant="signal"`（黄） |
| 并列按钮中的对比项 | `variant="plate"`（深灰） |
| 单个按钮且无需强调 | `variant="quiet"`（浅灰，默认） |
| 卡片内 / 列表行内 | `size="xs"` |
| 顶栏等受限处 | `size="sm"` |

**摆放**：位于矩形容器内时统一放**右下角**，即把按钮放进 `.action-row`（右对齐、自动顶到底部）；
多个按钮放**同一行**。

```vue
<div class="action-row">
  <ActionButton to="/scholars" variant="plate" text="先看看门户" />
  <ActionButton to="/claim" variant="signal" text="开始认领" />
</div>
```

## 两个必须注意的实现约束

1. **`v-reveal` 不能用 IntersectionObserver**：入场动效用 `clip-path` 实现，而元素自身带
   `clip-path` 时 Chromium 会把它判定为「与视口不相交」，回调永不触发（动画死锁）。
   `src/directives/reveal.ts` 因此改用 `getBoundingClientRect()` 做位置判断。
2. **行动按钮的纹理层要清掉基类底色**：`ActionButton` 复用 `.btn::before` 画波浪纹理，
   必须显式写 `background-color: transparent`，否则会被基类的实色底盖成黑底。

## 视觉红线（PR 会被打回）

无渐变、无玻璃拟态、无卡片阴影、无超范围圆角、胶囊形只用于按钮与圆形图标徽章；
强调色只作信号（不得作正文文字色）；所有颜色/圆角/间距必须来自令牌，禁止硬编码。
