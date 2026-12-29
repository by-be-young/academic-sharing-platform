---
id: PRM-CODEGEN-087
category: codegen
purpose: 修复页脚「图形与许可」打开 NOTICE.txt 中文乱码且页面简陋的问题：Nginx 统一声明静态文本 UTF-8，并提供与站点视觉一致的 /notice 站内页面
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [apps/web/public/NOTICE.txt, apps/web/src/components/AppFooter.vue, apps/web/src/router/index.ts, infra/deploy/nginx.conf]
outputs: [NoticeView.vue 站内许可页面, /notice 路由与页脚入口, Nginx charset utf-8 声明, notice-view.spec.ts, routes.smoke.spec.ts 规范路由清单, 线上 web 发布]
relatedSpec: docs/05-构件设计/ui/视觉规范.md
notes: 页面运行时读取站点根目录 /NOTICE.txt，不复制静态文案；Nginx charset 修复纯文本解码乱码
taskId: 图形与许可入口乱码与页面样式修复
group: 共同维护
stage: 代码编写第二阶段
baseline: bf9c52bf
---

# 图形与许可站内页与静态文本字符集修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户反馈页脚「图形与许可」点进去中文乱码，修复解码后又指出裸文本页面与站点样式相差过大
> **下游文档**：`apps/web/src/views/NoticeView.vue`、`apps/web/src/components/AppFooter.vue`、`apps/web/src/router/index.ts`、`infra/deploy/nginx.conf`、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

页脚「图形与许可」入口原先直接链接 `/NOTICE.txt`：Nginx 以 `text/plain` 返回且未声明字符集，Windows 浏览器按本地代码页解码导致中文乱码；修复解码后仍呈现无样式裸文本，与站点视觉不一致。

## 2. 提示词正文

```text
点进去乱码
...
可以是可以了，但是点进去跳出来一个这么简陋的东西很奇怪
```

## 3. 边界与验证

- Nginx `443` server 块新增 `charset utf-8;`，`NOTICE.txt` 与 HTML/CSS/JS/JSON/SVG 等静态响应统一带 `charset=utf-8`。
- 新增 `/notice` 路由与 `NoticeView.vue`：沿用站点档案工业风版式，首行拆出品牌/版本/日期，其余非空行逐条编号展示，纯 URL 行渲染为外链，读取失败时回退原始文本入口；正文运行时读取 `/NOTICE.txt`，与仓库许可清单同源。
- 页脚「图形与许可」改为 `RouterLink` 指向 `/notice`，`/NOTICE.txt` 原始文本入口保留。
- 验证：前端 21 文件 335 项单测、`vue-tsc --noEmit`、`vite build`、`npm run check:docs`；公网 Chrome 桌面 1366 与移动 375 视口点击页脚进入 `/notice`，无横向溢出，`/NOTICE.txt` 返回 `text/plain; charset=utf-8`。