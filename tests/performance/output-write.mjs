/** 从公网客户端经 SSH 转发压测临时网关。仅允许写入本次创建的随机路径。 */
import { spawn } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { request, Agent } from 'node:http'
import { createInterface } from 'node:readline'
import { once } from 'node:events'
import { writeFileSync } from 'node:fs'
import assert from 'node:assert/strict'

const [host, root, fixture, version, output] = process.argv.slice(2)
if (!/^[\w.-]+@[\w.-]+$/.test(host) || ![root, fixture].every(s => /^[/\w.-]+$/.test(s)) ||
    !['before','after'].includes(version) || !output) throw Error('需提供 SSH 目标、远端项目目录、隔离脚本路径、版本、结果文件')
const ssh = ['-T', '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=yes', '-o', 'ServerAliveInterval=15']
const control = spawn('ssh', [...ssh, host, 'cd ' + root + ' && python3 -u ' + fixture + ' ' + version],
  { stdio: ['pipe', 'pipe', 'inherit'] })
const finished = once(control, 'exit')
const lines = createInterface({ input: control.stdout })[Symbol.asyncIterator]()
async function receive() {
  const {value, done} = await lines.next()
  if (done) throw Error('隔离环境已退出')
  const data = JSON.parse(value)
  console.log(data)
  return data
}
const agent = new Agent({ keepAlive: true, maxSockets: 100 })
const localPort = 18962
let tunnel
function post(path, body, status, headers = {}) {
  return new Promise((resolve, reject) => {
    const req = request({ hostname: '127.0.0.1', port: localPort, path, agent, method: 'POST',
      headers: { 'Content-Type': 'application/json', ...headers } }, res => {
      let text = ''
      res.setEncoding('utf8')
      res.on('data', chunk => { text += chunk })
      res.on('error', reject)
      res.on('end', () => {
        if (res.statusCode !== status) return reject(Error('HTTP ' + res.statusCode))
        try {
          const reply = JSON.parse(text)
          if (status === 201 && reply.code !== 0) throw Error('business error')
          resolve(reply.data)
        } catch (error) { reject(error) }
      })
    })
    req.setTimeout(30000, () => req.destroy(Error('timeout')))
    req.on('error', reject)
    req.end(JSON.stringify(body))
  })
}

function payload(n, key) {
  const typeDetails = [
    {type:'paper', doi:null, venue:'Fixture'},
    {type:'patent', patentNumber:'CN-' + key},
    {type:'project', projectNumber:'P-' + key},
    {type:'award', awardName:'Fixture award'},
  ][n % 4]
  return { type:typeDetails.type, title:'Synthetic ' + key, abstract:'Synthetic abstract', keywords:['fixture'],
    relatedDate:{value:'2025', precision:'year'}, typeDetails, sourceReferences:['https://example.org/' + key] }
}

try {
  const {port, project, baseline} = await receive()
  assert.match(project, /^output-test-[a-f0-9]{12}$/)
  assert.equal(baseline, 1000000)
  assert.ok(Number.isInteger(port) && port > 0 && port < 65536)
  tunnel = spawn('ssh', [...ssh, '-o', 'ExitOnForwardFailure=yes', '-L',
    '127.0.0.1:' + localPort + ':127.0.0.1:' + port, host, 'echo ready; cat >/dev/null'],
    { stdio: ['pipe', 'pipe', 'inherit'] })
  const ready = await createInterface({ input: tunnel.stdout })[Symbol.asyncIterator]().next()
  assert.equal(ready.value, 'ready')
  const base = '/' + project + '/api/v1/'
  const users = Array.from({length:100}, (_,i) => i+1)
  const tokens = new Map()
  for (let i=0; i<100; i+=4) {
    await Promise.all(users.slice(i,i+4).map(async id => {
      const data = await post(base+'auth/register', {username:'author'+id, password:randomBytes(18).toString('hex')}, 201)
      assert.ok(data.accessToken)
      tokens.set(id, data.accessToken)
    }))
  }
  control.stdin.write('grant\n')
  assert.equal((await receive()).grants, 100)
  const submit = (id, key, body, expected=201, phase='check', actor=id) =>
    post(base+'scholars/'+id+'/outputs', body, expected, {
      Authorization:'Bearer '+tokens.get(actor), 'Idempotency-Key':key, 'X-Phase':phase })
  const check = payload(0, 'check')
  const receipt = await submit(1, 'check', check)
  assert.ok(receipt.id)
  assert.deepEqual(await submit(1, 'check', check), receipt)
  await submit(1, 'check', {...check,title:'Changed'}, 409)
  await submit(1, 'denied', check, 403, 'check', 2)
  await submit(1, 'invalid', {...check,title:''}, 400)
  const ids = new Set([receipt.id])
  async function phase(name, rounds) {
    const times = [], errors = {}
    const start = performance.now()
    let failures = 0, active = 0, peak = 0
    await Promise.all(users.map(async id => {
      for (let i=0; i<rounds && failures<100; i++) {
        const key = [name,id,i].join('-')
        const body = payload(i+id, key)
        const begin = performance.now()
        peak = Math.max(++active,peak)
        try {
          const data = await submit(id, key, body, 201, name)
          if (!data.id || ids.has(data.id) || data.version !== 1) throw Error('invalid receipt')
          ids.add(data.id)
          times.push(performance.now()-begin)
        } catch (e) {
          const error = e.code || (/^HTTP \d+$/.test(e.message) ? e.message : 'invalid response')
          errors[error] = (errors[error] ?? 0)+1
          failures++
        } finally { active-- }
      }
    }))
    const seconds = (performance.now()-start)/1000
    times.sort((a,b)=>a-b)
    const ms = n => times.length ? +times[Math.ceil(times.length*n/100)-1].toFixed(2) : null
    const stats = {name,peak,n:times.length,failures,errors,seconds:+seconds.toFixed(3),
      rps:+(times.length/seconds).toFixed(2),p50:ms(50),p95:ms(95),p99:ms(99)}
    console.log(stats)
    return stats
  }
  const warmup = await phase('warmup', 20)
  assert.ok(warmup.failures < 100)
  const measure = await phase('measure', 100)
  control.stdin.write(ids.size+'\n')
  const evidence = await receive()
  const result = {version, baseline, users:100, warmup, measure, ...evidence}
  writeFileSync(output, JSON.stringify(result,null,2)+'\n')
  assert.equal((await finished)[0], 0)
  assert.equal(evidence.gatewayMs.n, measure.n)
  assert.equal(measure.n + measure.failures, 10000)
} finally {
  agent.destroy()
  tunnel?.stdin.end()
  control.stdin.end()
  await finished
}
