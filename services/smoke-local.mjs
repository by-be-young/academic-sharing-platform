import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'

const web = process.env.ASP_WEB_URL ?? 'http://127.0.0.1:5173'
const traceId = randomUUID()
const traceHeader = 'X-Trace-Id'

function request(path, headers = {}) {
    return fetch(new URL(path, web), { headers, signal: AbortSignal.timeout(12_000) })
}

const ping = await request('/api/v1/ping', { Accept: 'application/json', [traceHeader]: traceId })
assert.equal(ping.status, 200, 'Web → gateway → scholar-service')
assert.match(ping.headers.get('content-type') ?? '', /^application\/json\b/)
assert.equal(ping.headers.get(traceHeader), traceId)
assert.deepEqual(await ping.json(), { code: 0, message: 'OK', data: 'pong', traceId })
console.log('Web → gateway → scholar-service: HTTP 200, traceId=' + traceId)

const text = await request('/api/v1/ping')
assert.equal(text.status, 200)
assert.match(text.headers.get('content-type') ?? '', /^text\/plain\b/)
assert.match(text.headers.get(traceHeader) ?? '', /^[A-Za-z0-9_-]{1,64}$/)
assert.equal(await text.text(), 'pong')

for (const path of ['/api/v1/c1-01-unmapped', '/api/v1/scholars/c1-01-unimplemented']) {
    const missing = await request(path, { [traceHeader]: 'invalid trace value' })
    assert.equal(missing.status, 404, path)
    const generated = missing.headers.get(traceHeader)
    assert.match(generated ?? '', /^[A-Za-z0-9_-]{1,64}$/)
    assert.deepEqual(await missing.json(), { code: 40401, message: 'Not Found', details: [], traceId: generated })
}
console.log('Gateway and downstream HTTP 404: uniform error body and regenerated traceId')

const readiness = await request('/health/ready', { [traceHeader]: traceId })
const health = await readiness.json()
assert.equal(readiness.status, 200, JSON.stringify(health))
assert.equal(readiness.headers.get(traceHeader), traceId)
assert.deepEqual(health, { status: 'UP', components: { scholar: 'UP', search: 'UP' } })
console.log('Web → gateway → scholar-service → MySQL: UP')
console.log('Web → gateway → search-service → Elasticsearch: UP')
