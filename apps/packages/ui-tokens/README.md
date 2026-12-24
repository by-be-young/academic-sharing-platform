# ui-tokens — 设计令牌（唯一来源）

**学科地形 v3.0** 的唯一视觉来源。
规范依据：[`视觉规范.md`](../../../docs/05-构件设计/ui/视觉规范.md) · ADR-007。

## 用法

```html
<html data-theme="light">
  <link rel="stylesheet" href="apps/packages/ui-tokens/tokens.css">
</html>
```

- `data-theme="light | dark"` —— 亮暗双模式，默认跟随 `prefers-color-scheme`，可手动切换并持久化；
- **动效不做手动开关**：等高线漂移、入场揭示等动画一律尊重系统的 `prefers-reduced-motion`，开启减少动效时自动关闭。

## 消费规则

1. **只消费不重定义**：`apps/web` 与 `apps/admin-web` 不得覆盖令牌值，只能使用 `var(--asp-*)`；
2. **禁止硬编码**：不允许在组件里写 `#ffd600`、`52px`、`box-shadow: ...` 这类字面值；
3. **改配色改这一处**：切换强调色只需改 `--asp-signal` 及其派生三档。

## 令牌分组

| 分组 | 前缀 | 说明 |
| --- | --- | --- |
| 中性色（纸/墨/线） | `--asp-paper` `--asp-panel` `--asp-sunken` `--asp-overlay` `--asp-line` `--asp-line-strong` `--asp-ink` `--asp-ink-muted` | 亮色 `#f3f3f0/#ffffff`、暗色 `#0b0c0d/#142f35`，图形和焦点用 `--asp-coast` |
| 信号黄 | `--asp-signal`（#ffd600）`--asp-signal-deep` `--asp-signal-soft` `--asp-signal-ink` `--asp-signal-wash` | 全站唯一行动色；三档 + 底纹；兼容别名 `--asp-signal-weak` |
| 语义色 | `--asp-info` `--asp-accent-lime` `--asp-danger` `--asp-success` `--asp-verified` | 信息蓝 #2660ce、荧光黄绿 #cedc46、危险 #e5484d |
| 圆角 | `--asp-radius-sm/md/lg`（6/12/20px）`--asp-radius-pill`（9999px）`--asp-radius-circle` `--asp-radius-input` | **面板 12px，图框 20px，按钮胶囊** |
| 切角 | `--asp-cut-sm/md/lg` `--asp-corner-len/gap/w` | 仅标签与角标，不用于按钮 |
| 按钮 · 主行动 | `--asp-action-min-width/min-height/pad-x/gap/rail-min/dot/icon/frame/ring/radius`、`--asp-action-*` 三态 | 200×52、胶囊、双层框、轨道 + 圆形徽章 |
| 按钮 · 次级 | `--asp-btn-min-width/height/padding-x/radius` | 胶囊，高 40 |
| 圆形图标 | `--asp-icon-btn` | 32px 圆形，仅关闭/关注/展开 |
| 组件尺寸 | `--asp-topbar-h` `--asp-rail-w` `--asp-queue-w` `--asp-row-h` `--asp-card-num-h` `--asp-card-media` `--asp-progress-h` `--asp-input-h` `--asp-grid-col-gap` | 64px 顶栏、280px 分类栏、56px 行高 |
| 字体/字阶 | `--asp-font-sans/mono/latin`、`--asp-fs-display/h1/h2/h3/body/meta/nano`、`--asp-tracking-*` | 数字必须 `tabular-nums`；Display 用 `clamp()` |
| 间距/布局 | `--asp-space-1..6` `--asp-container` `--asp-container-pad` | 基准 8px，容器 1280 |
| 动效 | `--asp-dur-fast/base/slow/reveal/ambient` `--asp-ease*` | 只用 `transform` / `clip-path` / `opacity` |
| 纹理 | `--asp-grid` `--asp-scanline` `--asp-dots` `--asp-contour-a/b` `--asp-lattice` | 全部为线条，无渐变填充 |
| 派生 | `--asp-hover-wash` `--asp-focus-ring` `--asp-focus-offset` `--asp-card-selected` | 由上述令牌派生 |
| 分段控件 | `--asp-switch-width/height/pad/icon/thumb-w/radius/track/thumb/...` | 直角轨道 + 方形滑块，与按钮胶囊区分 |

