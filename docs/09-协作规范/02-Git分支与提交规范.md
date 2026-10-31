# 02 · Git 分支与提交规范

> **上游依据**：协作规范 00；当前远端默认引用为 develop。
> **下游文档**：个人 PR、阶段冻结清单、合并记录。

## 版本变更历史

| 版本 | 提交日期 | 主要编制人/审核人 | 版本说明 |
| --- | --- | --- | --- |
| v2.1 | 2026-10-21 | 吴昌骏 | 初版 |
| v2.2 | 2026-10-31 | TODO:待指派 | 取消 VS Code 提交/推送入口限制，允许 Git CLI |

## 修订记录

| 日期 | 修改人 | 说明 |
| --- | --- | --- |
| 2026-10-09 | 吴昌骏 | 统一默认分支、阶段基线、英文分支名、综合稿流程与冻结保留规则 |
| 2026-10-21 | 吴昌骏 | 明确 GitHub 为准、组长同步华为云、VS Code 提交入口、提交信息中文描述与 PR 去向 |
| 2026-10-31 | TODO:待指派 | 按用户指令允许 Git CLI 提交/推送，无需打开 VS Code；本次修改人姓名未提供 |

## 1. 分支与合并方向

图 1-1：箭头表示 PR 的内容合入方向，创建来源见下表。

```mermaid
flowchart LR
    A[个人 group-a/类型/短名] --> AS[group-a/stage-阶段]
    B[个人 group-b/类型/短名] --> BS[group-b/stage-阶段]
    AS --> I[integration/阶段]
    BS --> I
    I --> D[develop 集成]
    D --> R[release/版本]
    R --> M[master 可发布]
```

| 分支 | 从哪里建 | 合到哪里 / 谁负责 |
| --- | --- | --- |
| group-a/stage-阶段、group-b/stage-阶段 | 同一已确认 develop 基线提交 | 各组组长冻结后，整合人按讨论结论整合 |
| group-a/作用域/短名、group-b/作用域/短名 | 本组阶段分支 | PR 到本组分支（group-a 或 group-b），非作者组员评审 |
| integration/阶段 | 阶段共同基线；整合人创建 | PR 到 develop，A/B 各一名非作者复核 |
| integration/共同维护短名 | 当前 develop | 共同规范/环境维护，双方复核；不计独立对照 |
| release/版本 | 验证通过的 develop 提交 | PR 到 master；发布修改需回到集成流程 |
| hotfix/短名 | 对应待修复的受保护基线 | 仍经 integration 与评审，不直推受保护分支 |

master 是可发布分支，develop 是集成/默认分支；不另建 main。平台保护设置由有权限的维护者确认：禁止直推 master/develop、要求非作者评审、相关检查通过。文档约定不等于平台已配置保护。

## 2.5 仓库角色与远程命名

GitHub 是本项目的**主仓库**，华为云 CodeArts Repo 是**备份仓库**。所有分支创建、
拉取、PR、评审和合并均以 GitHub 为准；华为云只接收主仓库已合并提交的镜像备份。

成员本地远程统一命名如下：

| 远程名 | 用途 | 是否作为日常拉取来源 |
| --- | --- | --- |
| `origin` | GitHub 主仓库 | 是 |
| `backup` | 华为云备份仓库 | 否 |

首次配置或修正已有克隆：

```bash
git remote set-url origin https://github.com/by-be-young/academic-sharing-platform.git
git remote add backup https://codehub.devcloud.cn-north-4.huaweicloud.com/446c65e5a6a54b93a6291cb358157f1c/academic-sharing-platform.git
git fetch origin --prune
git branch --set-upstream-to=origin/develop develop
```

如果本地已有名为 `github` 的 GitHub 远程，应将它改名为 `origin`；如果已有名为
`origin` 的华为云远程，应将它改名为 `backup`，不要保留含义相反的远程名。

日常只使用主仓库：

```bash
git fetch origin
git pull --ff-only
git push -u origin <个人或阶段分支>
```

整合人完成 GitHub 合并后，再把相同分支同步到华为云：

```bash
git fetch origin
git push backup <已在 GitHub 合并的分支>
```

同步后用 `git ls-remote origin` 与 `git ls-remote backup` 核对对应分支的提交号。
禁止在两个仓库分别开发或分别合并，禁止用备份仓库的提交覆盖 GitHub 主仓库。

组员只对 GitHub 拉取与推送；华为云仓库由**组长不定时同步**，组员不直接向 `backup` 推送。

## 2.6 编辑器与提交入口

