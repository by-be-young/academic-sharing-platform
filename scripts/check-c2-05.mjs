#!/usr/bin/env node
import { spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, isAbsolute, join, relative, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

/**
 * C2-05 验证程序：在 services 下运行 scholar-service 的 Maven 验证，
 * 解析 surefire 报告中的 C2-05 HTTP 场景，并可按参数生成 HTML 报告与截图。
 *
 * 用法：
 *   node scripts/check-c2-05.mjs
 *   node scripts/check-c2-05.mjs --html <报告路径> --png <截图路径> --browser <Edge/Chrome 路径>
 *   C2_05_BROWSER=<浏览器路径> node scripts/check-c2-05.mjs --png <截图路径>
 *
 * 截图需要本机 Chromium 系浏览器可执行文件；未提供 --browser 时会读取 C2_05_BROWSER。
 */
const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const isWindows = process.platform === 'win32'
const options = parseArgs(process.argv.slice(2))

if (options.help) {
    printHelp()
    process.exit(0)
}

const requiredScenarios = [
    ['updatesPortalAndRecordsAuditWithNullSafeBeforeValue', '门户资料更新与审计（含空 ORCID）'],
    ['rejectsStaleVersionAndNonOwnerWithoutWrites', '版本冲突 409 与越权 403'],
    ['storesTwoObjectVisibilityAsOneJsonValueAndAuditsBothSides', '可见性两类对象整体保存与审计'],
    ['createsOutputWritesFactsAuditAndReusesSourceReference', '成果新增、事实写入与来源复用'],
    ['updatesPaperWithoutErasingUnspecifiedFieldsAndRejectsStaleVersion', '论文部分更新保留摘要与版本冲突'],
    ['unlinksOnlyScholarRelationAndKeepsOutputFact', '解除关联保留成果事实'],
    ['replaysSameIdempotencyKeyAndRejectsDifferentPayload', '幂等重放与载荷冲突 40902'],
    ['completenessIsOwnerOnlyAndReturnsOnlyMissingItems', '完善度仅维护人可读且只列缺失项'],
]

const browser = options.browser ?? process.env.C2_05_BROWSER ?? ''
if (options.png) {
    if (!browser) {
        console.error('使用 --png 时必须提供 --browser <浏览器路径>，或设置 C2_05_BROWSER。')
        process.exit(1)
    }
    if (!existsSync(browser)) {
        console.error('找不到浏览器：' + browser)
        process.exit(1)
    }
}

const command = isWindows ? 'mvnw.cmd' : './mvnw'
const commandDisplay = `${isWindows ? 'services\\mvnw.cmd' : './mvnw'} -B -ntp -pl scholar-service -am verify`
const startedAt = Date.now()
const maven = spawnSync(command, ['-B', '-ntp', '-pl', 'scholar-service', '-am', 'verify'], {
    cwd: join(repoRoot, 'services'),
    encoding: 'utf8',
    shell: isWindows,
    timeout: 10 * 60 * 1000,
    maxBuffer: 64 * 1024 * 1024,
    env: { ...process.env },
})
const output = [maven.stdout, maven.stderr].filter(Boolean).join('\n')
const summaries = [...output.matchAll(/Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)/g)]
    .map(match => ({
        tests: Number(match[1]),
        failures: Number(match[2]),
        errors: Number(match[3]),
        skipped: Number(match[4]),
    }))
const commons = summaries.length >= 2 ? summaries[0] : null
const scholar = summaries.length ? summaries[summaries.length - 1] : null
const buildSuccess = /BUILD SUCCESS/.test(output)

const httpSuite = readHttpSuite()
const commit = git(['rev-parse', 'HEAD'])
const commitShort = commit ? commit.slice(0, 7) : 'unknown'
const branch = git(['rev-parse', '--abbrev-ref', 'HEAD']) || 'unknown'
const timestamp = shanghaiNow()
const failures = []

