# UI 设计（A 组构件设计成果）

对应任务书二（五）2 与构件设计提交要求二（二）。
风格为档案工业风：编辑式排版、冷白纸面、墨黑面板、信号黄、等宽编号、直角容器与胶囊操作。

## 交付索引

| 材料 | 入口 | 状态 |
| --- | --- | --- |
| UI 设计说明书 | [Markdown](UI设计说明书.md)、[LaTeX](UI设计说明书.tex)、[PDF](UI设计说明书.pdf) | v1.2，技术稿完成；TODO:待人工审核 |
| 视觉规范 | [视觉规范](视觉规范.md) | v2.1，仅描述项目设计语言 |
| 设计令牌 | [tokens.css](../../../apps/packages/ui-tokens/tokens.css) | 唯一取值来源 |
| 六类线框与三张架构/流程图 | [可编辑 SVG 与 PNG](figures/design/) | 9 份，源文件保留 |
| 完整交互原型 | [Vue 工程说明](../../../apps/web/README.md) | 16 个具名页面，无业务占位页 |
| 离线页面浏览 | [UI原型浏览.html](UI原型浏览.html) | 29 张桌面、手机、主题、分析和状态样张 |
| 组件样张 | [prototype.html](prototype.html) | 原生 HTML，可查看主题、表单和行内反馈 |
| 机器验证 | [UI 原型验证报告](../../06-测试/UI原型验证报告.md) | 96 次布局检查和关键交互，真实边界已注明 |
| 提交说明与自查 | [提交材料](提交材料/README.md) | 人工转 Word、工具认可和阶段评审据实待办 |

## 查看与复现

仓库根执行 npm install、npm run dev。所有人物与成果均为虚构样例；
预览不采集、不上传、不提交真实申请、不授权、不执行治理写入。
16 页涵盖首页、检索、学者目录与门户、成果详情、认领及反馈、门户维护、统计、五类管理/辅助工作区和登录/能力目录。
公共状态使用 uiState=loading、error、forbidden、empty 参数；具体 URL 与交互见前端 README。

npm run check:ui 与 node tools/ui/render-design.cjs 的环境要求见 [tools/ui](../../../tools/ui/README.md)。
文档排版由 python tools/ui/build-report.py 从 Markdown 和课程模板重建；在本目录用 XeLaTeX 编译两遍，临时文件放 build/ui/latex。
离线浏览为截图与组件参考，完整业务交互仍需启动 Vue 工程；原型工具形式的教师认可 TODO:待确认。

## 范围边界

这是 A 组 UI 技术交付，不代表后端业务、权限安全、性能、完整浏览器矩阵、人工复核或课程平台提交已通过。
未产生 A/B 阶段合并、互评、会议或签字证据；相关真实阶段材料由团队统一完成。