| 项 | 统一做法 |
| --- | --- |
| 编辑器 | 编辑代码与文档沿用 VS Code；提交/推送不要求打开编辑器 |
| 提交/推送 | 可使用 Git CLI 或 VS Code 内置 Git，提交前先看 `git status` 与 `git diff`；Agent 仍须获得用户授权并遵守分支与 PR 评审规则 |
| 禁止 | 直接在 GitHub 网页编辑并提交（绕过本地检查与评审，易产生冲突） |

## 2. 阶段启动与独立期

组长从同一个已确认提交创建两组阶段分支，任务卡记录完整提交号。阶段/分支名使用小写英文与连字符，如 architecture-design；命令不混用中文分支名。

独立期固定共同基线，不能每日把 develop 上另一组的新独立成果合入本组。共同基线修复须由整合人声明影响、记录基线升级与是否重做对照；已合并且不影响独立范围的更新可按任务记录同步。

## 3. 个人工作流

示例供人执行。阶段分支须已存在，按真实任务替换；Agent 未获授权不得切分支/提交/推送。

```bash
git status --short
git fetch origin
git switch group-a/stage-architecture-design
git pull --ff-only
git switch -c group-a/spec/search-facet-rules
# 开发前登记任务提示词；完成后执行相关检查
npm run check:docs
git diff --check
git add <本任务文件>
git diff --cached --stat
git commit -m "spec(search-a): 明确机构分面验收规则"
git push -u origin group-a/spec/search-facet-rules
```

PR 目标为本组阶段分支；填写 SPEC/契约、任务、提示词、实际验证和影响。前端代码另跑 typecheck/build；后端/数据面只执行已建立的检查。不能把未落地 make 命令写成全绿。

每次开工前先 `git switch develop && git pull --ff-only`，确认拿到最新基线再切回个人分支；
工作结束后向本组分支（`group-a` 或 `group-b`）创建 PR，不直接向 `develop`/`master` 提交（组长明确同意除外）。
最终如何合入 `develop` 由小组讨论后决定，不由个人直接推送。

## 4. 提交与粒度

格式 `<类型>(<作用域-组别>): <改动及目的>`；共同规范可用 collab，综合稿用 integration。类型沿用 feat/fix/docs/spec/refactor/perf/test/build/ci/chore/revert；综合稿用 `chore(integration)`，不新增非标准 merge 类型。

- **类型与作用域用英文，冒号后的描述一律用中文**；例：`docs(collab): 补齐 AI 使用记录评审规则`。
- 禁止默认提示词（如 `Update README.md`、`修改文件`、空消息）；提交后用 `git log -1` 自查。
- 小步多次提交：一次提交只对应一个可审查结果，避免几十个文件混在一次提交里。

一次提交围绕一个可审查结果；规范、契约、实现、测试、提示词与证据为同一任务时可一起提交。不要混入无关格式化/个人产物；不能为追求小提交把依赖改动拆到无法验证。

## 5. 整合、冻结与保留

1. A/B 组长各自冻结阶段提交，原始清单记录提交号、文件、提示词与自测。
2. 差异表与真实讨论决定来源及修改；整合人从共同基线创建 integration。
3. 对相容模块按依赖顺序 merge/cherry-pick；互斥方案按决策取舍，不同时拼入两套实现。记录来源提交与改写点。
4. 综合稿验证后提 PR 到 develop；A/B 非作者评审，评审人完成仓库合并，整合人负责课程提交。
5. 原始冻结引用继续保留。个人已合并分支可在确认无证据依赖后删除；阶段分支/冻结提交只有确认存在受保护归档引用后才清理，不自动删除。

共同维护无需虚构 A/B 两套版本，PR 标明任务类型；不会替代各阶段独立证据。唯一综合稿与原始证据是不同用途，归档摘要可随综合稿进入过程记录。

## 6. 冲突与回滚

共享分支只用 merge，不 rebase/force push。冲突由对应责任人一起核对 SPEC、契约和讨论结论；禁止整段丢弃另一方成果。解决后重跑受影响检查，把结论更新到 PR/交接。

未提交改动需作者确认后才能 restore/stash；已推送回滚用 revert PR；共享分支禁止 reset --hard、clean 或强推来“恢复干净”。误提交密钥立即轮换并联系负责人，单纯 revert 不足以解决泄露。

## 7. 提交前检查

- [ ] 分支/目标符合个人 → 本组 → integration → develop 流程。
- [ ] 提示词已落盘登记；任务/验证/AI 日志/交接完整。
- [ ] 核心模块有已批准 SPEC，契约变化有负责人确认。
- [ ] 无密钥、.env、原始数据、node_modules/target 或个人绝对路径。
- [ ] 相关检查有实际结果，评审意见已处理。
