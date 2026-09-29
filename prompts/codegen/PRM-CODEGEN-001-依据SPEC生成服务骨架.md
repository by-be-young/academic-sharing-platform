---
id: PRM-CODEGEN-001
category: codegen
purpose: 依据 SPEC 生成 Java 服务的三层骨架（api / application / domain / infrastructure）
version: 1.0.0
model: 强代码模型（Claude Sonnet 4 / GPT-5 级）
owner: 待指派
created: 2026-09-30
lastEvaluated: 待评估
effectScore: 待评估
inputs: [specs/<域>/SPEC-xxx.md, docs/01 §5.3 骨架约定, 同模块既有代码]
outputs: [Java 类骨架, 单元测试占位]
relatedSpec: specs/<域>/SPEC-xxx.md
notes: |
  待首次评估。已知高风险：容易在 domain 层引入 Spring/JPA 注解（违反 ArchUnit 规则）。
  生成后必须立即跑 make lint（含 ArchUnit）。
---

# 依据 SPEC 生成服务骨架

> **版本** v1.0　|　**日期** 2026-09-30　|　**负责人** 待指派　|　**评审状态** 待评审
> **上游依据**：`specs/<域>/SPEC-xxx.md`、`docs/01-项目框架与架构设计.md` §5.3
> **下游文档**：`prompts/README.md` 资产清单

## 1. 使用场景

**用**：SPEC 已经定稿，要把它落成 Java 分层骨架（类、接口、方法签名、依赖注入关系）。
**不用**：SPEC 还没写（先走 `specs/_templates/SPEC-TEMPLATE.md`）；也不要让模型替你决定业务规则。

## 2. 上下文注入（动手前必须读取）

| 顺序 | 读取对象 | 为什么 |
| --- | --- | --- |
| 1 | `specs/<域>/SPEC-xxx.md` | 唯一行为依据 |
| 2 | `docs/01-项目框架与架构设计.md` §5.3 骨架约定 | 包名、类名、异常码规范 |
| 3 | 同模块已有的 1–2 个类 | 让模型模仿现有风格，而不是发明新风格 |
| 4 | 相关 `contracts/*.yaml` | 接口签名必须与契约一致 |

**不要**把整个 `services/` 投喂进去。

## 3. 提示词正文

```text
你是 Java 21 + Spring Boot 3.3 后端工程师，按本项目既有分层生成骨架代码。

【必读文件】
- <SPEC 路径>            ← 行为依据，SPEC 优先于任何既有代码
- docs/01-项目框架与架构设计.md（§5.3 骨架约定、§5.5 命名规范）
- <同模块一个既有类路径>  ← 风格模板
- <相关 contracts/*.yaml> ← 接口签名依据

【任务】
生成 <模块> 的类骨架：api（Controller/Request/Response）→ application（Service）
→ domain（实体、值对象、领域服务、端口接口）← infrastructure（JPA 仓储、ES 客户端、MQ 生产者）。

【硬约束】
1. **domain 层禁止**出现 Spring / JPA / ES / MyBatis 的任何 import 与注解，这是 ArchUnit 红线；
2. 依赖方向只能是 api → application → domain ← infrastructure，**禁止反向或跨层**；
3. 不新增 SPEC 未要求的抽象层、设计模式、工具类；
4. 方法体一律 `throw new UnsupportedOperationException("TODO: 见 SPEC-xxx §n")`，
   并在注释里标注对应 SPEC 小节号——**不要替我实现业务逻辑**；
5. 类名、包名、异常码严格按 §5.5 命名规范，不许自创后缀；
6. 强类型：泛型写全，不用原始类型，不用 `Map<String,Object>` 兜底；
7. 每个 public 方法都要有 Javadoc，写明对应 SPEC 小节。

【输出格式】
1. 先输出「改动文件清单」表：路径 | 类型（新增/修改） | 一句话说明；
2. 再输出「需人工确认的点」列表（如：SPEC 未明确的分页默认值）；
3. 最后给出代码。

【检查点】
遇到 SPEC 与既有代码矛盾时，输出 "STOP: SPEC §n 与 <文件>:<行> 冲突"，不要自行选择。
遇到 SPEC 未定义的边界条件时，输出 "STOP: SPEC 未定义 <场景>"，不要按常见做法补。
```

## 4. 输出格式要求

代码落在 `services/<模块>/src/main/java/...`。生成后必须：

```bash
make lint    # 含 Checkstyle + ArchUnit，验证分层未被破坏
npm run typecheck
```

并登记 AI 使用日志。

## 5. 人工检查点

| 触发条件 | 必须确认什么 |
| --- | --- |
| 涉及权限、数据口径的 service 方法 | Human Zone，必须人工确认逻辑 |
| Flyway 迁移脚本 | 逐行人工审查 + 本地执行验证 |
| 改动 `contracts/` | 同步更新 SPEC，接口负责人确认 |

## 6. 已知失效模式与规避

| 失效模式 | 表现 | 规避方式 |
| --- | --- | --- |
| **越界依赖** | domain 里 import Spring/JPA | 生成后必跑 ArchUnit |
| **顺手实现业务逻辑** | 方法体里塞进了自己的猜测 | 提示词要求只留 TODO 桩 |
| **字段幻觉** | 编造 SPEC 里没有的字段或方法 | 只注入部分 SPEC，不注入 Schema 以外的内容 |
| **过度设计** | 无端引入 Factory/Strategy | 明写"不新增抽象层" |

> 首次评估后回填实测数据，目标：一次通过率 ≥ 70%、人工修正量 ≤ 5 处。

## 7. 评估记录

| 评估日期 | 使用场景 | 一次通过率 | 人工修正量 | 返工轮次 | effectScore | 结论 |
| --- | --- | --- | --- | --- | --- | --- |
| 待评估 | 首个 Java 服务模块编码开始后即刻评估 | | | | | |

> 首次评估时机：`gateway` 或 `output` 服务骨架生成完成后当天。评估后把数据同步到 [`../_evaluation/效果评估记录.md`](../_evaluation/效果评估记录.md)。
