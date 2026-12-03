import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { generateKeyPairSync, randomBytes, sign } from 'node:crypto'
import { existsSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'

const root = fileURLToPath(new URL('../../../', import.meta.url))
const dockerTag = 'scholaris-c102-' + randomBytes(5).toString('hex')
const mysqlImage = process.env.ASP_C102_MYSQL_IMAGE ?? 'mysql:8.0.45'
const redisImage = 'redis:7.4-alpine'
const buildImage = 'maven:3.9.11-eclipse-temurin-25'
const runtimeImage = 'eclipse-temurin:25-jre-jammy'
const origin = 'http://127.0.0.1:5173'
const password = 'c102-fixture-password'
// 此散列只属于隔离测试账号，不作为项目运行时默认口令。
const hash = '$2a$04$87rbfwkIF5Z5Y1CnKMYy8uLmnvv0H3T5GDDxNhFdEIiqjtl6Vg1Lu'
const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
const serviceKey = randomBytes(32).toString('hex')
const containers = []
let networkCreated = false
let gateway
let auth
let upstream

function docker(...args) {
    try {
        return execFileSync('docker', args, { encoding: 'utf8', timeout: 240_000, stdio: ['ignore', 'pipe', 'pipe'] }).trim()
    } catch (error) {
        // 不将含测试私钥和凭据的启动参数写入测试日志。
        throw new Error('Docker ' + args[0] + ' 执行失败，退出码 ' + (error.status ?? 'timeout'))
    }
}

function start(name, options, image, command = []) {
    docker('run', '-d', '--name', dockerTag + '-' + name, '--network', dockerTag, '--network-alias', name,
        ...options, image, ...command)
    containers.push(name)
}

function env(config) {
    return Object.entries(config).flatMap(([name, value]) => ['-e', name + '=' + value])
}

function url(name, port) {
    const binding = docker('port', dockerTag + '-' + name, port + '/tcp')
    return 'http://' + binding
}

function sql(statement) {
    return docker('exec', '-e', 'MYSQL_PWD=c102-root-fixture', dockerTag + '-mysql', 'mysql',
        '--protocol=TCP', '-h', '127.0.0.1', '-uroot', '-N', '-B', 'asp', '-e', statement)
}

async function until(probe, label) {
    for (let count = 0; count < 75; count += 1) {
        try {
            if (await probe()) return
        } catch {
            // 容器启动期间连接尚未可用。
        }
        await delay(1000)
    }
    throw new Error(label + ' 未就绪')
}

function java(service, configuration, port) {
    const jar = join(root, 'services', service, 'target', service + '-0.1.0-SNAPSHOT.jar')
    const containerJar = '/c102.jar'
    assert.ok(existsSync(jar), '先用 JDK 25 构建 ' + service)
    start(service, [
        '-p', '127.0.0.1::' + port, '--mount', 'type=bind,source=' + resolve(jar) + ',target=' + containerJar + ',readonly',
        ...env({ ASP_SERVER_ADDRESS: '0.0.0.0', ASP_SERVER_PORT: port, ...configuration }),
    ], runtimeImage, ['java', '-jar', containerJar])
    return url(service, port)
}

before(async () => {
    docker('network', 'create', dockerTag)
    networkCreated = true
    start('mysql', [
        '--mount', 'type=bind,source=' + join(root, 'infra', 'db', 'migration', 'V1__baseline.sql')
            + ',target=/docker-entrypoint-initdb.d/V1__baseline.sql,readonly',
        ...env({ MYSQL_ROOT_PASSWORD: 'c102-root-fixture', MYSQL_DATABASE: 'asp', MYSQL_USER: 'asp',
            MYSQL_PASSWORD: 'c102-db-fixture' }),
    ], mysqlImage, ['--default-time-zone=+00:00'])
    start('redis', [], redisImage)
    await until(() => sql('SELECT COUNT(*) FROM sys_user') === '0', 'MySQL 基线')
    sql("INSERT INTO sys_user (id, username, password_hash, status) VALUES "
        + "(1, 'reader_fixture', '" + hash + "', 'active'), (2, 'disabled_fixture', '" + hash + "', 'disabled'), "
        + "(3, 'collector_fixture', '" + hash + "', 'active'), (4, 'auditor_fixture', '" + hash + "', 'active')")
    sql("INSERT INTO sys_role (id, code, name) VALUES (20, 'fixture_collector', 'Fixture collector'), "
        + "(21, 'fixture_auditor', 'Fixture auditor')")
    sql("INSERT INTO sys_role_permission (role_id, permission_code) "
        + "VALUES (20, 'collection:manage'), (21, 'data:govern')")
    sql("INSERT INTO sys_user_role (id, account_id, role_id) VALUES (20, 3, 20), (21, 4, 21)")

    const publicDer = publicKey.export({ type: 'spki', format: 'der' }).toString('base64')
    const shared = { ASP_AUTH_JWT_PUBLIC_KEY: publicDer, ASP_AUTH_SERVICE_KEY: serviceKey }
    auth = java('auth-service', {
        ...shared,
        ASP_AUTH_JWT_PRIVATE_KEY: privateKey.export({ type: 'pkcs8', format: 'der' }).toString('base64'),
        ASP_AUTH_BOOTSTRAP_USERNAME: 'admin_fixture', ASP_AUTH_BOOTSTRAP_PASSWORD_HASH: hash,
        ASP_DB_URL: 'jdbc:mysql://mysql:3306/asp?serverTimezone=UTC',
        ASP_DB_USER: 'asp', ASP_DB_PASSWORD: 'c102-db-fixture', ASP_REDIS_HOST: 'redis',
        ASP_AUTH_ALLOWED_ORIGINS: origin, ASP_AUTH_LOGIN_ATTEMPTS: '3',
    }, 8081)
    const gatewayJar = join(root, 'services', 'gateway', 'target', 'gateway-0.1.0-SNAPSHOT.jar')
    assert.ok(existsSync(gatewayJar), '先用 JDK 25 构建 gateway')
    // 夹具复用打包产物里的 Spring MVC 和 commons，直接验证服务端拦截器。
    start('upstream', [
        '-p', '127.0.0.1::8085', '-w', '/fixture',
        '--mount', 'type=bind,source=' + gatewayJar + ',target=/fixture-runtime.jar,readonly',
        '--mount', 'type=bind,source=' + join(root, 'tests', 'integration', 'auth', 'IdentityEcho.java')
            + ',target=/IdentityEcho.java,readonly',
        ...env({ ...shared, ASP_AUTH_SERVICE_URL: 'http://auth-service:8081' }),
    ], buildImage, ['sh', '-ec',
        'jar xf "$1" BOOT-INF/lib; exec java -cp "BOOT-INF/lib/*" "$2" --server.port=8085',
        'fixture', '/fixture-runtime.jar', '/IdentityEcho.java'])
    upstream = url('upstream', 8085)
    gateway = java('gateway', {
        ...shared,
        ASP_AUTH_SERVICE_URL: 'http://auth-service:8081', ASP_ADMIN_SERVICE_URL: 'http://upstream:8085',
        ASP_SCHOLAR_SERVICE_URL: 'http://upstream:8085', ASP_SEARCH_SERVICE_URL: 'http://upstream:8085',
    }, 8080)
    await until(async () => (await request('/health/live', {}, auth)).ok
        && (await request('/api/v1/search/outputs')).ok
        && sql("SELECT COUNT(*) FROM sys_user WHERE username = 'admin_fixture'") === '1', '认证与网关')
    console.log('JDK 25，' + mysqlImage + '，' + redisImage + '，数据库由仓库 V1 基线初始化')
})

after(() => {
    for (const name of containers.reverse()) {
        try { docker('rm', '-f', '-v', dockerTag + '-' + name) } catch { console.error('清理失败 ' + dockerTag + '-' + name) }
    }
    if (networkCreated) {
        docker('network', 'rm', dockerTag)
    }
})

function request(path, options = {}, base = gateway) {
    return fetch(base + path, { ...options, signal: AbortSignal.timeout(7000) })
}

async function login(username, input = password) {
    return request('/api/v1/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Trace-Id': 'c102-login' },
        body: JSON.stringify({ username, password: input }),
    })
}

