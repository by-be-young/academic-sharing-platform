import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = dirname(dirname(fileURLToPath(import.meta.url)));
const output = join(root, 'docs/01&02-需求调研&需求建模/02-需求建模/提交材料/核心模块开发规范（SPEC）/核心模块开发规范（SPEC）.md');
const entries = [
  ['SPEC-ETL-001', '数据清洗与字段归一规则', 'etl', 'data-plane/etl/clean', 'etl/SPEC-ETL-001-数据清洗与字段归一规则.md'],
  ['SPEC-ETL-002', '去重与学者消歧算法', 'etl', 'data-plane/etl/dedup、disambig', 'etl/SPEC-ETL-002-去重与学者消歧算法.md'],
  ['SPEC-COLL-001', '数据源接入与合规准入', 'collector', 'data-plane/collector/sources', 'collector/SPEC-COLL-001-数据源接入与合规准入.md'],
  ['SPEC-COLL-002', '采集任务状态机与限速重试', 'collector', 'data-plane/collector/scheduler', 'collector/SPEC-COLL-002-采集任务状态机与限速重试.md'],
  ['SPEC-SRCH-002', '检索排序与分面规则', 'search', 'services/search-service', 'search/SPEC-SRCH-002-检索排序与分面规则.md'],
  ['SPEC-PORT-001', '门户认领与审核流程', 'portal', 'services/scholar-service', 'portal/SPEC-PORT-001-门户认领与审核流程.md'],
];

const table = entries.map(([id, name, domain, code]) =>
  `| ${id} | ${name} | ${domain} | v0.1 | 已生效 | \`${code}\` |`,
).join('\n');

let assembled = `# 核心模块开发规范（SPEC）

> **说明**：本文档为提交用汇编稿，按 \`specs/\` 目录下 6 份核心 SPEC 当前内容重新生成。
> **维护规则**：规范正文以 \`specs/\` 下各 SPEC 文件为唯一事实源；如需修改规则，请修改对应源 SPEC 后重新汇编。

## 1 概述

本规范遵循任务书“规范驱动开发（SDD）”要求，统一说明核心模块的功能范围、接口与规则、约束、验收标准及评审记录。当前汇编包含 6 份已生效 v0.1 SPEC；对应业务代码、契约与测试仍按索引中的真实状态执行，不因规范汇编而视为已实现。

### 1.1 规范清单

| 编号 | 名称 | 所属域 | 版本 | 状态 | 对应代码（规划） |
| --- | --- | --- | --- | --- | --- |
${table}

`;

for (const [id, , , , relativePath] of entries) {
  let source = readFileSync(join(root, 'specs', relativePath), 'utf8');
  source = source.replace(/^# (SPEC-[^：]+：.*)$/m, '## $1');
  source = source.replaceAll('../../docs/', '../../../../../docs/');
  source = source.replaceAll('../README.md', '../../../../../specs/README.md');
  source = source.replaceAll('./SPEC-', `../../../../../specs/${dirname(relativePath).replaceAll('\\', '/')}/SPEC-`);
  source = source.replaceAll('../etl/', '../../../../../specs/etl/');
  source = source.replaceAll('../collector/', '../../../../../specs/collector/');
  source = source.replaceAll('../search/', '../../../../../specs/search/');
  source = source.replaceAll('../portal/', '../../../../../specs/portal/');
  assembled += `---\n\n${source.trim()}\n\n`;
}

writeFileSync(output, `${assembled.trimEnd()}\n`, 'utf8');
console.log(`Rebuilt ${entries.length} SPEC sections (${assembled.length} characters): ${output}`);
