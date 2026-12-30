/** 从公网客户端经 SSH 转发压测临时网关。仅允许写入本次创建的随机路径。 */
import { spawn } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { request, Agent } from 'node:http'
import { createInterface } from 'node:readline'
import { once } from 'node:events'
import { writeFileSync } from 'node:fs'
import assert from 'node:assert/strict'

const [host, root, fixture, output] = process.argv.slice(2)
if (!/^[\w.-]+@[\w.-]+$/.test(host) || ![root, fixture].every(s => /^[/\w.-]+$/.test(s)) ||
    !output) throw Error('需提供 SSH 目标、远端项目目录、隔离脚本路径、结果文件')
const ssh = ['-T', '-o', 'BatchMode=yes', '-o', 'StrictHostKeyChecking=yes', '-o', 'ServerAliveInterval=15']
const control = spawn('ssh', [...ssh, host, 'cd ' + root + ' && python3 -u ' + fixture],
  { stdio: ['pipe', 'pipe', 'inherit'] })
const adminPassword = randomBytes(24).toString('hex')
control.stdin.write(adminPassword+'\n')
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
function call(path, body, status, headers = {}) {
  return new Promise((resolve, reject) => {
    const req = request({ hostname: '127.0.0.1', port: localPort, path, agent, method: body === undefined ? 'GET' : 'POST',
      headers: { 'Content-Type': 'application/json', ...headers } }, res => {
      let text = ''
      res.setEncoding('utf8')
      res.on('data', chunk => { text += chunk })
      res.on('error', reject)
      res.on('end', () => {
        if (res.statusCode !== status) return reject(Error('HTTP ' + res.statusCode))
        try {
          const reply = JSON.parse(text)
          if (status < 300 && reply.code !== 0) throw Error('business error')
          if (reply.data?.accessToken) {
            reply.data.cookie = res.headers['set-cookie']?.find(x=>x.startsWith('refresh_token='))?.split(';')[0]
          }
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
  const sessions = new Map()
  const credentials = new Map(users.map(id=>[id,{username:'author'+id, password:randomBytes(18).toString('hex')}]))
  for (let i=0; i<100; i+=4) {
    await Promise.all(users.slice(i,i+4).map(async id => {
      const data = await call(base+'auth/register', credentials.get(id), 201)
      assert.ok(data.accessToken)
      sessions.set(id, data)
    }))
  }
  control.stdin.write('grant\n')
  assert.equal((await receive()).grants, 100)
  const submit = (id, key, body, expected=201, phase='check', actor=id) =>
    call(base+'scholars/'+id+'/outputs', body, expected, {
      Authorization:'Bearer '+sessions.get(actor).accessToken, 'Idempotency-Key':key, 'X-Phase':phase })
  const check = payload(0, 'check')
  const receipt = await submit(1, 'check', check)
  assert.ok(receipt.id)
  assert.deepEqual(await submit(1, 'check', check), receipt)
  await submit(1, 'check', {...check,title:'Changed'}, 409)
  await submit(1, 'denied', check, 403, 'check', 2)
  await submit(1, 'invalid', {...check,title:''}, 400)
  const ids = new Set([receipt.id])
  async function phase(name, rounds, operation) {
    const times = [], errors = {}
    const start = performance.now()
    let failures = 0, active = 0, peak = 0
    await Promise.all(users.map(async id => {
      for (let i=0; i<rounds && failures<100; i++) {
        const key = [name,id,i].join('-')

        const begin = performance.now()
        peak = Math.max(++active,peak)
        try {
          await operation(id, i, key, name)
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
  async function write(id, i, key, name) {
    const data = await submit(id, key, payload(i+id, key), 201, name)
    if (!data.id || ids.has(data.id) || data.version !== 1) throw Error('invalid receipt')
    ids.add(data.id)
  }
  const warmup = await phase('warmup', 20, write)
  assert.ok(warmup.failures < 100)
  const measure = await phase('measure', 100, write)
  const extra = {}
  // 使用独立会话轮换，每个用户完成一次请求后再提交下一次。
  extra.refresh = await phase('refresh', 10, async id => {
    const prev = sessions.get(id)
    const data = await call(base+'auth/refresh', {}, 200, {
      'X-Phase':'refresh', 'X-CSRF-Token':prev.csrfToken, Cookie:prev.cookie, Origin:'https://fixture.invalid' })
    if (!data.accessToken || !data.cookie || data.cookie === prev.cookie) throw Error('invalid rotation')
    sessions.set(id,data)
  })
  const admin = await call(base+'auth/login',{username:'fixtureadmin',password:adminPassword},200)
  for (const path of ['governance','audit']) {
    const list = async (id,i,key,name) => {
      const page = (id+i)%5+1
      const data = await call(base+'admin/'+path+'?size=20&page='+page,undefined,200,
        {Authorization:'Bearer '+admin.accessToken,'X-Phase':name})
      if (data.items.length !== 20 || data.page !== page) throw Error('invalid page')
    }
    await phase('warm-'+path,1,list)
    extra[path] = await phase(path,5,list)
  }
  // 高成本口令散列安排在最后，注册与登录各一轮独立的 100 并发。
  for (const path of ['login','register']) {
    extra[path] = await phase(path,1, async id => {
      const body = path === 'login' ? credentials.get(id) :
        {username:'register'+id,password:randomBytes(18).toString('hex')}
      const data = await call(base+'auth/'+path,body,path==='login'?200:201,{'X-Phase':path})
      if (!data.accessToken) throw Error('invalid session')
    })
    await new Promise(resolve=>setTimeout(resolve,5000))
  }
  control.stdin.write(ids.size+'\n')
  const evidence = await receive()
  const result = {extra, baseline, users:100, warmup, measure, ...evidence}
  writeFileSync(output, JSON.stringify(result,null,2)+'\n')
  assert.equal((await finished)[0], 0)
  assert.equal(evidence.gatewayMs.measure.n, measure.n)
  assert.equal(measure.n + measure.failures, 10000)
} finally {
  agent.destroy()
  tunnel?.stdin.end()
  control.stdin.end()
  await finished
}