async function issued(response) {
    assert.equal(response.status, 200)
    assert.equal(response.headers.get('cache-control'), 'no-store')
    const cookie = response.headers.get('set-cookie')
    assert.ok(cookie?.startsWith('refresh_token='))
    for (const attribute of ['Secure', 'HttpOnly', 'SameSite=Strict', 'Path=/api/v1/auth']) {
        assert.ok(cookie.includes(attribute), '刷新 Cookie 包含 ' + attribute)
    }
    const body = await response.json()
    assert.equal(body.code, 0)
    assert.equal(body.traceId, response.headers.get('x-trace-id'))
    assert.equal(body.data.expiresIn, 900)
    return { ...body.data, cookie: cookie.split(';')[0] }
}

function sessionAction(action, session, overrides = {}) {
    return request('/api/v1/auth/' + action, {
        method: 'POST',
        headers: { cookie: session.cookie, origin, 'x-csrf-token': session.csrfToken, ...overrides },
    })
}

function bearer(token) { return { authorization: 'Bearer ' + token } }

async function expectError(response, status) {
    assert.equal(response.status, status)
    const body = await response.json()
    assert.equal(body.code, status * 100 + 1)
    assert.equal(body.traceId, response.headers.get('x-trace-id'))
    assert.deepEqual(body.details, [])
    assert.deepEqual(Object.keys(body).sort(), ['code', 'details', 'message', 'traceId'])
}

