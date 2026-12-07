import assert from 'node:assert/strict'

/**
 * C1-06 验收脚本：对着已启动的网关校验门户与四类成果详情。
 * 前置：五个核心容器健康、asp 库已导入 services/output-service/docs/sample-data.sql、
 * scholar-service(8082)、output-service(8084)、gateway(8080) 已启动。
 */
const gateway = process.env.ASP_GATEWAY_URL ?? 'http://127.0.0.1:8080'
const trace = 'c1-06-smoke'

async function call(path) {
    const response = await fetch(new URL(path, gateway), {
        headers: { Accept: 'application/json', 'X-Trace-Id': trace },
        signal: AbortSignal.timeout(12000),
    })
    const body = await response.json()
    return { status: response.status, body, header: response.headers.get('x-trace-id') }
}

function assertEnvelope(result, status) {
    assert.equal(result.status, status, 'unexpected HTTP status for ' + status)
    assert.equal(result.header, trace, 'X-Trace-Id 必须原样回传')
    assert.equal(result.body.traceId, trace, '响应体 traceId 与请求头一致')
}

const portal = await call('/api/v1/scholars/900001')
assertEnvelope(portal, 200)
assert.equal(portal.body.data.scholar.claimState, 'claimed')
assert.deepEqual(portal.body.data.researchFields, ['0812'])
assert.equal(portal.body.data.outputCounts.paper, 1)
assert.equal(portal.body.data.panelStatus.researchFields.state, 'ready')
assert.equal(portal.body.data.panelStatus.outputCounts.state, 'ready')
assert.ok(!('hIndex' in portal.body.data.scholar), '门户不得返回 h-index')
assert.ok(!('title' in portal.body.data.scholar), '门户不得返回职称')
console.log('PASS 门户：档案、领域、四类计数、panelStatus 与 traceId')

const expectedTypes = new Map([
    ['900001', 'paper'],
    ['900002', 'patent'],
    ['900003', 'project'],
    ['900004', 'award'],
])
for (const [id, type] of expectedTypes) {
    const detail = await call('/api/v1/outputs/' + id)
    assertEnvelope(detail, 200)
    assert.equal(detail.body.data.summary.type, type)
    assert.equal(detail.body.data.typeDetails.type, type, 'summary.type 与 typeDetails.type 必须一致')
    assert.ok(Array.isArray(detail.body.data.sources), 'sources 必须是数组')
    assert.ok(Array.isArray(detail.body.data.authorships), 'authorships 必须是数组')
    assert.ok(Array.isArray(detail.body.data.fields), 'fields 必须是数组')
}
console.log('PASS 四类成果详情：判别字段一致、来源与署名可追溯')

const patent = await call('/api/v1/outputs/900002')
assert.equal(patent.body.data.typeDetails.applicationDate.precision, 'day')
const award = await call('/api/v1/outputs/900004')
assert.deepEqual(award.body.data.typeDetails.recipients, ['林一', '周样例'])
console.log('PASS 类型专属字段：专利日期精度、获奖者顺序')

const related = await call('/api/v1/outputs/900001/related')
assertEnvelope(related, 200)
assert.equal(related.body.data.basis, 'publicTitleAndKeywords')
assert.ok(related.body.data.items.length <= 10)
assert.ok(!related.body.data.items.some(item => item.id === '900001'), '相关成果必须排除自身')
console.log('PASS 相关成果：basis 可解释、上限 10、排除自身')

const completeness = await call('/api/v1/outputs/900001/source-completeness')
assertEnvelope(completeness, 200)
assert.equal(completeness.body.data.sourceCount, 2)
assert.equal(completeness.body.data.registeredSourceCount, 1)
assert.ok(Array.isArray(completeness.body.data.missingFields))
console.log('PASS 来源完整度：来源计数与已准入来源数')

const hidden = await call('/api/v1/outputs/900005')
assert.equal(hidden.status, 403)
assert.equal(hidden.body.code, 40301)
assert.equal(hidden.body.data, undefined, '越权不得返回成果内容')
assert.equal(hidden.header, trace)

const missing = await call('/api/v1/outputs/999999')
assert.equal(missing.status, 404)
assert.equal(missing.body.code, 40401)
console.log('PASS 对象权限：非公开成果匿名 403、缺失成果 404，均不泄露维护信息')

console.log('RESULT: C1-06 门户与成果详情读接口在真实 MySQL 上通过')
