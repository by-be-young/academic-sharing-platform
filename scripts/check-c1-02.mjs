import assert from 'node:assert/strict'
import { randomBytes } from 'node:crypto'
import { spawn, spawnSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const database = 'asp_c102_' + Date.now()
const prefix = database + ':'
const password = randomBytes(24).toString('base64url')
const jwtSecret = randomBytes(48).toString('base64url')
const serviceSecret = randomBytes(48).toString('base64url')
const databasePassword = randomBytes(32).toString('base64url')
const origin = 'https://c1-02.example.test'
const base = 'http://127.0.0.1:28080'
const children = []
const logs = []
const sensitive = [password, jwtSecret, serviceSecret, databasePassword]
const env = {
    ...process.env,
    ASP_AUTH_JWT_SECRET: jwtSecret, ASP_SERVICE_TOKEN: serviceSecret,
    ASP_AUTH_ALLOWED_ORIGINS: origin, ASP_AUTH_URL: 'http://127.0.0.1:28081',
    ASP_DB_URL: 'jdbc:mysql://127.0.0.1:3307/' + database + '?serverTimezone=UTC',
    ASP_DB_USER: database, ASP_DB_PASSWORD: databasePassword,
    ASP_AUTH_BOOTSTRAP_ENABLED: 'true', ASP_AUTH_BOOTSTRAP_USERNAME: 'c1_admin',
    ASP_AUTH_BOOTSTRAP_PASSWORD: password,
    ASP_AUTH_PORT: '28081', ASP_GATEWAY_PORT: '28080', ASP_SCHOLAR_PORT: '28082',
    ASP_SCHOLAR_URL: 'http://127.0.0.1:28082', ASP_AUTH_REDIS_PREFIX: prefix,
}

// 数据库命令只用于脚本自己创建的隔离测试库，凭据在容器内读取。
function sql(command) {
    const reply = spawnSync('docker', ['exec', '-i', 'scholaris-mysql', 'sh', '-c',
        'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --batch --skip-column-names'],
    { input: command, encoding: 'utf8', windowsHide: true, cwd: root })
    if (reply.status !== 0) {
        const detail = (reply.stderr ?? '').split('\n').filter(line => line.startsWith('ERROR')).join(' ')
        const safe = sensitive.reduce((text, value) => value ? text.split(value).join('[redacted]') : text, detail)
        throw new Error('isolated database command failed: ' + safe)
    }
    return reply.stdout.trim()
}

function start(module) {
    const child = spawn('java', ['-jar', resolve(root, 'services', module, 'target', module + '-0.1.0-SNAPSHOT.jar')],
        { env, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'], cwd: root })
    children.push(child)
    child.stdout.on('data', data => logs.push(data.toString()))
    child.stderr.on('data', data => logs.push(data.toString()))
    child.on('error', () => logs.push('Test process start failed'))
}

async function ready(port) {
    for (let attempt = 0; attempt < 90; attempt++) {
        if (children.some(child => child.exitCode !== null)) throw new Error('Java test process exited; check local dependencies and configuration')
        try {
            const response = await fetch('http://127.0.0.1:' + port + '/actuator/health',
                { signal: AbortSignal.timeout(2000) })
            if (response.ok) return
        } catch {}
        await delay(500)
    }
    throw new Error('Test service readiness timeout')
}

async function call(path, { method = 'GET', token, cookie, csrf, requestOrigin, body, extraHeaders = {} } = {}) {
    const headers = { 'X-Trace-Id': 'c1-02-test', ...extraHeaders }
    if (token) headers.Authorization = 'Bearer ' + token
    if (cookie) headers.Cookie = cookie
    if (csrf) headers['X-CSRF-Token'] = csrf
    if (requestOrigin) headers.Origin = requestOrigin
    if (body !== undefined) headers['Content-Type'] = 'application/json'
    const response = await fetch(base + path, { method, headers,
        body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(12000) })
    const payload = await response.json()
    return { status: response.status, payload, headers: response.headers }
}

function session(result) {
    assert.equal(result.status, 200, 'auth operation succeeds')
    assert.equal(result.payload.code, 0)
    assert.equal(result.payload.data.expiresIn, 900)
    assert.equal(result.headers.get('cache-control'), 'no-store')
    assert.equal(result.headers.get('x-trace-id'), 'c1-02-test')
    const cookie = result.headers.get('set-cookie')
    assert.ok(cookie?.includes('HttpOnly') && cookie.includes('Secure') && cookie.includes('SameSite=Strict'))
    const credentials = { token: result.payload.data.accessToken, csrf: result.payload.data.csrfToken,
        cookie: cookie.split(';')[0], requestOrigin: origin }
    sensitive.push(credentials.token, credentials.csrf, credentials.cookie.split('=')[1])
    return credentials
}
async function login(username = 'c1_admin') {
    return session(await call('/api/v1/auth/login', { method: 'POST', body: { username, password } }))
}
async function expectStatus(path, options, expected) {
    const result = await call(path, options)
    assert.equal(result.status, expected, 'expected HTTP status for ' + path)
    assert.equal(result.payload.code, expected * 100 + 1)
    return result
}

try {
    sql('CREATE DATABASE ' + database + ' CHARACTER SET utf8mb4;')
    sql("CREATE USER '" + database + "'@'%' IDENTIFIED BY '" + databasePassword
        + "'; GRANT ALL PRIVILEGES ON " + database + ".* TO '" + database + "'@'%';")
    sql('USE ' + database + ';\n' + readFileSync(resolve(root, 'infra/db/migration/V1__baseline.sql'), 'utf8').replace(/^\uFEFF/, ''))
    start('auth-service')
    await ready(28081)
    sql('USE ' + database + "; INSERT INTO sys_user(id,username,password_hash) SELECT 9000002,'c1_member',password_hash FROM sys_user WHERE id=9000001;")
    start('gateway'); start('scholar-service')
    await ready(28080); await ready(28082)

    const credentials = await login()
    assert.equal((await call('/api/v1/auth/me', credentials)).payload.data.permissions.length, 4)
    await expectStatus('/api/v1/auth/me', { extraHeaders: { 'X-User-Id': '9000001', 'X-ASP-Account-Id': '9000001' } }, 401)
    await expectStatus('/api/v1/auth/me', { token: credentials.token + 'bad' }, 401)
    console.log('PASS login/current identity, JWT signature and forged identity-header rejection')

    await expectStatus('/api/v1/auth/refresh', { ...credentials, method: 'POST', requestOrigin: 'https://evil.example' }, 403)
    await expectStatus('/api/v1/auth/refresh', { ...credentials, method: 'POST', csrf: 'invalid' }, 403)
    const rotated = session(await call('/api/v1/auth/refresh', { ...credentials, method: 'POST' }))
    assert.ok(rotated.cookie !== credentials.cookie, 'refresh rotates')
    await expectStatus('/api/v1/auth/refresh', { ...credentials, method: 'POST' }, 401)
    await expectStatus('/api/v1/auth/me', rotated, 401)
    console.log('PASS refresh rotation/reuse revocation and Origin/CSRF validation')

    const concurrent = await login()
    const races = await Promise.all([call('/api/v1/auth/refresh', { ...concurrent, method: 'POST' }),
        call('/api/v1/auth/refresh', { ...concurrent, method: 'POST' })])
    assert.deepEqual(races.map(item => item.status).sort(), [200, 401])
    const winning = session(races.find(item => item.status === 200))
    await expectStatus('/api/v1/auth/me', winning, 401)
    console.log('PASS concurrent refresh has one winner and revokes reused session')

    const logout = await login()
    const ended = await call('/api/v1/auth/logout', { ...logout, method: 'POST' })
    assert.equal(ended.status, 200); assert.equal(ended.payload.data.revoked, true)
    assert.ok(ended.headers.get('set-cookie').includes('Max-Age=0'))
    await expectStatus('/api/v1/auth/me', logout, 401)
    await expectStatus('/api/v1/auth/refresh', { ...logout, method: 'POST' }, 401)
    console.log('PASS logout revokes access and refresh tokens')

    const member = await login('c1_member')
    for (const path of ['/api/v1/admin/collection/tasks', '/api/v1/admin/claims',
        '/api/v1/admin/governance', '/api/v1/admin/accounts/9000001/permissions/grant']) {
        await expectStatus(path, member, 403)
    }
    // 同一令牌实时观察角色授予和撤销，无需等待 JWT 到期。
    sql('USE ' + database + "; INSERT INTO sys_role(id,code,name) VALUES (9000002,'test-reviewer','测试审核角色'); INSERT INTO sys_role_permission VALUES (9000002,'claim:review'); INSERT INTO sys_user_role(id,account_id,role_id) VALUES (9000002,9000002,9000002);")
    const granted = await call('/api/v1/admin/claims', member)
    assert.equal(granted.status, 404, 'authorized request reaches business skeleton')
    assert.equal((await call('/api/v1/auth/me', member)).payload.data.permissions[0], 'claim:review')
    sql('USE ' + database + '; UPDATE sys_user_role SET revoked_at=UTC_TIMESTAMP(6) WHERE id=9000002;')
    await expectStatus('/api/v1/admin/claims', member, 403)
    const direct = await fetch('http://127.0.0.1:28082/api/v1/admin/claims',
        { headers: { Authorization: 'Bearer ' + member.token, 'X-ASP-Permissions': 'claim:review' } })
    assert.equal(direct.status, 403, 'direct service rejects forged permission header')
    sql('USE ' + database + '; UPDATE sys_user SET token_version=token_version+1 WHERE id=9000002;')
    await expectStatus('/api/v1/auth/me', member, 401)
    console.log('PASS four permissions, live revoke/version checks and direct-service authorization')

    for (let attempt = 0; attempt < 5; attempt++) {
        await expectStatus('/api/v1/auth/login',
            { method: 'POST', body: { username: 'unknown', password: 'synthetic-wrong-password' } }, 401)
    }
    const limited = await expectStatus('/api/v1/auth/login',
        { method: 'POST', body: { username: 'unknown', password: 'synthetic-wrong-password' } }, 429)
    assert.ok(Number(limited.headers.get('retry-after')) > 0)

    const auditCount = Number(sql('USE ' + database + "; SELECT COUNT(*) FROM sys_audit_log WHERE trace_id='c1-02-test' AND action IN ('auth.login','auth.logout');"))
    assert.ok(auditCount > 0, 'authentication actions audited')
    const audit = sql('USE ' + database + '; SELECT COALESCE(detail,\'\'),before_value,after_value FROM sys_audit_log;')
    const output = logs.join('') + audit
    assert.ok(!sensitive.some(value => value && output.includes(value)), 'logs and audit contain no raw credentials')
    console.log('PASS failure rate limiting, credential-free logs and auth audit')
    console.log('RESULT: C1-02 real MySQL/Redis integration passed; isolated database ' + database)
} finally {
    for (const child of children) child.kill()
}