## 视觉红线（违反即打回）

- ❌ 卡片 / 面板 / 表格 / 分类块 / 弹窗使用任何圆角（必须 0）
- ❌ 按钮 / 下拉 / 搜索框 / 顶部分类标签页使用直角或切角（必须胶囊 `9999px`）
- ❌ 标签与角标使用胶囊（小面积保持直角或单端切角 6px）
- ❌ 阴影用于层级（`box-shadow` 只允许焦点环与内压印线）
- ❌ 大面积强调色背景；强调色用作正文文字
- ❌ 渐变背景、玻璃拟态、霓虹发光
- ❌ 按钮宽度小于高度 × 2.2（近方形按钮）
- ❌ 线性细描边图标原样使用（须实心化或加粗至 3px）
- ❌ 通用绿色终端风、赛博朋克紫蓝、危险条纹满屏铺贴

## 按钮标准写法

### A. 主行动按钮 Primary Action（页面唯一主行动）

```css
.asp-action {
  display: inline-flex;
  align-items: center;
  gap: var(--asp-action-item-gap);
  height: var(--asp-action-min-height);      /* 52px */
  min-width: var(--asp-action-min-width);    /* 200px */
  padding: 0 8px 0 var(--asp-action-pad-x);  /* 右留 8px 给圆形徽章 */
  border: var(--asp-action-frame) solid var(--asp-action-signal-frame);   /* 外 2px 墨黑 */
  border-radius: var(--asp-action-radius);   /* 9999px，胶囊 */
  box-shadow: inset 0 0 0 var(--asp-action-ring) var(--asp-action-signal-ring); /* 内压印环 */
  background-color: var(--asp-action-signal-bg);   /* #ffd600 */
  color: var(--asp-action-signal-fg);             /* #111 */
}
/* 三态：默认 = 信号态；.is-plate = 石墨板态（#111 底 + 白胶囊框）；
   hover 时背景换 --asp-action-signal-bg-hover，不放大、不加阴影 */
```

内部三段式：`轨道（点 · 线 · 点，min-width: --asp-action-rail-min）` ｜ `文本` ｜ `圆形徽章`（`--asp-action-icon`，黑底黄箭头，占右侧）。

### B. 次级按钮 Secondary

```css
.asp-btn {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  min-width: var(--asp-btn-min-width);
  height: var(--asp-btn-height);              /* 40px */
  padding: 0 8px 0 var(--asp-btn-padding-x);
  border: 1px solid var(--asp-line-strong);
  border-radius: var(--asp-btn-radius);       /* 9999px */
  background: var(--asp-panel);
  color: var(--asp-ink);
}
/* 变体：.is-dark（#111 底 + 白线 + 白字）、.is-ghost（透明 + 细线） */
```

### C. 圆形图标按钮

直径 `--asp-icon-btn`（32px），`border-radius: 50%`，1px 线框；仅用于关闭（✕）、关注、展开、返回。

## 兼容与迁移

- 变量名保持 v1.0 前缀（`--asp-*`），仅取值与新增，旧组件无需改名即可获得新观感；
- 废止项：`--asp-action-cut`（按钮切角）已设为 0 并停止使用；`--asp-btn-cut` 已移除；
- 新增项：`--asp-signal-deep/soft/wash`、`--asp-info`、`--asp-accent-lime`、`--asp-grid`、`--asp-scanline`、`--asp-dots`、`--asp-cut-*`、`--asp-corner-*`、`--asp-fs-*`、`--asp-card-*`。

## 相关文件

- 视觉规范：[`视觉规范.md`](../../../docs/05-构件设计/ui/视觉规范.md)
- 组件样张：[`prototype.html`](../../../docs/05-构件设计/ui/prototype.html)
- 门户首页：[`../../web/src/views/HomeView.vue`](../../web/src/views/HomeView.vue)
