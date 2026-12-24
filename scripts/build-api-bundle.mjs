// 从六份分域 YAML、共享模型和连通性契约生成同源聚合，--check 只读比较。
import { execFileSync } from 'node:child_process';
import { readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { isDeepStrictEqual } from 'node:util';

const root = fileURLToPath(new URL('../contracts/openapi/', import.meta.url));
const services = ['auth', 'search', 'scholar', 'output', 'admin', 'stats'];
const sourceNames = ['common', 'core', ...services];
const python = process.env.API_CONTRACT_PYTHON || 'python';
const yamlToJson = 'import json,sys,yaml; sys.stdout.write(json.dumps([yaml.safe_load(open(p,encoding="utf-8")) for p in sys.argv[1:]], default=str))';
const documents = JSON.parse(execFileSync(python, ['-c', yamlToJson,
  ...sourceNames.map(name => join(root, name + '.openapi.yaml'))], { encoding: 'utf8', maxBuffer: 8 * 1024 * 1024 }));
const sources = new Map(sourceNames.map((name, index) => [name, documents[index]]));

// 聚合内的引用统一指向 components，分域版本保留自身可独立解析的引用。
function localize(value, source) {
  if (Array.isArray(value)) return value.map(item => localize(item, source));
  if (value === null || typeof value !== 'object') return value;
  return Object.fromEntries(Object.entries(value).map(([key, item]) => {
    if (key !== '$ref') return [key, localize(item, source)];
    const match = /^(?:\.\/([a-z]+)\.openapi\.yaml)?(#\/components\/([^/]+)\/([^/]+))$/.exec(item);
    const target = match && sources.get(match[1] || source)?.components?.[match[3]]?.[match[4]];
    if (!target) throw new Error('无法解析契约引用 ' + source + ' ' + item);
    return [key, match[2]];
  }));
}

function build(names, title) {
  const bundle = {
    openapi: '3.1.0',
    info: { title, version: '1.0.0', description: '审核人 吴昌骏（2026-11-30）。' },
    paths: {},
    components: {},
    'x-review-status': { reviewer: '吴昌骏', reviewedAt: '2026-11-30' },
    'x-auth-policy': sources.get('common')['x-auth-policy'],
    'x-idempotency-policy': sources.get('common')['x-idempotency-policy'],
    'x-pagination-policy': sources.get('common')['x-pagination-policy'],
  };
  const operationIds = new Set();
  for (const name of names) {
    const doc = localize(sources.get(name), name);
    for (const [kind, collection] of Object.entries(doc.components || {})) {
      const entries = bundle.components[kind] ??= {};
      for (const [key, value] of Object.entries(collection)) {
        if (Object.hasOwn(entries, key) && !isDeepStrictEqual(entries[key], value)) {
          throw new Error('聚合组件冲突 ' + kind + '/' + key);
        }
        entries[key] = value;
      }
    }
    for (const [route, methods] of Object.entries(doc.paths)) {
      const path = bundle.paths[route] ??= {};
      for (const [method, operation] of Object.entries(methods)) {
        if (Object.hasOwn(path, method)) throw new Error('重复路径项 ' + method + ' ' + route);
        if (operation.operationId) {
          if (operationIds.has(operation.operationId)) throw new Error('重复操作 ' + operation.operationId);
          operationIds.add(operation.operationId);
        }
        path[method] = operation;
      }
    }
  }
  return { bundle, operationIds };
}

const { bundle, operationIds } = build(sourceNames, 'SCHOLARIS 接口契约');
const standaloneAuth = build(['common', 'auth'], 'SCHOLARIS 认证接口').bundle;
const yaml = execFileSync(python, ['-c',
  'import json,sys,yaml; sys.stdout.buffer.write(yaml.safe_dump(json.loads(sys.stdin.buffer.read().decode("utf-8")),allow_unicode=True,sort_keys=False,width=125).encode("utf-8"))'],
  { input: JSON.stringify(bundle), encoding: 'utf8', maxBuffer: 8 * 1024 * 1024 });
const asJson = data => JSON.stringify(data, null, 2) + '\n';
const outputs = {
  'auth.openapi.json': asJson(standaloneAuth),
  'bundle.openapi.json': asJson(bundle),
  'scholaris.openapi.yaml': yaml,
};
for (const [name, contents] of Object.entries(outputs)) {
  const target = join(root, name);
  if (process.argv.includes('--check')) {
    if ((await readFile(target, 'utf8')).replace(/\r\n/g, '\n') !== contents) {
      throw new Error('请重新生成 contracts/openapi/' + name);
    }
  } else {
    await writeFile(target, contents, 'utf8');
  }
}
console.log('契约聚合一致：' + operationIds.size + ' 个 HTTP 操作。');
