# UI 原型验证与图示导出

本目录仅验证前端交互、布局与设计资产，不替代业务、安全或性能测试。
Node >= 20；复用项目 npm 工作区。Playwright 由运行环境提供，当前不用于项目依赖安装。

## 环境与执行

1. 另一个终端在仓库根执行 npm run dev，等待本地地址可访问。
2. 提供可用的 Playwright 模块。默认解析本地 playwright 包；环境已有工具包时，用 ASP_PLAYWRIGHT_MODULE 指向其模块入口。
3. 默认使用 Windows 标准安装位置的 Chrome；其他系统或浏览器用 ASP_CHROME_EXECUTABLE 指定。未指定可执行文件时，非 Windows 使用 Playwright 自带浏览器。
4. 执行 npm run check:ui，报告和截图默认写入 build/ui。
5. 执行 node tools/ui/render-design.cjs，将九份 SVG 导出到同目录的 PNG。

| 环境变量 | 用途 | 默认 |
| --- | --- | --- |
| ASP_PLAYWRIGHT_MODULE | 环境提供的 Playwright 模块入口 | playwright |
| ASP_CHROME_EXECUTABLE | 本地 Chrome 可执行文件 | Windows 标准 Chrome 路径；其他系统为 Playwright 默认 |
| ASP_UI_BASE_URL | 已启动原型地址 | http://127.0.0.1:5173 |
| ASP_UI_ARTIFACTS | 验收报告和截图目录 | build/ui |

环境变量只在运行时配置，不将个人机器路径写入源码。
缺少 Playwright 或浏览器时，应先由本机环境提供对应工具；不得将该项报告为已通过。

## 实际检查

16 个页面在 360、768、1280、1920、2560px 下检查整页溢出；再检查 16 页的 1280px 暗色布局，共 96 次。
交互覆盖查询和 URL 历史、非法参数、材料限制、任务控制、审核依据与自审/并发冲突、
快照缺失/失败、治理影响、审计筛选、申请反馈、维护重置、登录样张、主题和手机菜单。
脚本断言页面异常与业务 /api/ 请求均为零，导出 report.json 和清除焦点、回到页首的截图。

这不是完整浏览器矩阵，也不是正式业务用例自动化。Chrome 版本由实际运行写入报告；
不能用某个本地旧版浏览器代替 SRS 冻结时最近两稳定版的验收。