function expired(token) {
    const [header, payload] = token.split('.')
    const claims = JSON.parse(Buffer.from(payload, 'base64url'))
    claims.exp = Math.floor(Date.now() / 1000) - 1
    const data = header + '.' + Buffer.from(JSON.stringify(claims)).toString('base64url')
    return data + '.' + sign('sha256', Buffer.from(data), privateKey).toString('base64url')
}

test('证据一 · 登录、JWT、当前身份、刷新轮换、重用、退出和审计', async () => {
    await expectError(await login('unused_fixture', 'incorrect'), 401)
    await expectError(await login('disabled_fixture'), 403)
    const original = await issued(await login('reader_fixture'))
    assert.deepEqual(original.identity, { accountId: '1', username: 'reader_fixture', permissions: [], scholarId: null })
    const me = await request('/api/v1/auth/me', { headers: bearer(original.accessToken) })
    assert.equal(me.status, 200)
    assert.deepEqual((await me.json()).data, original.identity)
    await expectError(await request('/api/v1/auth/me', { headers: bearer(expired(original.accessToken)) }), 401)
    await expectError(await sessionAction('refresh', original, { 'x-csrf-token': 'fixture-mismatch' }), 403)
    await expectError(await sessionAction('refresh', original, { origin: 'http://localhost:5173' }), 403)

    const next = await issued(await sessionAction('refresh', original))
    assert.ok(next.cookie !== original.cookie, '刷新必须轮换 Cookie')
    assert.ok(next.accessToken !== original.accessToken, '刷新必须签发新访问令牌')
    await expectError(await sessionAction('refresh', original), 401)
    await expectError(await request('/api/v1/auth/me', { headers: bearer(next.accessToken) }), 401)
    await expectError(await sessionAction('refresh', next), 401)

    const parallel = await issued(await login('reader_fixture'))
    const results = await Promise.all([sessionAction('refresh', parallel), sessionAction('refresh', parallel)])
    assert.deepEqual(results.map(response => response.status).sort(), [200, 401])
    const winner = await issued(results.find(response => response.status === 200))
    await expectError(await request('/api/v1/auth/me', { headers: bearer(winner.accessToken) }), 401)

    const fresh = await issued(await login('reader_fixture'))
    const logout = await sessionAction('logout', fresh)
    assert.equal(logout.status, 200)
    assert.equal((await logout.json()).data.revoked, true)
    assert.ok(logout.headers.get('set-cookie')?.includes('Max-Age=0'))
    await expectError(await request('/api/v1/auth/me', { headers: bearer(fresh.accessToken) }), 401)
    await expectError(await sessionAction('refresh', fresh), 401)
    assert.equal(sql("SELECT COUNT(*) FROM sys_audit_log WHERE action = 'auth.logout' AND result = 'success'"), '1')
    assert.equal(sql("SELECT JSON_UNQUOTE(JSON_EXTRACT(after_value, '$.session')) "
        + "FROM sys_audit_log WHERE action = 'auth.logout'"), 'revoked')
    assert.equal(sql("SELECT COUNT(*) FROM sys_audit_log WHERE action = 'auth.login' AND result = 'invalid'"), '1')
    console.log('会话证据：401/403、JWT 到期、轮换与重用撤销、退出撤销、认证审计均通过')
})

