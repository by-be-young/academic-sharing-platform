// 本项目草案静态检查：仅覆盖下列JSON Schema关键字，不代替完整标准校验或后端测试。
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import assert from 'node:assert/strict';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const doc = JSON.parse(await readFile(path.join(root, 'contracts/openapi/bundle.openapi.json'), 'utf8'));
const fail = message => { throw new Error(message); };
function resolve(ref) {
  if (!ref.startsWith('#/')) fail(`非内部引用 ${ref}`);
  let value = doc;
  for (const key of ref.slice(2).split('/')) value = value?.[key.replaceAll('~1', '/').replaceAll('~0', '~')];
  if (value === undefined) fail(`缺失引用 ${ref}`);
  return value;
}
function matches(value, schema) { try { validate(value, schema); return true; } catch { return false; } }
function validate(value, schema, label = 'example') {
  if (schema.$ref) return validate(value, resolve(schema.$ref), label);
  if (schema.anyOf && !schema.anyOf.some(s => matches(value, s))) fail(`${label}: anyOf无匹配`);
  for (const part of schema.allOf ?? []) validate(value, part, label);
  if (schema.if && matches(value, schema.if)) validate(value, schema.then ?? {}, label);
  if (Object.hasOwn(schema, 'const') && value !== schema.const) fail(`${label}: const不匹配`);
  if (schema.enum && !schema.enum.includes(value)) fail(`${label}: 非法枚举`);
  const types = { object: v => v !== null && typeof v === 'object' && !Array.isArray(v), array: Array.isArray,
    integer: Number.isInteger, number: v => typeof v === 'number' && Number.isFinite(v),
    string: v => typeof v === 'string', boolean: v => typeof v === 'boolean', null: v => v === null };
  if (schema.type && !types[schema.type]?.(value)) fail(`${label}: 类型不符 ${schema.type}`);
  if (typeof value === 'number') {
    if (schema.minimum !== undefined && value < schema.minimum) fail(`${label}: 小于下限`);
    if (schema.maximum !== undefined && value > schema.maximum) fail(`${label}: 大于上限`);
  }
  if (typeof value === 'string') {
    if (schema.minLength !== undefined && value.length < schema.minLength) fail(`${label}: 字符过短`);
    if (schema.format === 'date-time' && (!value.includes('T') || !Number.isFinite(Date.parse(value)))) fail(`${label}: 日期格式错误`);
    if (schema.format === 'uri') { try { new URL(value); } catch { fail(`${label}: URI错误`); } }
    if (schema.format === 'uri-reference' && /\s/.test(value)) fail(`${label}: URI引用含空白`);
  }
  if (Array.isArray(value)) {
    if (schema.minItems !== undefined && value.length < schema.minItems) fail(`${label}: 数组过短`);
    if (schema.items) value.forEach((v, i) => validate(v, schema.items, `${label}[${i}]`));
  } else if (value !== null && typeof value === 'object') {
    for (const key of schema.required ?? []) if (!Object.hasOwn(value, key)) fail(`${label}: 缺少 ${key}`);
    for (const [key, v] of Object.entries(value)) {
      if (schema.properties?.[key]) validate(v, schema.properties[key], `${label}.${key}`);
      else if (schema.additionalProperties === false) fail(`${label}: 额外字段 ${key}`);
    }
  }
}
let examples = 0, operations = 0;
const ids = new Set();
function walk(node) {
  if (!node || typeof node !== 'object') return;
  if (node.$ref) resolve(node.$ref);
  if (node.schema && Object.hasOwn(node, 'example')) { validate(node.example, node.schema); examples++; }
  Object.values(node).forEach(walk);
}
walk(doc);
for (const [url, methods] of Object.entries(doc.paths)) for (const [method, op] of Object.entries(methods)) {
  operations++;
  if (ids.has(op.operationId)) fail(`重复operationId ${op.operationId}`);
  ids.add(op.operationId);
  const placeholders = [...url.matchAll(/\{([^}]+)\}/g)].map(m => m[1]);
  const pathParams = (op.parameters ?? []).filter(p => p.in === 'path');
  for (const name of placeholders) if (!pathParams.some(p => p.name === name && p.required === true)) fail(`缺少路径参数 ${url} ${name}`);
  for (const param of pathParams) if (!placeholders.includes(param.name)) fail(`多余路径参数 ${url}`);
  if (!Object.keys(op.responses).some(c => /^2\d\d$/.test(c))) fail(`缺成功响应 ${url}`);
  if (op.x_permission) fail('扩展字段必须使用x-前缀');
  if (op['x-permission'] !== 'public') {
    if (!op.security?.some(s => s.bearerAuth)) fail(`缺鉴权 ${url}`);
    if (!op.responses['401'] || !op.responses['403']) fail(`缺权限错误 ${url}`);
  }
  if (method === 'get' && op.requestBody) fail(`GET不应有请求体 ${url}`);
}
if (process.argv.includes('--self-test')) {
  // 验证检查器能发现缺字段、越权客户端身份字段、非法枚举和不合格通过决定。
  const submission = resolve('#/components/schemas/ClaimSubmit');
  assert.throws(() => validate({ scholarId: 's' }, submission));
  assert.throws(() => validate({ scholarId: 's', evidenceIds: ['e'], userId: 'other' }, submission));
  assert.throws(() => validate({ action: 'delete' }, resolve('#/components/schemas/TaskAction')));
  assert.throws(() => validate({ decision: 'approve', reason: 'x', checks: {clear:true,valid:false,consistent:true} }, resolve('#/components/schemas/ClaimReview')));
  assert.throws(() => resolve('#/components/schemas/Missing'));
  validate({ scholarId: 's', evidenceIds: ['e'] }, submission);
  console.log('检查器负例5项和正例1项通过。');
}
console.log(`草案静态检查通过：${operations}项操作、${examples}个请求/响应示例；内部引用、路径参数、权限声明一致。`);
console.log('未执行完整OpenAPI 3.1/JSON Schema标准校验、Swagger导入、跨字段业务校验及真实HTTP联调。');
