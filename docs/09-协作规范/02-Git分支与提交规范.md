# 02 · Git 分支与提交规范

> 目标：所有人在同一条轨道上协作，不互相踩脚，历史可回溯。

## 1. 分支模型

```mermaid
flowchart LR
    M["master<br/>可发布 · 答辩演示"] --- D["develop<br/>集成分支 · 默认分支"]
    D --- I["integration/阶段名<br/>大组合并稿（唯一提交入口）"]
    I --- A["group-a/*<br/>A 组独立产出"]
    I --- B["group-b/*<br/>B 组独立产出"]
    A --- A1["group-a/feat/search-facet"]
    B --- B1["group-b/feat/search-institution-filter"]
    R["release/1.0"] -.从 develop 切.-> D
    R -.发布后合回.-> M
```

| 分支 | 用途 | 谁能推 |
| --- | --- | --- |
| `master` | **可发布分支**：答辩 / 演示用；只接受 `release/*` 或评审通过的合并 | ❌ 禁止直推 |
| `develop` | **集成分支（仓库默认分支）**：日常集成，个人分支 → 本组阶段分支 → `integration/*` 都汇到这里 | ❌ 禁止直推，走 PR |
| `integration/<阶段名>` | **大组合并稿**：整合人把 A/B 两版合并后的唯一提交入口 | ✅ 仅大组总负责人（整合人） |
| `group-a/*`、`group-b/*` | 两个小组各自的独立产出分支 | ✅ 本组成员 |
| `hotfix/*` | 紧急修复 | ✅ 在 `develop` 上开，仍需 1 人评审 |

> **分支命名**：本仓库的实际默认分支为 **`master`**（沿用平台初始化的名字），
> 规范中所有"主分支"一律指 `master`，**不要**另建 `main`，避免两个名字并存。
> 平台侧请把**默认分支设为 `develop`**，新克隆的仓库会直接落在集成分支上。

> 组织方式与合并规则见 [`00-课程分组与双小组合并机制.md`](./00-课程分组与双小组合并机制.md)。
> **注意**：`group-a/*`、`group-b/*` 在阶段结束后**保留不删**，它们是"两组独立产出"的留档证据。

## 2. 分支命名

格式：`<组别>/<类型>/<简短英文描述>`，全小写，用连字符分隔。

| ✅ 好 | ❌ 差 | 说明 |
| --- | --- | --- |
| `group-a/feat/search-facet-filter` | `myBranch`、`test123` | 看不出做什么、也看不出是哪个组 |
| `group-b/fix/claim-review-permission` | `fix/张三的bug` | 不要用中文与人名 |
| `group-a/spec/etl-dedup-rules` | `SPEC` | 没有描述 |
| `integration/architecture-design` | `merge1` | 合并分支要写清阶段名 |

**同时只保留 1–2 个在做的分支**。本组分支合进 `integration/*` 后可删；用于阶段产出的分支要**保留到阶段结束**（作为过程证据）。

## 3. 提交信息（Conventional Commits）

### 格式

```text
<类型>(<范围-组别>): <一句话说清做了什么>
```

### 类型表

| 类型 | 什么时候用 |
| --- | --- |
| `feat` | 新增功能 |
| `fix` | 修缺陷 |
| `docs` | 只改文档 |
| `spec` | 改/加 SPEC 规范 |
| `refactor` | 重构，行为不变 |
| `perf` | 性能优化 |
| `test` | 只加/改测试 |
| `build` | 构建脚本、依赖 |
| `ci` | CI/CD 配置 |
| `chore` | 杂项（格式化、清理） |
| `revert` | 回滚某次提交 |

### 常用范围（scope）

`search` `etl` `collector` `portal` `claim` `stats` `admin` `auth` `gateway` `web` `admin-web` `infra` `spec` `docs` `collab`

### 例子对比

| ✅ 好 | ❌ 差 |
| --- | --- |
| `feat(search-a): 支持机构分面过滤` | `更新` |
| `feat(search-b): 支持机构分面过滤与结果缓存` | `fix bug` |
| `fix(claim-a): 修复重复提交认领申请` | `改了下文档` |
| `docs(collab): 补充缺陷报告模板` | `spec` |
| `spec(etl-b): 新增去重算法规范 SPEC-ETL-002` | |
| `merge(integration): 合并 A/B 两版检索分面设计，采纳 B 版缓存策略` | |

### 提交粒度

- **一次提交只做一件事**。改功能和改格式请分成两次提交；
- 不要出现"巨型提交"（一次改了 200 个文件），评审人会直接退回；
- 但也不要"每写一行提交一次"——完成一个可运行的小步骤就提交；
- 提交信息写**为什么**，代码本身已回答**是什么**。

## 4. 日常标准流程