test('证据二 · 网关权限、服务侧对象授权与动态撤权', async () => {
    const spoofed = { 'X-User-Id': '999', 'X-User-Roles': 'forged', 'X-User-Permissions': 'permission:configure',
        'X-User-Service-Key': 'fixture-forged', 'X-Forwarded-User': 'forged' }
    const publicResult = await request('/api/v1/search/outputs', { headers: spoofed })
    assert.equal(publicResult.status, 200)
    for (const name of Object.keys(spoofed)) {
        assert.equal(publicResult.headers.get('Echo-' + name), null)
    }
    const admin = await issued(await login('admin_fixture'))
    const reader = await issued(await login('reader_fixture'))
    const protectedPaths = ['/api/v1/admin/collection/tasks', '/api/v1/admin/claims',
        '/api/v1/admin/governance', '/api/v1/admin/audit', '/api/v1/admin/accounts/1/permissions/grant']
    for (const path of protectedPaths) {
        const method = path.endsWith('/grant') ? 'POST' : 'GET'
        await expectError(await request(path, { method, headers: spoofed }), 401)
        await expectError(await request(path, { method, headers: { ...spoofed, ...bearer(reader.accessToken) } }), 403)
        const allowed = await request(path, { method, headers: { ...spoofed, ...bearer(admin.accessToken) } })
        assert.equal(allowed.status, 200)
        assert.equal(allowed.headers.get('echo-x-user-id'), admin.identity.accountId)
        assert.equal(allowed.headers.get('echo-x-user-roles'), 'administrator')
        assert.equal(allowed.headers.get('echo-x-forwarded-user'), null)
        assert.deepEqual(allowed.headers.get('echo-x-user-permissions')?.split(','),
            ['claim:review', 'collection:manage', 'data:govern', 'permission:configure'])
    }
    const collector = await issued(await login('collector_fixture'))
    const auditor = await issued(await login('auditor_fixture'))
    await expectError(await request('/api/v1/admin/audit', { headers: bearer(collector.accessToken) }), 403)
    assert.equal((await request('/api/v1/admin/audit', { headers: bearer(auditor.accessToken) })).status, 200)

    const ownedPath = '/fixture/owned/' + admin.identity.accountId
    await expectError(await request(ownedPath, { headers: spoofed }, upstream), 401)
    await expectError(await request(ownedPath, { headers: bearer(reader.accessToken) }, upstream), 403)
    const owned = await request(ownedPath, { headers: bearer(admin.accessToken) }, upstream)
    assert.equal(owned.status, 200)
    assert.deepEqual(await owned.json(), { object: 'fixture-private' })
    const foreign = await request('/fixture/owned/1', { headers: bearer(admin.accessToken) }, upstream)
    await expectError(foreign, 403)

    await expectError(await request('/internal/auth/session', { headers: bearer(admin.accessToken) }, auth), 403)
    sql("UPDATE sys_user_role SET revoked_at = UTC_TIMESTAMP(6) WHERE account_id = " + admin.identity.accountId)
    await expectError(await request(protectedPaths[0], { headers: bearer(admin.accessToken) }), 403)
    await expectError(await request(ownedPath, { headers: bearer(admin.accessToken) }, upstream), 403)
    sql("UPDATE sys_user SET token_version = token_version + 1 WHERE username = 'admin_fixture'")
    await expectError(await request('/api/v1/auth/me', { headers: bearer(admin.accessToken) }), 401)
    await expectError(await request(ownedPath, { headers: bearer(admin.accessToken) }, upstream), 401)

    for (let attempt = 0; attempt < 3; attempt += 1) {
        await expectError(await login('reader_fixture', 'incorrect'), 401)
    }
    const limited = await login('reader_fixture', 'incorrect')
    assert.match(limited.headers.get('retry-after') ?? '', /^[1-9][0-9]*$/)
    await expectError(limited, 429)
    docker('stop', dockerTag + '-auth-service')
    await expectError(await request(protectedPaths[0], { headers: bearer(reader.accessToken) }), 503)
    console.log('授权证据：四类网关权限含审计查询，服务侧角色与对象归属、实时撤权、版本校验、限流和依赖故障均通过')
})
