---
id: PRM-CODEGEN-081
category: codegen
purpose: 按参考排版格式与《明日方舟：终末地》工业标识语言，重绘首页首屏竖排品牌字标、无文字图形标志与图标
version: 1.4.0
owner: 吴昌骏
model: 未提供
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/src/views/HomeView.vue, apps/web/src/styles/home.css, apps/web/src/assets/brand/wordmark.svg, apps/web/public/mark.svg]
outputs: [首屏内联 SVG 竖排字标 wordmark.svg, mark.svg 无文字图形标志重绘, favicon 与 Apple 图标, 视觉规范与素材许可清单更新]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 只借鉴参考图的排版格式与终末地标志的工业标识气质，不复刻手写笔迹，也不复制终末地字形或标志；首屏字标汉字轮廓取自开源 Noto Sans SC Black 并削角转曲、英文取自系统 Bahnschrift 转曲；站点标志为项目自绘无文字嵌套等高线方框与信号黄楔形光束几何图形
taskId: 首屏品牌排版与标志重绘
stage: 代码编写第二阶段
group: 共同维护
baseline: 79506fbd
---

# 首屏品牌排版与标志重绘

> **版本** v1.4.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 已提交评审
> **上游依据**：用户参考图与当前要求、视觉规范 v3.25
> **下游文档**：视觉规范、素材许可清单、`apps/web/ASSETS.md`、`apps/web/public/NOTICE.txt`、AI 使用日志

## 实际提示词

1. 将首屏大字改为这种格式。同时重绘logo
2. （附图：上排「格物」、下排左「志」右「SCHOLARIS」的排版示意）
3. 不要完全一样啊！我只是说按照这种排版格式！！！不要用我的手写字体！！！
4. emm效果不是非常好，参考一下《终末地》的logo吧
5. logo太丑，不要用文字做logo
6. 好丑啊你能不能有点审美

## 产出与验证

- 首屏 `<h1>` 改为内联 SVG 竖排字标 `src/assets/brand/wordmark.svg`：上排极重削角「格物」，下排「志」在左、右下角为右上切角墨块，墨块左上点缀信号黄方块并在底部嵌强压缩粗体 SCHOLARIS；汉字轮廓取自 Noto Sans SC Black（SIL OFL 1.1）并做 45° 削角转曲，英文取自系统 Bahnschrift 转曲，随 `currentColor` 与 `--asp-signal` 适配明暗主题。
- 标志 `public/mark.svg` 重做为无文字嵌套等高线徽记：满版右上切角墨块内两重居中白色方形等高线框（外框内缩 8、线宽 7，内框内缩 20、线宽 7，中心 4 单位白点），左下角信号黄锐角楔形斜向切入至中心白点；不含任何文字字形，favicon 16/32、apple-touch-icon、favicon.ico 重新导出。
- 验证：`vue-tsc --noEmit` 通过；首页/路由/导航 50 项单测通过；`vite build` 通过；`npm run check:docs` 通过；1440、1024、390 宽与暗色主题截图走查无溢出，页头标志在明暗主题与 16–180px 各尺寸下清晰可辨。
