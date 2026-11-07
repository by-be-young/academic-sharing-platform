# TASK-architecture-001 · A组架构调研交接

> **上游依据**：[任务卡](../任务/TASK-architecture-001-A组架构调研.md)、[报告入口](../../04-架构设计/README.md)。
> **下游文档**：本组阶段评审、正式系统架构设计说明书及独立ADR。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v1.0 | 2026-11-07 | Codex；张曹远臻授权，非作者复核未进行 | 记录调研交付、可复现检查及发布边界 |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-11-07 | Codex；授权人张曹远臻 | 完全授权编制与新分支提交推送；本对话不记入提示词；按要求移除本次新增占位，保留原有记录 |

## 1. 当前状态与产出

当前分支为 `group-a/architecture/research-report`，起点 `ed91ac4c3556c47b8ddc3783d0efb611ae724d25` 与远端develop一致，开始时工作区干净。未读取B组未冻结成果，未修改业务代码、SPEC或契约。精确模型标识未提供，执行工具为Codex、Git、Python、XeLaTeX与Poppler。

| 产出 | 内容 |
| --- | --- |
| [架构调研报告](../../04-架构设计/架构调研报告.md) | 五个平台、16项一手资料、两类成熟架构、九维比较、七服务映射、ADR论据及故障验证计划 |
| [LaTeX](../../04-架构设计/架构调研报告.tex)与[PDF](../../04-架构设计/架构调研报告.pdf) | 课程模板、A组既有岗位、三行版本表、目录、全边框表格；v1.2同版派生 |
| [生成脚本](../../../scripts/build-architecture-research.py) | 复用公共转换器，按本报告配置成员、日期、外部链接 |
| 关联文档 | 架构/现状导航、文档与脚本入口、任务/过程索引；澄清已确认统计访问及一期ECS边界 |
| [AI日志](../AI使用日志.md) | 本次授权、来源研究、验证与提示词例外；无新增PRM或提示词评分 |

## 2. 可复现验证

在仓库根生成LaTeX和检查文档；进入 `docs/04-架构设计` 编译两遍。渲染图为临时检查产物，不提交。

```bash
python scripts/build-architecture-research.py
npm run check:docs
git diff --check
```

```bash
xelatex -interaction=nonstopmode -halt-on-error 架构调研报告.tex
xelatex -interaction=nonstopmode -halt-on-error 架构调研报告.tex
```

| 检查 | 实际结果 |
| --- | --- |
| `python scripts/build-architecture-research.py` | 退出0，Markdown派生同版LaTeX |
| 最终XeLaTeX两遍 | 均退出0，18页A4；未缺字、未Overfull；保留既有宏包/字体/书签及长表提示 |
| PDF逻辑与视觉 | 18页均有文本、16项引用齐全、22个外部URL链接；逐页检查无裁切/重叠/缺字；参考孤字修复后重验末两页 |
| `npm run check:docs` | 退出0，251个文本文件、46份既有提示词，0问题；无新增提示词 |
| `git diff --check` | 退出0；本次新增占位文本扫描为0 |
| 未执行 | 前端/Maven构建、业务测试、压测和恢复演练；仅文档和排版变更，无对应业务实现 |

默认沙箱首次XeLaTeX遇MiKTeX注册表权限错误，授权提升后成功；文档检查首次发现缺交接和正则误报，均已修复。上述检查不表示业务或性能验收，也不构成人工技术审核。

## 3. 发布与接续边界

按主题分项提交到用户指定的新分支，推送至 `origin`，以Git日志及远端引用为发布证据；不合并、不强推、不向develop/master或备份仓库发布。授权人只登记张曹远臻，不代签非作者复核或架构技术决策。

2026-11-07 实际完成的主题提交：

| 提交 | 内容 |
| --- | --- |
| `85991f5` | 报告Markdown/LaTeX/PDF、可复现排版脚本及任务留痕 |
| `a237132` | 共同架构与现状导航的既有约束澄清 |
| `b5185de` | 文档、任务与过程索引同步 |

`git push -u origin group-a/architecture/research-report`退出0，新分支已建立跟踪关系；`git ls-remote --heads origin group-a/architecture/research-report`返回 `b5185de468a2567b8adddf86eb607652e3a119af`，与本地HEAD一致。本条记录另作一笔后续提交并推送，其提交号由分支日志追溯。内容提交后文档门禁仍为251个文本文件、46份既有提示词、0问题；工作区检查无新增占位，`prompts/`相对输入基线无差异。

本次仅交付调研材料，未执行来源准入、采集、云资源采购、CodeArts图源建模、Word转换、课堂提交、阶段冻结或双组讨论。接续时先按任务卡核对输入和范围，正式系统设计/ADR沿用现有SRS及SPEC；不要将研究建议直接当成新业务规则。
