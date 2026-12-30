/** 在已验证 SSH 主机的临时入口跑同一查询集，校验测试环境 TLS 证书。 */
import { spawn } from 'node:child_process'
import { createInterface } from 'node:readline'
import { once } from 'node:events'
import { join } from 'node:path'
import assert from 'node:assert/strict'

const [host,dir] = process.argv.slice(2)
assert.match(host,/^[\w.-]+@[\w.-]+$/)
const ssh = spawn('ssh',['-T','-o','BatchMode=yes','-o','StrictHostKeyChecking=yes','-o','ExitOnForwardFailure=yes',
  '-o','ServerAliveInterval=15','-L','127.0.0.1:18963:127.0.0.1:18963',host,'echo ready; cat >/dev/null'],
  {stdio:['pipe','pipe','inherit']})
try {
  const ready = await createInterface({input:ssh.stdout})[Symbol.asyncIterator]().next()
  assert.equal(ready.value,'ready')
  for (const name of ['read-public','first-access']) {
    const child = spawn(process.execPath,[join(import.meta.dirname,'public-hot.mjs'),'https://127.0.0.1:18963',
      join(dir,name+'.json'),'300','900','100',name],{
        stdio:'inherit',env:{...process.env,NODE_EXTRA_CA_CERTS:join(dir,'fullchain.pem')}
      })
    assert.equal((await once(child,'exit'))[0],0)
  }
} finally { ssh.stdin.end() }
