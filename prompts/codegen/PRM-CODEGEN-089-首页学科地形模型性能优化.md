---
id: PRM-CODEGEN-089
category: codegen
purpose: 优化首页右侧学科地形模型的加载与切换流畅度：缓存高度场与主题色、按明暗批量绘制图元、画布分辨率跟随显示尺寸与设备像素比
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/components/terrain.ts, apps/web/src/components/TerrainScene.vue]
outputs: [apps/web/src/components/terrain.ts, apps/web/src/components/TerrainScene.vue]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 首屏 128 格地形按 16384 个四边形逐格 beginPath/closePath/fill/stroke 并逐格解析 color-mix，且画布固定 1520×1080；改为高度场与色板缓存、同色图元合并为单条路径（不使用 closePath，避免大路径下 O(n²) 开销）、画布按显示宽度×设备像素比（封顶 2 倍）适配
taskId: 首页学科地形模型性能优化
group: 共同维护
stage: 代码编写第二阶段
baseline: 867b2a93
---

# 首页学科地形模型性能优化

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈“每次进首页加载右边那个模型都挺卡的，有没有办法优化一下”
> **下游文档**：`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

首页首屏右侧「学科地形」画布在进入首页、切换学科、旋转回正时都会整幅重绘。原实现每次绘制按 128×128 网格逐格执行 `beginPath/closePath/fill/stroke`，每格还要让画布解析一次 `color-mix()` 颜色，且画布后备尺寸固定为 1520×1080，不随实际显示尺寸变化，低配机器上进入首页会明显卡顿。

## 2. 提示词正文

```text
每次进首页加载右边那个模型都挺卡的，有没有办法优化一下
```

## 3. 边界与验证

- `terrain.ts`：高度场按学科、采样密度与翻转方向缓存为 `Float32Array`，拖动与回正不再重算噪声；`color-mix` 明暗色在首次读取主题令牌时换算为 `rgb()` 并缓存，主题切换才重算；地形面片按 32 级明暗分组批量填充并描同色细边，等高线、林木、地层竖线、刻度与天线肋条合并为单条路径一次描边；批量路径用回到起点的 `lineTo` 闭合而不用 `closePath`，避免 Skia 大路径下 `closePath` 的二次开销。
- `TerrainScene.vue`：去掉画布的 `:key` 重建，画布后备尺寸按元素显示宽度 × `min(devicePixelRatio, 2)` 计算（放大态再乘 1.28），挂载及 `ResizeObserver` 尺寸变化时重设并重绘，显示尺寸为 0 时保留默认尺寸。
- 视觉：同参数下新旧实现 12 组（3 学科 × 4 角度）逐像素对比，平均通道差约 1/255，差异集中在抗锯齿边缘（差异 > 24 的通道占 1.2%–1.5%）；新旧截图并排核对地貌、等高线、林木、地基与天线形态一致。
- 验证：`npm run typecheck`、`apps/web` 内 `vitest run src/__tests__/home-terrain.spec.ts src/__tests__/routes.smoke.spec.ts`（38 项）、`npm run build` 通过；Chrome 无头 1520×1080 画布基准：整幅绘制 130–155ms → 17–18ms（首次含噪声计算 30ms），拖动帧 6–9ms → 1–1.5ms；1440×1000、DPR 1 实际首页实测画布 710×504，切换学科双帧内完成且无长任务记录。PR #115 合并入 develop（`32f5b3ab`）并按发布流程上线，入口 `assets/index-CQqfTHY5.js`；公网 1440×1000 复核画布 710×504、切换学科无长任务。
