---
id: PRM-CODEGEN-097
category: codegen
purpose: 按《bug复查记录1》修复成果检索深页与筛选、学者目录、认领申请、首页指标卡与锚点、地形交互等残余问题
version: 1.0.0
model: 未提供
owner: 吴昌骏
created: 2026-12-29
lastEvaluated: 4/5（Agent评估）
effectScore: 4/5（Agent评估）
inputs: [bug复查记录1.pdf, contracts/openapi/search.openapi.yaml, contracts/openapi/common.openapi.yaml, apps/web/src/views/SearchView.vue, apps/web/src/views/ScholarsView.vue, apps/web/src/views/ClaimView.vue, apps/web/src/views/HomeView.vue, apps/web/src/components/TerrainScene.vue, apps/web/src/components/YearHistogram.vue, services/search-service/src/main/java/com/asp/search/api/OutputSearchController.java]
outputs: [apps/web/src/views/SearchView.vue, apps/web/src/views/ScholarsView.vue, apps/web/src/views/ClaimView.vue, apps/web/src/components/TerrainScene.vue, apps/web/src/components/YearHistogram.vue, apps/web/src/styles/archive.css, apps/web/src/styles/home.css, apps/web/src/router/index.ts, apps/web/src/api/client.ts, apps/web/src/api/task.ts, contracts/openapi/search.openapi.yaml, contracts/openapi/common.openapi.yaml, contracts/openapi/search.openapi.json, specs/search/SPEC-SRCH-002-检索排序与分面规则.md, docs/05-构件设计/ui/视觉规范.md, docs/05-构件设计/ui/pages/01-成果检索页.md, docs/05-构件设计/ui/pages/02-学者检索页.md, docs/05-构件设计/ui/pages/05-认领申请页.md, docs/05-构件设计/ui/UI设计说明书.md]
relatedSpec: specs/search/SPEC-SRCH-002-检索排序与分面规则.md
notes: 1001 页以上需放宽服务端 page 窗口并同步 ES 模板 max_result_window；学科筛选改多选并保留 OR；认领证明材料按既有 SPEC 20 MB 合计上限恢复追加多份；关联成果改从目标学者 outputs 勾选
taskId: 复查记录1残余问题全面修复
group: 共同维护
stage: 代码编写第二阶段
baseline: 3bc96b0a
---

# 复查记录1残余问题全面修复

> **版本** v1.0.0　|　**日期** 2026-12-29　|　**负责人** 吴昌骏　|　**评审状态** 【未评审】
> **上游依据**：用户提交《bug复查记录1.pdf》5 页实机测试清单并要求“全部修复，部分可能刚刚已修复了则不用管”，随后追加要求 1001 页以上分页可显示、可点击、可跳页与直接访问。
> **下游文档**：[检索页文档](../../docs/05-构件设计/ui/pages/01-成果检索页.md) v1.11、[学者检索页文档](../../docs/05-构件设计/ui/pages/02-学者检索页.md) v1.6、[认领申请页文档](../../docs/05-构件设计/ui/pages/05-认领申请页.md) v1.8、[视觉规范](../../docs/05-构件设计/ui/视觉规范.md) v3.27、[SPEC-SRCH-002](../../specs/search/SPEC-SRCH-002-检索排序与分面规则.md) v1.0、`prompts/README.md`、`docs/10-过程记录/AI使用日志.md`

## 1. 使用场景

用户在 2026-12-29 实机复查后整理 5 页 bug 清单，涉及成果检索分页/年份/学科筛选、学者目录筛选与默认检索、认领申请登录门禁与材料/成果表单、首页指标卡与地形交互等。部分问题（导航失败恢复、刷新会话恢复、学者目录清空、年份范围扩展、地形绘制性能初版、页码条邻域显示）已由 PRM-CODEGEN-087～095 修复；本轮对仍存在的项逐项处理。

## 2. 提示词正文

```text
这个地方的显示还是很诡异，一般来说是显示首末两页、所在页和前后紧邻两页（首三页和末三页特殊处理）

修好后合并到develop再推送
```

并附《bug复查记录1.pdf》，随后追加：

```text
全部修复，部分可能刚刚已修复了则不用管

而且这个页码到1001以上就不会显示后面的了，只能点下一页翻页，且1000到1001页的切换直接点击1001无效只能点击下一页才能切换到1001，一并修复
```

## 3. 边界与验证

- 成果分页：服务端线性分页窗口放宽到 2,000,000 条，超过返回 `page_out_of_window`；ES 成果模板设置 `index.max_result_window=2000000`（线上已存在索引需在部署时同步该 setting）；前端深页全部展示页码、跳页输入与前后翻页均使用普通 `page` 参数，去掉游标缺失错误态。
- 检索筛选：年份直方图仅保留首末刻度并移除输入框原生“可用年份”tooltip；学科方向按大类/细分分层、支持多选 OR，`.arc-chips` 可拖动底部调整高度；首页同页锚点触发滚动，指标卡首列加宽并收紧数字字号。
- 学者目录：无关键词进入不自动填入默认姓名检索，仅保留最近成果作者速览；新增认领状态与机构多选筛选，服务端支持 `claimState=claimed|unclaimed` 并同步契约。
- 认领申请：未登录先展示登录门禁；关联成果改为从 `GET /api/v1/scholars/{id}/outputs` 勾选；证明材料支持追加多份、即时校验格式与单件 5 MB/合计 20 MB、一键清空，逐份上传。
- 地形：鼠标拖动按绕模型中心角度跟随（支持顺时针轨迹，靠中心退回水平位移），角度尺拖动期间低清预览、松手恢复全清，天线朝向与地面共用方位角。
- 验证：`npm run typecheck`、`npm run test --workspace @asp/web`（23 文件 361 项）、`npm run build`、`npm run check:docs`（1178 文件 / 164 份提示词 / 0 问题）、`services` 下 `./mvnw.cmd -pl search-service -am verify`、`git diff --check` 全部通过。