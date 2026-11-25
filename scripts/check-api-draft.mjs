// 兼容既有 Node 检查入口，与分域及聚合共用 Python 检查器。
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const python = process.env.API_CONTRACT_PYTHON || 'python';
const checks = ['check-api-drafts.py'];
if (process.argv.includes('--self-test')) checks.push('check-api-decisions.py');

for (const name of checks) {
  const script = fileURLToPath(new URL(name, import.meta.url));
  execFileSync(python, [script], { stdio: 'inherit' });
}