if (maven.error) failures.push('Maven 启动失败：' + maven.error.message)
if (maven.status !== 0) failures.push('Maven 退出码：' + maven.status)
if (!buildSuccess) failures.push('Maven 未输出 BUILD SUCCESS')
if (!commons || commons.failures || commons.errors) failures.push('commons 测试存在失败或错误')
if (!scholar || scholar.failures || scholar.errors) failures.push('scholar-service 测试存在失败或错误')
if (!httpSuite) {
    failures.push('未找到 ScholarWriteHttpTest 报告')
} else {
    if (!output.includes('Running com.asp.scholar.ScholarWriteHttpTest')) {
        failures.push('本次 Maven 运行未执行 ScholarWriteHttpTest')
    }
    if (httpSuite.failures || httpSuite.errors) failures.push('C2-05 HTTP 用例存在失败或错误')
    if (httpSuite.tests !== httpSuite.names.length) failures.push('C2-05 HTTP 用例数量与报告明细不一致')
    if (httpSuite.missing.length) failures.push('缺少 C2-05 HTTP 场景：' + httpSuite.missing.join('、'))
}

const passed = failures.length === 0
const scenarioNames = httpSuite ? httpSuite.names.filter(name => requiredScenarios.some(([required]) => required === name)) : []
const reportContext = {
    passed,
    failures,
    timestamp,
    branch,
    commit,
    commitShort,
    commandDisplay,
    mavenExit: maven.status,
    buildSuccess,
    commons,
    scholar,
    httpSuite,
    scenarioNames,
    excerpt: mavenExcerpt(output),
}

console.log('C2-05 验证')
console.log(`分支: ${branch}`)
console.log(`验证时 HEAD: ${commit || 'unknown'}`)
console.log(`命令: ${commandDisplay}`)
console.log(`${passed ? 'PASS' : 'FAIL'}  Maven ${buildSuccess ? 'BUILD SUCCESS' : '未成功'}`)
if (scholar) {
    console.log(`${passed ? 'PASS' : 'FAIL'}  scholar-service：${scholar.tests} 项，${scholar.failures} 失败，${scholar.errors} 错误，${scholar.skipped} 跳过`)
}
if (httpSuite) {
    console.log(`${passed ? 'PASS' : 'FAIL'}  C2-05 HTTP 场景：${httpSuite.tests - httpSuite.missing.length}/${requiredScenarios.length} 必需场景，${httpSuite.failures} 失败，${httpSuite.errors} 错误`)
}
if (!passed) {
    console.log('失败项:')
    for (const failure of failures) console.log('  - ' + failure)
    const tail = output.split(/\r?\n/).slice(-40).join('\n')
    if (tail) console.log('\nMaven 输出尾部:\n' + tail)
}
console.log(`RESULT: ${passed ? 'PASS' : 'FAIL'}`)

if (options.html || options.png) {
    const html = options.html ?? options.png.replace(/\.png$/i, '.html')
    const htmlPath = resolveOutput(html)
    const pngPath = options.png ? resolveOutput(options.png) : null
    writeHtml(htmlPath, reportContext)
    console.log('报告: ' + displayPath(htmlPath))
    if (pngPath) {
        try {
            screenshot(htmlPath, pngPath, browser)
            console.log('截图: ' + displayPath(pngPath))
        } catch (failure) {
            console.error('截图失败：' + failure.message)
            process.exit(1)
        }
    }
}

process.exit(passed ? 0 : 1)

/** 命令行参数解析；相对路径最终以仓库根为基准解析。 */
function parseArgs(argv) {
    const parsed = { help: false }
    for (let i = 0; i < argv.length; i++) {
        const arg = argv[i]
        if (arg === '--help' || arg === '-h') parsed.help = true
        else if (arg === '--html') parsed.html = argv[++i]
        else if (arg === '--png') parsed.png = argv[++i]
        else if (arg === '--browser') parsed.browser = argv[++i]
        else {
            console.error('未知参数：' + arg)
            printHelp()
            process.exit(1)
        }
    }
    if ((parsed.html === undefined && argv.includes('--html')) || (parsed.png === undefined && argv.includes('--png'))) {
        console.error('--html 或 --png 后缺少路径。')
        process.exit(1)
    }
    return parsed
}

