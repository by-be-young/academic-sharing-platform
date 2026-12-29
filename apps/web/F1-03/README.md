---
id: PRM-CODEGEN-049
category: codegen
taskId: F1-03
version: "1.0.0"
model: Codex GPT-6
created: "2026-12-25"
reviewStatus: 已登记评审人吴昌骏
---

读取docs/00-课程要求/04-代码编写/04-测试与修复第一阶段分工安排.md，处理缺陷 02、03、04、08、09、10：修复首页最近归档、学科条件可见与清除、深分页 nextCursor、年份倒置提示、复制引用与成果补充信息展示，补齐前端测试并保持样例标识清晰。

npm run typecheck --workspace @asp/web；npm run test --workspace @asp/web；npm run build --workspace @asp/web；浏览器复测六项缺陷并截图

## F1-03 复测与交接

2026-12-25，基线 `a954f03`。Edge 无头浏览器加载本地 Vite 前端，临时代理向公网网关 `124.70.96.229` 发起匿名 HTTPS 请求，测试代理单独跳过自签证书校验。截图保留页面状态，未部署前端或修改证书配置。

| 缺陷 | 路径与操作 | 预期和实测一致 | 截图 |
| --- | --- | --- | --- |
| 02 | `/` 查看最近归档 | 三条静态样例无详情链接，保留浏览论文入口 | [归档](02.png) |
| 03 | `/search?q=SYNTHETIC&field=0812&sort=recency&type=paper` 点击清除学科 | 零命中时显示 0812，清除后保留关键词、发表时间排序和论文类型，恢复结果。首页学科卡标明样例，无筛选链接 | [首页](03-home.png) · [清除前](03-selected.png) · [清除后](03-cleared.png) |
| 04 | `/search?q=SYNTHETIC&page=1000` 连续点下一页两次，再回上一页并刷新 | 共 10436 项，1000、1001 页各 10 项，按详情 ID 比对重复 0 项。游标请求 HTTP 200，1002 页可达，返回并刷新后 1001 页 ID 和顺序一致 | [1000 页](04-1000.png) · [1001 页](04-1001.png) |
| 08 | `/search?q=SYNTHETIC&yearFrom=2025&yearTo=2020` 将起始年改为 2018 | 40001 显示年份范围提示，修正后自动查询 HTTP 200 | [提示](08.png) · [修正](08-fixed.png) |
| 09 | `/outputs/1000013807237910828` 点击复制引用 | 读回剪贴板包含合成样例标记、作者、标题、期刊、2018 和 DOI，页面提示成功 | [复制](09.png) |
| 10 | 同一论文下滚到补充信息 | supplement 返回 200，展示研究贡献、来源链接、自动生成及合成数据来源声明 | [补充](10.png) |

### 验证与 AI 使用记录

Codex GPT-6 根据 PRM-CODEGEN-049 修改 `src/views/{Home,Search,Output}View.vue`、`src/components/OutputList.vue`、`src/styles/app.css`、`src/api/{client,contract}.ts` 和 `src/__tests__` 中的 routes.smoke、search-view、detail-views 测试。仓库根运行以下检查。

- `npm run typecheck --workspace @asp/web` 通过。
- `npm run test --workspace @asp/web` 通过，9 个文件、45 个测试。覆盖缺失游标、剪贴板拒绝、空补充字段、危险链接协议和补充请求失败。
- `npm run build --workspace @asp/web` 通过。
- `git diff --check` 通过。

Agent 自评 4/5。初次截图脚本读取重定向响应体中断，修正后完整重跑。分工限定仅改 apps/web，提示词和验证证据随此记录交接。已登记评审人吴昌骏、整合与发布后复核。共享台账、仓库级日志和 PR 未更新。
