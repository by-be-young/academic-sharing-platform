# UI 设计（构件设计阶段交付物）

对应任务书 二·（五）3：**UI 设计** —— 线框图/原型图、视觉规范、关键交互流程。

## 交付物索引

| 交付物 | 位置 | 状态 |
| --- | --- | --- |
| 视觉规范（配色 / 字体 / 组件风格 / 动效 / 红线） | [`视觉规范.md`](视觉规范.md)（v2.0 档案工业风） | ✅ 已定稿 |
| 设计令牌（唯一来源） | [`../../../apps/packages/ui-tokens/tokens.css`](../../../apps/packages/ui-tokens/tokens.css) | ✅ 已定稿（v2.0） |
| **组件样张**（按钮族 / 卡片 / 列表行 / 数据对比 / 状态） | [`prototype.html`](prototype.html) | ✅ 可直接打开 |
| 组件规范 · **按钮三族**（主行动 Action / 次级 Secondary / 圆形图标 Icon） | 视觉规范 §6 + [`ui-tokens/README.md`](../../../apps/packages/ui-tokens/README.md) | ✅ 已定稿 |
| **首页视觉实现（Vue）** | [`../../../apps/web/src/views/HomeView.vue`](../../../apps/web/src/views/HomeView.vue) | ✅ 已完成（待按 v2.0 复检） |
| 参考截图归档（35 张实机界面） | [`figures/ui-reference/`](figures/ui-reference/) | ✅ 已归档 |
| 其余页面线框图/原型（检索页、学者门户、成果详情、认领申请、管理后台） | 本目录 | ⏳ 待补 |
| 关键交互流程（检索过滤与分页、认领提交与审核反馈） | 见设计文档 §9.4 | ✅ 已定义 |

## 页面与路由清单（任务书要求的主要页面）

| 路由 | 页面 | 原型状态 |
| --- | --- | --- |
| `/` | 首页（平台指标 / 热门领域 / 最新成果 / 全部入口） | ✅ 原型完成 |
| `/search` | 成果检索页 | ⏳ 待补 |
| `/scholars` | 学者检索页 | ⏳ 待补 |
| `/scholars/:id` | 学者门户页 | ⏳ 待补 |
| `/outputs/:id` | 成果详情页 | ⏳ 待补 |
| `/claim` | 认领申请页 | ⏳ 待补 |
| `/stats` | 统计分析页（排行榜 / 合作网络 / 热点时序） | ⏳ 待补 |
| `/admin/collection` | 管理后台 · 采集任务管理 | ⏳ 待补 |
| `/admin/claims` | 管理后台 · 认领审核 | ⏳ 待补 |
| `/admin/governance` | 管理后台 · 去重与消歧工作台 | ⏳ 待补 |
| `/admin/audit` | 管理后台 · 审计日志 | ⏳ 待补 |

## 查看方式

**组件样张**为纯静态 HTML，直接双击打开即可（已引用 `tokens.css`，无需构建）：

```
docs/05-构件设计/ui/prototype.html
```

首页已实现为 Vue 工程（`apps/web`），不再维护独立静态原型：

```bash
cd apps/web
pnpm install     # 或 npm install
pnpm dev         # 开发服务，默认 http://localhost:5173
pnpm build       # 产出 dist/，由 Nginx 托管（见 infra/）
```

建议同时验证：亮/暗模式切换、键盘 Tab 焦点环、窄屏（< 768px）布局、
以及系统开启「减少动效」后的降级表现。

## 待补页面的原型要求

1. 每个页面必须给出：布局分区、主要组件、交互状态（空/加载/错误/无权限）；
2. 检索类页面的筛选条件必须同步到 URL Query（可分享、可回退）；
3. 必须包含 **hover 态**与**焦点态**设计（卡片无阴影、按钮无阴影，可点击暗示全靠 hover 反相与 2px 焦点环，这是可访问性验收项）；
4. 交付前对照视觉红线自查（[`视觉规范.md`](视觉规范.md) §11）。