function printHelp() {
    console.log(`C2-05 验证程序
用法：
  node scripts/check-c2-05.mjs
  node scripts/check-c2-05.mjs --html <报告路径> --png <截图路径> --browser <Edge/Chrome 路径>
  C2_05_BROWSER=<浏览器路径> node scripts/check-c2-05.mjs --png <截图路径>

说明：
  - 在 services 目录运行 scholar-service 的 Maven verify；
  - 解析 surefire 中的 ScholarWriteHttpTest 报告，要求 8 个 C2-05 HTTP 场景全部运行通过；
  - 相对输出路径以仓库根为基准；截图需要本机 Chromium 系浏览器。`)
}

/** 读取本次运行生成的 C2-05 HTTP 报告；测试方法名称作为场景校验依据。 */
function readHttpSuite() {
    const path = join(repoRoot, 'services', 'scholar-service', 'target', 'surefire-reports',
        'TEST-com.asp.scholar.ScholarWriteHttpTest.xml')
    if (!existsSync(path)) return null
    if (statSync(path).mtimeMs < startedAt - 2000) return null
    const xml = readFileSync(path, 'utf8')
    const tag = xml.match(/<testsuite\b[^>]*>/)?.[0] ?? ''
    const attributes = new Map([...tag.matchAll(/([A-Za-z][A-Za-z0-9-]*)="(\d+)"/g)]
        .map(match => [match[1], Number(match[2])]))
    const attribute = name => attributes.get(name) ?? null
    const names = [...xml.matchAll(/<testcase\b[^>]*\bname="([^"]+)"/g)].map(match => match[1])
    const missing = requiredScenarios.map(([name]) => name).filter(name => !names.includes(name))
    return {
        tests: attribute('tests'),
        failures: attribute('failures'),
        errors: attribute('errors'),
        skipped: attribute('skipped'),
        names,
        missing,
    }
}

/** 写 HTML 报告；只写入命令行指定的输出路径。 */
function writeHtml(path, context) {
    mkdirSync(dirname(path), { recursive: true })
    writeFileSync(path, renderReport(context), 'utf8')
}

/** 用本机 Chromium 系浏览器无头截图；临时 profile 放在系统临时目录。 */
function screenshot(htmlPath, pngPath, browserPath) {
    mkdirSync(dirname(pngPath), { recursive: true })
    const profile = mkdtempSync(join(tmpdir(), 'c2-05-verify-'))
    try {
        const result = spawnSync(browserPath, [
            '--headless=new',
            '--disable-gpu',
            '--hide-scrollbars',
            '--no-first-run',
            '--disable-extensions',
            '--no-default-browser-check',
            '--window-size=1440,1240',
            `--user-data-dir=${profile}`,
            `--screenshot=${pngPath}`,
            pathToFileURL(htmlPath).href,
        ], { cwd: repoRoot, encoding: 'utf8', timeout: 120000 })
        if (result.error) throw new Error('浏览器启动失败：' + result.error.message)
        if (result.status !== 0) {
            throw new Error('浏览器退出码 ' + result.status + '：' + String(result.stderr ?? '').slice(-400))
        }
        if (!existsSync(pngPath) || statSync(pngPath).size === 0) throw new Error('浏览器未生成截图文件')
    } finally {
        rmSync(profile, { recursive: true, force: true })
    }
}

function git(args) {
    const result = spawnSync('git', args, { cwd: repoRoot, encoding: 'utf8' })
    return result.status === 0 ? (result.stdout ?? '').trim() : ''
}

function shanghaiNow() {
    const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Asia/Shanghai',
        year: 'numeric', month: '2-digit', day: '2-digit',
        hour: '2-digit', minute: '2-digit', second: '2-digit',
        hour12: false,
    }).formatToParts(new Date())
    const get = type => parts.find(part => part.type === type)?.value ?? ''
    return `${get('year')}-${get('month')}-${get('day')} ${get('hour')}:${get('minute')}:${get('second')} +08:00`
}

