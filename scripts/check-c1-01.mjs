import assert from 'node:assert/strict'

const web = process.env.ASP_WEB_URL ?? 'http://127.0.0.1:5173'
const scholar = process.env.ASP_SCHOLAR_URL ?? 'http://127.0.0.1:8082'
const traceId = 'c1-01-smoke'

/** 通过 Vite 的 API 入口检查网关和学者服务。 */
function request(base, path, accept = 'application/json') {
    return fetch(new URL(path, base), {
        headers: { Accept: accept, 'X-Trace-Id': traceId },
        signal: AbortSignal.timeout(12000),
    })
}

const ping = await request(web, '/api/v1/ping')
assert.equal(ping.status, 200)
assert.equal(ping.headers.get('x-trace-id'), traceId)
assert.deepEqual(await ping.json(), { code: 0, message: 'ok', data: { status: 'pong' }, traceId })
const legacy = await request(web, '/api/v1/ping', 'text/plain')
assert.equal(legacy.status, 200)
assert.equal(await legacy.text(), 'pong')
const unknown = await request(web, '/api/v1/c1-01-unknown')
assert.equal(unknown.status, 404)
assert.equal(unknown.headers.get('x-trace-id'), traceId)
assert.deepEqual(await unknown.json(), { code: 40401, message: 'Route not found', details: [], traceId })
console.log('PASS Web -> gateway -> scholar-service: JSON 200, text 200, traceId, unified 404')

if (!process.argv.includes('--http-only')) {
    const health = await request(scholar, '/actuator/health')
    const body = await health.json()
    assert.equal(body.components?.db?.status, 'UP', 'scholar-service MySQL')
    assert.equal(body.components?.elasticsearch?.status, 'UP', 'scholar-service Elasticsearch')
    assert.equal(health.status, 200)
    console.log('PASS scholar-service health: MySQL UP, Elasticsearch UP')
}