```bash
# ① 每天开工先同步 develop
git checkout develop
git pull

# ② 切到本组阶段分支，把它更新到最新
git checkout group-a/stage-架构设计
git merge develop          # 或 git rebase develop（见 §6）

# ③ 切到个人分支开发（没有就先建）
git checkout group-a/feat/search-facet-filter
git merge group-a/stage-架构设计   # 把本组最新进展合进来

# ④ 开发，随时小步提交
git add src/main/java/.../FacetController.java
git commit -m "feat(search-a): 新增机构分面聚合接口"

# ⑤ 推送（第一次用 -u 绑定远端）
git push -u origin group-a/feat/search-facet-filter

# ⑥ 去平台开 PR，目标分支选【本组阶段分支】group-a/stage-架构设计
```

> **不要**把个人分支直接 PR 到 `develop`。个人 → 本组阶段分支 → （阶段末）`integration/*` → `develop`，三层不能跳。

### 推送前自查（每条都要过）

```bash
make lint        # 静态检查
make test        # 相关测试
git status       # 确认没有多余文件（尤其是 .env、data/raw 大文件）
git diff --cached --stat   # 再看一眼改了什么
```

**提交前必须确认没有把密钥、`.env`、原始抓取数据、`node_modules`、`target/` 提交进去。**

## 5. 遇到冲突怎么办

```bash
# ① 拉取最新 develop 后合并
git checkout feat/search-facet-filter
git merge develop

# ② 终端会列出冲突文件，逐个打开，搜索 <<<<<<< 标记
#    手动决定保留哪些行，删掉 <<<<<<< / ======= / >>>>>>> 三行标记

# ③ 处理完，测试还能跑
make test

# ④ 标记已解决并完成合并
git add <冲突文件>
git commit -m "chore(search): 合并 develop 并解决分面接口冲突"
git push
```

**冲突处理原则**：

- 不确定怎么合 → **不要瞎猜**，找对方一起看；
- 合并后必须重新跑一次测试，因为合并可能引入逻辑冲突（Git 不会报错的那种）；
- 绝不为了省事把对方代码整段删掉。

## 6. merge 还是 rebase？

| 场景 | 用 |
| --- | --- |
| 把 develop 更新合进自己的分支 | 都可以。个人偏好 `merge`，简单不出错 |
| 提交历史乱了、想整理成一条线 | `rebase`（**只对还没被别人拉取过的分支用**） |
| 分支已经被别人拉过（已开 PR 且有人看过） | **只能用 `merge`**，rebase 会让人无法同步 |

## 7. 禁止事项

| ❌ 禁止 | 为什么 | 正确做法 |
| --- | --- | --- |
| 直接 push 到 `master` / `develop` | 绕过评审与 CI | 开 PR |
| `git push -f` 到共享分支 | 会抹掉别人已拉取的提交 | 用 `git revert` 产生"反向提交" |
| 提交 `.env`、密钥、证书 | 安全事故，且历史里删不干净 | 用环境变量，参考 `.env.example` |
| 提交大文件（数据集、日志、镜像） | 仓库膨胀 | 原始数据放 `data/raw/`（已 gitignore）或 OBS |
| 一次提交混入多个不相关改动 | 无法评审、无法回滚 | 拆成多次提交 |
| 提交半个功能（编译不过） | 阻塞别人 | 至少保证本地能构建、测试能跑 |
| 把 `feature` 分支长期不合并（> 1 周） | 冲突雪崩 | 小步提交，尽快合并 |
| **独立产出期查看或引用对方组产出** | 破坏双组对照的有效性，等于白做两遍 | 独立完成后再对照（见 [00 篇 §7](./00-课程分组与双小组合并机制.md)） |
| 跳过 `integration/*` 直接把两组内容合进 `develop` | 绕过整合与复核 | 合并一律走 `integration/*` → 合并 PR |

## 8. 要撤销怎么办

| 情况 | 做法 |
| --- | --- |
| 还没 commit，想丢掉改动 | `git restore <文件>` |
| 刚 commit 还没 push | `git commit --amend` 修改信息或补文件 |
| 已经 push，想撤销某次提交 | `git revert <commit>` 后正常推送（**不要 force push**） |
| 想临时存放未完成改动 | `git stash` / `git stash pop` |
| 误提交了密钥 | **立刻**改掉密钥、通知全队、走安全流程，不要只 revert 了事 |

## 9. SPEC ↔ 代码 ↔ 提交的对应关系

任务书要求"可追溯"，所以：

1. 提交信息里的 scope 要能对上模块；
2. PR 描述里**必须**写清楚对应的 SPEC 编号（如 `SPEC-ETL-002`）；
3. 行为改变时，同一 PR 里要更新 SPEC 与 `specs/README.md` 的对应关系表。

不清楚编号规则见 [`../../specs/README.md`](../../specs/README.md)。
