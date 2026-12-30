/** 公网热缓存基准。每个虚拟用户最多一个在途请求，分别报告网络总耗时和网关上游耗时。 */
import http2 from 'node:http2'
import { gunzipSync } from 'node:zlib'
import { writeFileSync } from 'node:fs'
import { performance } from 'node:perf_hooks'

const [origin, output, warm = '300', measure = '900', users = '100'] = process.argv.slice(2)
const count = Number(users)
if (!origin?.startsWith('https://') || !output || !Number.isInteger(count) || count < 1 || count > 100 ||
    !(Number(warm) > 0 && Number(measure) > 0)) throw Error('参数为 HTTPS 地址、输出文件、预热秒数、测量秒数、1~100 并发')
const queries = [
  'q=learning', 'q=network', 'q=climate', 'q=energy', 'q=health', 'q=model&sort=citations',
  'q=machine%20learning&sort=recency', 'yearFrom=2020&yearTo=2024', 'type=patent',
  'type=award', 'type=project', 'type=paper&yearFrom=2019', 'field=SYN-F01', 'type=paper&type=patent&type=project&type=award',
]
const facets = '&facets=type&facets=field&facets=year'
const connections = new Set()
const connectionErrors = {}
function connect() {
  const session = http2.connect(origin)
  session.on('error', e => { connectionErrors[e.code] = (connectionErrors[e.code] ?? 0) + 1 })
  session.on('close', () => connections.delete(session))
  connections.add(session)
  return session
}
// HTTP/2 复用 20 条并发流，旧连接等在途请求排空后关闭。
const pool = new Map()
function acquire(i) {
  const key = Math.floor(i / 20)
  let slot = pool.get(key)
  if (!slot || slot.used >= 9000 || slot.session.closed || slot.session.destroyed) {
    slot?.session.close()
    slot = { session: slot?.next && !slot.next.destroyed && !slot.next.closed ? slot.next : connect(), used: 0 }
    pool.set(key, slot)
  }
  if (++slot.used === 6500) slot.next = connect()
  return slot.session
}
const samples = {}
let pending = 0, peak = 0, aborted = false
function request(session, path, headers = {}, method = 'GET', body) {
  return new Promise((resolve, reject) => {
    const stream = session.request({ ':method': method, ':path': path, 'accept-encoding': 'gzip', ...headers })
    const chunks = []
    let response
    stream.setTimeout(30000, () => stream.destroy(new Error('timeout')))
    stream.on('response', h => { response = h })
    stream.on('data', chunk => chunks.push(chunk))
    stream.on('error', reject)
    stream.on('end', () => {
      try {
        if (!response) throw Error('missing headers')
        const buffer = Buffer.concat(chunks)
        const status = response[':status']
        if (![200, 201, 304].includes(status)) throw Error('HTTP ' + status)
        const raw = response['content-encoding'] === 'gzip' ? gunzipSync(buffer) : buffer
        const data = status === 304 ? undefined : JSON.parse(raw)
        if (data && data.code !== 0) throw Error('business error')
        resolve({ status, headers: response, bytes: buffer.length, data: data?.data })
      } catch (error) { reject(error) }
    })
    stream.end(body)
  })
}
function summary(values) {
  if (!values.length) return null
  values.sort((a, b) => a-b)
  const percentile = p => Number(values[Math.ceil(values.length*p)-1].toFixed(2))
  return { n: values.length, p50: percentile(.5), p95: percentile(.95), p99: percentile(.99), max: percentile(1) }
}
function log(name, elapsed, result, error) {
  const row = samples[name] ??= { ms: [], full: [], validated: [], upstreamHeader: [], errors: {}, bytes: 0, reused: 0 }
  if (error) {
    const reason = error.code ?? error.message
    row.errors[reason] = (row.errors[reason] ?? 0) + 1
    return
  }
  row.ms.push(elapsed)
  row[result.status === 304 ? "validated" : "full"].push(elapsed)
  row.bytes += result.bytes
  if (result.status === 304) row.reused++
  const time = result.headers['x-upstream-header-time']
  if (time && Number.isFinite(+time)) row.upstreamHeader.push(Number(time)*1000)
}
async function read(session, cache, n) {
  const filter = queries[n % queries.length]
  const facet = Math.floor(n / queries.length) % 2 === 1
  const path = '/api/v1/search/outputs?page=1&size=10&' + filter + (facet ? facets : '')
  const old = cache.get(path)
  const reply = await request(session, path, old ? { 'if-none-match': old.tag } : {})
  const data = reply.status === 304 ? old?.data : reply.data
  if (!data?.items?.length || data.total < data.items.length || (facet && !data.facets?.type?.length) ||
      (filter.includes('type=paper&type=patent') && data.total < 1000000)) throw Error('invalid search response')
  if (reply.headers.etag) cache.set(path, { tag: reply.headers.etag, data })
  return reply
}
// 首次请求与立即重复使用同一批独立查询键，不清理共享生产缓存。
async function compareFirstAccess() {
  const paths = Array.from({length: count}, (_, i) => {
    const q = ['network','climate','energy','health','learning'][i % 5]
    const from = 1981 + Math.floor(i/5)
    return '/api/v1/search/outputs?page=1&size=10&q=' + q + '&yearFrom=' + from +
      '&yearTo=2025&type=paper' + (i%2 ? facets : '')
  })
  const sessions = paths.map((_,i)=>acquire(i))
  try {
    await Promise.all([...connections].map(session => new Promise((resolve,reject) => {
      session.once('connect',resolve)
      session.once('error',reject)
    })))
    const report = {count, version:'first-access-v1'}
    for (const phase of ['first','repeat']) {
      const startMs = Date.now()
      await Promise.all(paths.map(async (path,i)=>{
        const t = performance.now()
        const key = phase + (i%2 ? 'Facet' : 'Search')
        try {
          const reply = await request(sessions[i],path)
          if (!reply.data?.items?.length || (i%2 && !reply.data?.facets?.type?.length)) throw Error('invalid response')
          log(key, performance.now()-t,reply)
        } catch (error) { log(key, performance.now()-t,null,error) }
      }))
      report[phase] = {startMs,endMs:Date.now()}
      await new Promise(resolve=>setTimeout(resolve,1000))
    }
    for (const [name,row] of Object.entries(samples)) {
      report[name] = {client:summary(row.ms),upstreamHeader:summary(row.upstreamHeader),errors:row.errors}
    }
    writeFileSync(output,JSON.stringify(report,null,2))
    console.log(JSON.stringify(report))
  } finally { for (const session of connections) session.close() }
}