function mavenExcerpt(output) {
    const lines = output.split(/\r?\n/).filter(line =>
        /Tests run:|BUILD (SUCCESS|FAILURE)|Total time:|Finished at:/.test(line))
    return lines.slice(-6).join('\n') || '(未找到 Maven 摘要行)'
}

function resolveOutput(path) {
    return isAbsolute(path) ? path : resolve(repoRoot, path)
}

function displayPath(path) {
    const rel = relative(repoRoot, path)
    return rel && !rel.startsWith('..') ? rel.split('\\').join('/') : path
}

function escapeHtml(value) {
    return String(value ?? '').replace(/[&<>"']/g, char => ({
        '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
    })[char])
}

function renderReport(context) {
    const { passed, failures, timestamp, branch, commitShort, commandDisplay, mavenExit, commons, scholar, httpSuite } = context
    const suiteOk = httpSuite && httpSuite.failures === 0 && httpSuite.errors === 0
    const scenarioRows = requiredScenarios.map(([name, label]) => {
        const found = httpSuite?.names.includes(name)
        const state = found ? (suiteOk ? 'PASS' : 'SUITE FAIL') : 'MISSING'
        return `<div class="scenario">
            <div><strong>${escapeHtml(label)}</strong><code>${escapeHtml(name)}</code></div>
            <span class="${found && suiteOk ? 'pass' : 'fail'}">${escapeHtml(state)}</span>
        </div>`
    }).join('\n')
    const failureBlock = failures.length
        ? `<section class="panel failure">
            <h2>失败原因</h2>
            <ul>${failures.map(item => `<li>${escapeHtml(item)}</li>`).join('')}</ul>
          </section>`
        : ''
    const commonsText = commons ? `commons：${commons.tests} 项，${commons.failures} 失败，${commons.errors} 错误` : 'commons：未解析到'
    const requiredPassed = httpSuite
        ? requiredScenarios.length - httpSuite.missing.length
        : 0
    return `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<title>B 组 C2-05 验证报告</title>
<style>
  * { box-sizing: border-box; }
  body { margin: 0; background: #f3f6fb; color: #172033; font-family: "Microsoft YaHei", "Segoe UI", sans-serif; }
  .page { max-width: 1280px; margin: 0 auto; padding: 28px; }
  .hero { display: flex; align-items: center; justify-content: space-between; gap: 24px; padding: 24px 28px; border-radius: 18px; color: #fff; background: linear-gradient(135deg, #0f3d5e, #0e7490); }
  .hero.fail { background: linear-gradient(135deg, #7f1d1d, #b91c1c); }
  .eyebrow { font-size: 12px; letter-spacing: .12em; opacity: .78; }
  h1 { margin: 8px 0 6px; font-size: 32px; line-height: 1.15; }
  .hero p { margin: 0; font-size: 15px; opacity: .86; }
  .badge { flex: none; padding: 14px 20px; border-radius: 999px; font-size: 18px; font-weight: 800; background: #dcfce7; color: #166534; }
  .badge.bad { background: #fee2e2; color: #991b1b; }
  .meta { display: grid; grid-template-columns: 1.2fr 1fr 1fr .8fr; gap: 12px; margin-top: 16px; }
  .meta > div { background: #fff; border-radius: 12px; padding: 12px 14px; box-shadow: 0 1px 8px rgba(15, 23, 42, .05); }
  .meta span { display: block; font-size: 11px; color: #64748b; margin-bottom: 4px; }
  .meta strong { font-size: 13px; font-weight: 700; }
  .command { display: flex; align-items: center; gap: 12px; margin-top: 12px; padding: 12px 14px; background: #fff; border-radius: 12px; box-shadow: 0 1px 8px rgba(15, 23, 42, .05); }
  .command span { flex: none; font-size: 11px; color: #64748b; }
  .command code { font-family: Consolas, "Courier New", monospace; font-size: 12px; color: #0f172a; }
  .stats { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-top: 12px; }
  .stat { background: #fff; border-radius: 12px; padding: 14px 16px; box-shadow: 0 1px 8px rgba(15, 23, 42, .05); }
  .stat span { display: block; font-size: 11px; color: #64748b; }
  .stat strong { display: block; margin: 2px 0; font-size: 28px; line-height: 1.1; }
  .stat small { font-size: 11px; color: #64748b; }
  .panel { margin-top: 14px; padding: 18px 20px; background: #fff; border-radius: 14px; box-shadow: 0 1px 8px rgba(15, 23, 42, .05); }
  .panel h2 { margin: 0 0 12px; font-size: 17px; }
  .scenarios { display: grid; gap: 7px; }
  .scenario { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 8px 10px; background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 10px; }
  .scenario strong { display: block; font-size: 13px; }
  .scenario code { display: block; margin-top: 2px; font-family: Consolas, "Courier New", monospace; font-size: 10px; color: #64748b; }
  .pass { color: #15803d; font-weight: 800; font-size: 12px; }
  .fail { color: #b91c1c; font-weight: 800; font-size: 12px; }
  pre { margin: 0; padding: 14px 16px; border-radius: 10px; background: #0f172a; color: #e2e8f0; font-family: Consolas, "Courier New", monospace; font-size: 12px; line-height: 1.6; white-space: pre-wrap; }
  .failure { border: 1px solid #fecaca; background: #fef2f2; }
  .failure h2, .failure li { color: #991b1b; }
  footer { margin-top: 14px; color: #64748b; font-size: 11px; line-height: 1.55; }
</style>
</head>
<body>
<div class="page">
  <header class="hero ${passed ? '' : 'fail'}">
    <div>
      <div class="eyebrow">SCHOLARIS · 代码编写第二阶段</div>
      <h1>B 组 C2-05 验证报告</h1>
      <p>学者门户维护与成果管理</p>
    </div>
    <div class="badge ${passed ? '' : 'bad'}">${passed ? 'PASS 全部通过' : 'FAIL 未通过'}</div>
  </header>

  <section class="meta">
    <div><span>执行时间</span><strong>${escapeHtml(timestamp)}</strong></div>
    <div><span>分支</span><strong>${escapeHtml(branch)}</strong></div>
    <div><span>验证时 HEAD</span><strong><code>${escapeHtml(commitShort)}</code></strong></div>
    <div><span>Maven 退出码</span><strong>${escapeHtml(mavenExit)}</strong></div>
  </section>

  <section class="command">
    <span>验证命令</span>
    <code>${escapeHtml(commandDisplay)}</code>
  </section>

  <section class="stats">
    <div class="stat"><span>scholar-service 测试</span><strong>${scholar?.tests ?? '—'}</strong><small>${commonsText}</small></div>
    <div class="stat"><span>失败 / 错误</span><strong>${scholar ? scholar.failures + scholar.errors : '—'}</strong><small>failures + errors</small></div>
    <div class="stat"><span>跳过</span><strong>${scholar?.skipped ?? '—'}</strong><small>MySQL 专属用例按设计跳过</small></div>
    <div class="stat"><span>C2-05 HTTP</span><strong>${httpSuite?.tests ?? '—'}</strong><small>必需场景 ${requiredPassed}/${requiredScenarios.length}</small></div>
  </section>

  <section class="panel">
    <h2>C2-05 HTTP 验证场景</h2>
    <div class="scenarios">
${scenarioRows}
    </div>
  </section>

  <section class="panel">
    <h2>Maven 关键输出</h2>
    <pre>${escapeHtml(context.excerpt)}</pre>
  </section>
${failureBlock}
  <footer>
    由 scripts/check-c2-05.mjs 执行；结果来自当前工作区实际运行。验证使用 H2 MySQL 模式与认证、ES 替身；跳过项为 MySQL 专属用例；真实 MySQL 并发、真实网关/ES 联调及 C2-08 前端未在本轮执行。
  </footer>
</div>
</body>
</html>`
}
