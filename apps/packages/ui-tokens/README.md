# ui-tokens — 设计令牌（唯一来源）

工业编辑风（Industrial Editorial）的**唯一视觉来源**。
规范依据：[`../../../docs/01-项目框架与架构设计.md`](../../../docs/01-项目框架与架构设计.md) §9.3 · ADR-007。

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
2. **禁止硬编码**：不允许在组件里写 `#fff500`、`12px`、`box-shadow: ...` 这类字面值；
3. **改配色改这一处**：切换备选强调色只需改 `--asp-signal`。

## 令牌分组

| 分组 | 前缀 | 说明 |
| --- | --- | --- |
| 中性色（纸/墨/线） | `--asp-paper` `--asp-panel` `--asp-sunken` `--asp-overlay` `--asp-line` `--asp-line-strong` `--asp-ink` `--asp-ink-muted` | 亮色不用纯白、暗色不用纯黑 |
| 强调色 | `--asp-signal` `--asp-signal-alt` `--asp-signal-ink` `--asp-signal-weak` | 同一时刻全站只启用一套 |
| 语义色 | `--asp-danger` `--asp-success` `--asp-verified` | `--asp-verified` 仅限「已验证 / 在线」 |
| 圆角 | `--asp-radius-sm/md/lg` `--asp-radius-pill` | 小圆角体系；**`pill` 只允许按钮与图标徽章使用** |
| 按钮 · 紧凑族 | `--asp-btn-min-width` `--asp-btn-height` `--asp-btn-padding-x` | 小胶囊 + 无描边 + 沉底块填充 |
| 按钮 · 行动族 | `--asp-action-width/height/radius/pad-x/gap/icon/dot/frame/ring`、`--asp-action-plate*`、`--asp-action-texture*` | 320×56、完全圆角、双层框、轨道 + 圆形徽章 + 波浪纹理 |
| 字体 | `--asp-font-sans` `--asp-font-mono` `--asp-font-latin` | 数字必须配合 `tabular-nums` |
| 间距/布局 | `--asp-space-1..6` `--asp-container` `--asp-container-pad` | 基准 8px |
| 动效 | `--asp-dur-*` `--asp-ease*` | 只用 `transform` / `opacity` |
| 纹理 | `--asp-contour-a` `--asp-contour-b` | 等高线背景（SVG 线条，非渐变） |
| 派生 | `--asp-hover-wash` `--asp-focus-ring` `--asp-focus-offset` | 由上述令牌派生 |
| 切换按钮 | `--asp-switch-width/height/pad/icon/thumb-w/radius/track/track-fg/thumb/thumb-fg/thumb-ring` | 滑块式切换；**轨道为中灰，刻意避开近黑** |

## 视觉红线（违反即打回）

- ❌ 卡片 / 输入框 / 标签 / 弹窗使用超过 `--asp-radius-lg`（8px）的圆角
- ❌ 胶囊形用于按钮以外的控件（圆形仅限行动按钮图标徽章、状态点、头像）
- ❌ 按钮只有**单层 1px 描边**而没有填充层（行动按钮的「双层框」是唯一允许的框线形式）
- ❌ 使用内容宽度自适应的窄按钮
- ❌ 大面积使用强调色作为背景；强调色用作正文文字色
- ❌ 渐变背景、玻璃拟态、霓虹发光
- ❌ 卡片阴影
- ❌ 通用绿色终端风 UI、赛博朋克紫蓝渐变
- ❌ 危险条纹满屏铺贴

## 按钮标准写法

### A. 行动按钮 Action Button（页面主行动）

```css
.asp-action {
  width: var(--asp-action-width);          /* 320px，窄屏 100% */
  height: var(--asp-action-height);        /* 56px */
  padding: 0 var(--asp-action-pad-x);
  border: var(--asp-action-frame) solid var(--asp-signal);   /* 外层框 */
  border-radius: var(--asp-action-radius); /* 28px = 高度一半，完全圆角 */
  box-shadow: inset 0 0 0 var(--asp-action-ring) var(--asp-signal-ink); /* 内层压印环 */
  background-color: var(--asp-signal);
  color: var(--asp-signal-ink);
  display: flex; align-items: center; justify-content: space-between;
}
/* 纹理层用 ::before + background-image: var(--asp-action-texture)，
   注意必须显式设 background-color: transparent，否则会被基类的实色底盖住 */
/* 三态：默认 = 信号态；.asp-action-plate = 石墨板态；.asp-action-quiet = 浅色态 */
```

内部三段式：`轨道（点 · 线 · 点）` ｜ `文本` ｜ `圆形图标徽章`（`--asp-action-icon`）。

### B. 紧凑按钮 Compact Button（工具区 / 导航区）

```css
.asp-btn {
  min-width: var(--asp-btn-min-width);
  height: var(--asp-btn-height);
  padding: 0 var(--asp-btn-padding-x);
  border: none;                          /* 无描边 */
  border-radius: var(--asp-radius-pill); /* 小胶囊 */
  background: var(--asp-sunken);
  color: var(--asp-ink);
  font-family: var(--asp-font-mono);
  letter-spacing: .06em;
  cursor: pointer;
}
```

## 相关文件

- 门户首页（Vue 组件）：[`../../web/src/views/HomeView.vue`](../../web/src/views/HomeView.vue)
- UI 设计交付索引：[`../../../docs/05-构件设计/ui/README.md`](../../../docs/05-构件设计/ui/README.md)