if (process.argv[7] === 'first-access') {
  await compareFirstAccess()
} else {
  await runHot()
}

async function runHot() {
  const startedAt = Date.now()
  const start = performance.now()
  const from = start + Number(warm)*1000, end = from + Number(measure)*1000
  let failures = 0, attempts = 0
  async function worker(i) {
    const cache = new Map()
    for (let n=i; !aborted && performance.now()<end; n++) {
      const t = performance.now()
      const session = acquire(i)
      const name = Math.floor(n / queries.length) % 2 === 1 ? 'facet' : 'search'
      let reply, error
      peak = Math.max(peak, ++pending)
      attempts++
      try { reply = await read(session, cache, n) }
      catch (e) { error = e; if (++failures >= 100 && failures / attempts >= .01) aborted = true }
      finally { pending-- }
      if (t>=from || error) log(t<from ? 'warmup' : name, performance.now()-t, reply, error)
    }
  }
  try {
    console.log(JSON.stringify({ startedAt, from: startedAt + Number(warm)*1000, end: startedAt + (+warm + +measure)*1000 }))
    const timer = setInterval(() => console.log(JSON.stringify({ seconds: Math.round((performance.now()-start)/1000),
      pending, failures, search: samples.search?.ms.length, facet: samples.facet?.ms.length })), 60000)
    try { await Promise.all(Array.from({length:count}, (_,i)=>worker(i))) }
    finally { clearInterval(timer) }
    const report = { startedAt, timestamp: new Date().toISOString(), version: 'public-develop-v1', count, peak, warm: +warm, measure: +measure, aborted, failures, connectionErrors }
    for (const [name, row] of Object.entries(samples)) report[name] = {
      client: summary(row.ms), full: summary(row.full), validated: summary(row.validated), upstreamHeader: summary(row.upstreamHeader), rps: aborted ? null : +(row.ms.length/Number(measure)).toFixed(2),
      bodyBytes: Math.round(row.bytes/(row.ms.length || 1)), reused: row.reused, errors: row.errors }
    writeFileSync(output, JSON.stringify(report,null,2))
    console.log(JSON.stringify(report))
    if (aborted || failures / attempts >= .01) process.exitCode = 1
  } finally { for (const session of connections) session.close() }
}
