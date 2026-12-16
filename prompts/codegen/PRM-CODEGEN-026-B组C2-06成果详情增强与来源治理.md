---
id: PRM-CODEGEN-026
category: codegen
purpose: "在代码第二阶段分支上补齐 B 组 C2-06 成果详情增强与来源治理：TF-IDF 相关成果排序与补充说明生成标记，按契约输出"
version: "1.0.0"
model: "deepseek-flash (DeepSeek Harness)"
owner: 刘凯文
created: "2026-12-17"
lastEvaluated: "2026-12-17"
effectScore: 3
inputs: ["共享任务台账 C2-06", "contracts/openapi/output.openapi.yaml", "docs/00-课程要求/04-代码编写/03-代码编写第二阶段分工安排.md", "services/output-service/**"]
outputs: ["services/output-service/src/main/java/com/asp/output/application/ReadOutputs.java", "services/output-service/src/main/java/com/asp/output/application/RelatedOutputRanker.java", "services/output-service/src/main/java/com/asp/output/infrastructure/persistence/JdbcOutputs.java", "services/output-service/src/test/java/com/asp/output/application/RelatedSupplementTest.java", "docs/10-过程记录/AI使用日志.md"]
relatedSpec: "SPEC-INN-001、SPEC-STAT-001"
notes: "只改 output-service 与测试；不改契约、不改迁移、不改成果事实表；相关成果无结果时按契约 basis 常量返回空列表，不新增 no_related 取值。"
taskId: "C2-06"
group: "B"
stage: "代码编写第二阶段"
baseline: "b104407f"
---

# B 组 C2-06 成果详情增强与来源治理

在 `group-b/stage2-code`（`b104407f`）基础上，沿用二阶段重构后的 `OutputReadController`、`ReadOutputs`、`CorrectionService` 结构，不复活旧结构文件。

- `getRelatedOutputs`：候选范围扩为同标题、关键词重叠、同领域，候选上限 50；`RelatedOutputRanker` 按公开标题、关键词与领域计算 TF-IDF 余弦相似度，同分按标识升序取 Top 10，排除自身；有效候选不足两条时返回空列表，`basis` 保持契约常量 `publicTitleAndKeywords`。
- `getOutputSupplement`：从公开摘要分句提取问句与贡献句，各最多 5 条，有内容时标记 `generated=true`，无摘要时返回空列表且不生成文案。
- `getSourceCompleteness`：二阶段结构已含来源数、已登记来源数、缺失字段与规则版本，保持现状。
- `submitOutputCorrection`：二阶段已有纠错提交骨架，保持现状。

验证：`services/mvnw.cmd -pl output-service -am verify`，output-service 12 个测试通过，其中新增 `RelatedSupplementTest` 4 个、取回 `RelatedOutputRankerTest` 3 个。

自评：落点、契约常量与测试覆盖已核对，AI 记录与提示词已完成自查。
