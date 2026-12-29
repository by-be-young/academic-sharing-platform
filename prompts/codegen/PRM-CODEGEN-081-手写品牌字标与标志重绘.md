---
id: PRM-CODEGEN-081
category: codegen
purpose: 将首页首屏品牌大字改为「格物 / 志 SCHOLARIS」两行错落排版，并按同一格式重绘标志与站点图标
version: 1.1.0
owner: 吴昌骏
model: 未提供
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/HomeView.vue, apps/web/src/styles/home.css, apps/web/public/mark.svg]
outputs: [首屏两行文字排版, mark.svg 标志重绘, favicon 与 Apple 图标, 视觉规范与素材许可清单更新]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 仅采用参考图的排版格式，不复刻手写笔迹；首页为纯文本排版，标志字形轮廓取自系统粗体并转矢量
taskId: 首屏品牌排版与标志重绘
stage: 代码编写第二阶段
group: 共同维护
baseline: 79506fbd
---

# 首屏品牌排版与标志重绘

> **版本** v1.1.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户参考图与当前要求、视觉规范 v3.21
> **下游文档**：视觉规范、素材许可清单、`apps/web/ASSETS.md`、AI 使用日志

## 实际提示词

1. 将首屏大字改为这种格式。同时重绘logo
2. （附图：上排「格物」、下排左「志」右「SCHOLARIS」的排版示意）
3. 不要完全一样啊！我只是说按照这种排版格式！！！不要用我的手写字体！！！

## 产出与验证

- 首屏 `<h1>` 以既有系统无衬线 950 字重排「格物」与「志」，英文 SCHOLARIS 用等宽 700 字重、0.34em 字号并与「志」基线对齐；纯文本实现，不使用手写字体或位图。
- 标志 `mark.svg` 由系统粗体「志」字轮廓转矢量，置于切角墨块内配信号黄圆点；favicon 16/32、apple-touch-icon、favicon.ico 由新标志导出。
- 验证：`vue-tsc --noEmit` 通过；首页/路由/导航 50 项单测通过；`vite build` 通过；1440、1024、390 宽与暗色主题截图走查无溢出。