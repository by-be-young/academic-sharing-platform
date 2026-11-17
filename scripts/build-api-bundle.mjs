// 按服务契约和唯一共享Schema构建可独立导入的JSON；--check只比较不写入。
import { readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const services = ['search', 'scholar', 'output', 'admin', 'stats'];
const readJson = async p => JSON.parse(await readFile(path.join(root, p), 'utf8'));
const common = await readJson('contracts/schemas/api-common.schema.json');
const bundle = {
  openapi: '3.1.0',
  info: {
    title: 'SCHOLARIS B组核心接口设计草案', version: '0.1.0',
    description: '生成文件，请修改服务JSON与共享Schema后重新构建。TODO:待审核；不含全部认证、维护、治理与创新接口。',
  },
  servers: [{ url: '/api/v1' }], paths: {},
  components: { schemas: common.$defs, securitySchemes: {} },
  'x-generated-by': 'node scripts/build-api-bundle.mjs',
};
const operationIds = new Set();
for (const service of services) {
  const doc = await readJson(`contracts/openapi/${service}.openapi.json`);
  Object.assign(bundle.components.securitySchemes, doc.components.securitySchemes);
  for (const [url, methods] of Object.entries(doc.paths)) {
    for (const [method, operation] of Object.entries(methods)) {
      if (operationIds.has(operation.operationId)) throw new Error(`重复operationId: ${operation.operationId}`);
      operationIds.add(operation.operationId);
      bundle.paths[url] ??= {};
      if (bundle.paths[url][method]) throw new Error(`重复操作: ${method} ${url}`);
      bundle.paths[url][method] = operation;
    }
  }
}
// 将共享Schema自引用和服务外部引用统一转成bundle内部引用，不复制手写字段。
function rewrite(value) {
  if (!value || typeof value !== 'object') return;
  if (typeof value.$ref === 'string') {
    const ref = value.$ref;
    const prefixes = ['#/$defs/', '../schemas/api-common.schema.json#/$defs/'];
    const prefix = prefixes.find(p => ref.startsWith(p));
    if (!prefix) throw new Error(`未支持的引用: ${ref}`);
    const name = ref.slice(prefix.length);
    if (!Object.hasOwn(common.$defs, name)) throw new Error(`引用不存在: ${ref}`);
    value.$ref = `#/components/schemas/${name}`;
  }
  for (const child of Object.values(value)) rewrite(child);
}
rewrite(bundle);
const target = path.join(root, 'contracts/openapi/bundle.openapi.json');
const serialized = JSON.stringify(bundle, null, 2) + '\n';
if (process.argv.includes('--check')) {
  if ((await readFile(target, 'utf8')).replace(/\r\n/g, '\n') !== serialized) throw new Error('聚合文件过期，请重新构建');
  console.log(`聚合一致性通过：${services.length}个服务、${operationIds.size}项操作。不是完整OpenAPI标准校验或业务验收。`);
} else {
  await writeFile(target, serialized, 'utf8');
  console.log(`已生成 contracts/openapi/bundle.openapi.json：${operationIds.size}项操作。`);
}
