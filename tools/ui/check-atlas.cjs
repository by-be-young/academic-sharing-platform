/** C2-12 生产包浏览器走查。模拟网关失败与部分成功场景，避免操作真实账号。 */
const { chromium } = require(process.env.ASP_PLAYWRIGHT_MODULE || 'playwright')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
// 四个主页面与全部子页面的规范地址
const routes = ['/', '/archive/outputs', '/archive/scholars', '/archive/scholars/1', '/archive/outputs/1',
    '/stats/overview', '/stats/institutions', '/stats/trends', '/stats/network',
    '/archive/scholars/1/claim', '/workbench/claims', '/workbench/profile', '/workbench/admin/collection',
    '/workbench/admin/claims', '/workbench/admin/governance', '/workbench/admin/audit', '/workbench/admin/access',
    '/docs', '/login', '/ui-kit', '/missing']
// 旧地址必须落到规范地址并保留查询参数：[旧地址, 规范路径, 查询串]
const legacy = [
    ['/search?q=graph&page=2', '/archive/outputs', '?q=graph&page=2'],
    ['/scholars?q=lin', '/archive/scholars', '?q=lin'],
    ['/outputs/1', '/archive/outputs/1', ''],
    ['/claim?scholar=1&previous=old', '/archive/scholars/1/claim', '?previous=old'],
    ['/claim/status', '/workbench/claims', ''],
    ['/profile/manage?scholar=1', '/workbench/profile', '?scholar=1'],
    ['/admin/audit?traceId=t1', '/workbench/admin/audit', '?traceId=t1'],
    ['/stats?field=0812&scholar=1', '/stats/overview', '?field=0812&scholar=1'],
    ['/stats?tab=ranking&field=AI', '/stats/institutions', '?field=AI'],
    ['/stats?tab=network&field=AI', '/stats/network', '?field=AI'],
]
const shots = ['/stats/overview', '/archive/outputs', '/archive/scholars', '/workbench/claims', '/workbench/profile?scholar=1', '/workbench/admin/claims', '/workbench/admin/collection', '/workbench/admin/governance', '/workbench/admin/audit', '/workbench/admin/access', '/ui-kit']
const stability = {}

async function check() {
    const { preview } = await import('vite')
    const server = await preview({ root: 'apps/web', configFile: false, preview: { host: '127.0.0.1', port: 4192 } })
    const errors = []
    let browser
    try {
        browser = await chromium.launch({ executablePath: process.env.ASP_CHROME_EXECUTABLE })
        for (const width of [1366, 1024, 375, 320]) {
            const dark = width === 375 || width === 1024
            const page = await browser.newPage({ baseURL: server.resolvedUrls.local[0], viewport: { width, height: 860 },
                hasTouch: true, colorScheme: dark ? 'dark' : 'light', reducedMotion: width === 375 ? 'reduce' : 'no-preference' })
            page.setDefaultTimeout(4500)
            // 累计非用户触发的布局偏移，用于核对跨页过渡的零跳变基线
            await page.addInitScript(() => {
                window.__cls = 0
                new PerformanceObserver(list => {
                    for (const entry of list.getEntries()) if (!entry.hadRecentInput) window.__cls += entry.value
                }).observe({ type: 'layout-shift', buffered: true })
            })
            page.on('pageerror', error => errors.push(error.message))
            await page.route('**/api/**', route => route.fulfill({status: 503, json: { code: 50301, message: '服务不可用', traceId: 'ui', details: [] }}))
            for (const url of routes) {
                await page.goto(url)
                await page.waitForSelector('main > div > *')
                const issue = await page.evaluate(() => {
                    const root = document.documentElement
                    return [root.scrollWidth - innerWidth, root.dataset.theme, document.querySelector('main').innerText.length]
                })
                if (issue[0] > 1 || issue[1] !== (dark ? 'dark' : 'light') || !issue[2]) errors.push([url, width, issue])
                // 防止筛选项、年份和管理操作在窄屏意外换行，挤掉首屏内容。
                const rows = {
                    // 年份起止输入框在直方图下方同行；类型芯片在窄屏允许换行，不参与同行断言
                    '/archive/outputs': ['.year-range input'],
                    '/stats/overview': ['.st-years input[type=number]'],
                    // 工作台桌面左侧模块导航保持纵列；窄屏改为横向胶囊条，由页面溢出检查兜底
                    '/workbench/admin/claims': width >= 1024 ? ['.wb-nav .wb-nav-item'] : [],
                    '/workbench/admin/audit': width >= 1024 ? ['.wb-filter-actions .wb-btn'] : [],
                }
                for (const selector of rows[url] ?? []) {
                    const positions = await page.locator(selector).evaluateAll(nodes =>
                        nodes.map(node => Math.round(node.getBoundingClientRect().top)))
                    assert.ok(positions.length >= 2 && new Set(positions).size === 1, width + ' ' + url + ' ' + selector)
                }
                if (url === '/workbench/admin/claims' && width >= 1024) {
                    const clipped = await page.locator('.wb-nav-item').evaluateAll(nodes => nodes.filter(node => {
                        const box = node.getBoundingClientRect(), host = node.closest('.wb-nav').getBoundingClientRect()
                        return box.left < host.left - 1 || box.right > host.right + 1
                    }).length)
                    assert.equal(clipped, 0, width + ' ' + url + ' 模块导航被裁切')
                }
                if (shots.includes(url)) {
                    await page.waitForTimeout(520)
                    await page.screenshot({ path: path.join('build/ui', width + url.replaceAll('/', '-') + '.png') })
                }
            }
            // 首页专项：首屏布局偏移、图形化元素、文字不裁切与整页视觉证据
            await page.goto('/')
            await page.waitForSelector('.hm-home .hm-hero')
            await page.waitForTimeout(700)
            const homeInitialCls = await page.evaluate(() => Number((window.__cls || 0).toFixed(5)))
            assert.equal(await page.locator('.hm-quick-link').count(), 4)
            assert.equal(await page.locator('.hm-metric').count(), 3)
            assert.equal(await page.locator('.hm-output-grid .hm-output-card').count(), 3)
            assert.equal(await page.locator('.discipline-grid .hm-disc-card').count(), 3)
            assert.equal(await page.locator('.discipline-grid .hm-disc-thumb svg').count(), 3)
            assert.equal(await page.locator('.hm-home .demo-label').count(), 1)
            assert.equal(await page.locator('.hm-overview .demo-label').count(), 1)
            const clippedQuick = await page.locator('.hm-quick-label').evaluateAll(nodes =>
                nodes.filter(node => node.scrollWidth > node.clientWidth + 1).map(node => node.textContent))
            assert.deepEqual(clippedQuick, [], width + ' 首页快捷入口文字被裁切')
            // 逐段滚动触发 CountUp，再回到顶部截整页；指标容器固定宽度，增长过程不应推动周边元素
            await page.evaluate(async () => {
                for (const node of document.querySelectorAll('.hm-overview, .hm-section, .hm-claim')) {
                    node.scrollIntoView({ behavior: 'instant', block: 'center' })
                    await new Promise(resolve => setTimeout(resolve, 120))
                }
            })
            await page.waitForFunction(() => [...document.querySelectorAll('.hm-metric-num')].map(node => node.textContent.trim()).join('/') === '12/4/3')
            const homeScrollCls = await page.evaluate(() => Number(window.__cls.toFixed(5)))
            await page.evaluate(() => window.scrollTo({ top: 0, behavior: 'instant' }))
            await page.waitForTimeout(680)
            await page.screenshot({ path: path.join('build/ui', `home-${width}${dark ? '-dark' : ''}.png`), fullPage: true })
            stability[width] = { ...(stability[width] || {}), homeInitialCls, homeScrollCls }
            assert.ok(homeInitialCls <= 0.02, width + ' 首页首屏布局偏移超限 ' + homeInitialCls)
            assert.ok(homeScrollCls <= 0.02, width + ' 首页滚动触发布局偏移超限 ' + homeScrollCls)
            if (width === 1366) {
                for (const [from, pathname, search] of legacy) {
                    await page.goto(from)
                    await page.waitForURL(url => url.pathname === pathname && url.search === search)
                    await page.waitForSelector('main > div > *')
                }
            }
            await page.goto('/')
            // 场景控制不改变业务路由，也不能占用输入框的快捷键。
            await page.waitForSelector('.model')
            await page.keyboard.press('g')
            await page.waitForSelector('.dial[open] a[href="/"]:focus')
            await page.keyboard.press('ArrowLeft')
            await page.waitForSelector('.dial a[href="/workbench"]:focus')
            if (width === 1366 || width === 320) {
                await page.locator('.dial').evaluate(el => Promise.all(el.getAnimations({ subtree: true }).map(a => a.finished)))
                await page.screenshot({ path: 'build/ui/' + width + '-dial.png' })
            }
            await page.keyboard.press('ArrowRight')
            await page.keyboard.press('Escape')
            await page.waitForSelector('.dial[open]', { state: 'detached' })
            await page.waitForSelector('.compass-trigger:focus')
            await page.keyboard.press('t')
            await page.waitForSelector(dark ? 'html[data-theme=light]' : 'html[data-theme=dark]')
            await page.keyboard.press('t')
            await page.waitForSelector(dark ? 'html[data-theme=dark]' : 'html[data-theme=light]')
            await page.waitForFunction(() => !document.getAnimations().some(a => a.animationName === 'theme-reveal'))
            const angle = page.getByRole('slider', { name: '地形旋转角度' })
            await angle.press('ArrowRight')
            assert.equal(await angle.inputValue(), '37')
            assert.match(await page.locator('figcaption').innerText(), /计算机/)
            const model = await page.locator('.model').boundingBox()
            const x = model.x + model.width / 2, y = model.y + model.height / 2
            await page.locator('.model').hover()
            await page.mouse.move(x, y)
            await page.mouse.down()
            await page.mouse.move(x + 70, y, { steps: 4 })
            await page.mouse.up()
            assert.ok(Number(await angle.inputValue()) > 37)
            await page.getByRole('button', { name: '放大模型' }).click()
            await page.waitForSelector('.model.magnified')
            await page.getByRole('button', { name: '回正视角' }).click()
            assert.equal(await angle.inputValue(), '36')
            assert.equal(await page.locator('.model.magnified').count(), 0)
            await page.getByRole('button', { name: '切换到数学' }).click()
            assert.match(await page.locator('figcaption').innerText(), /数学/)
            if (width === 1366) {
                for (const [label, name] of [['数学', 'dome'], ['材料科学与工程', 'crystal']]) {
                    await page.getByRole('button', { name: '切换到' + label, exact: true }).click()
                    await page.locator('.model-stage').screenshot({ path: 'build/ui/terrain-' + name + '.png', animations: 'disabled' })
                }
            }
            await page.getByRole('button', { name: '切换到计算机科学与技术' }).click()
            // 静态档案与学科不携带样例 ID 或学科码跳转，地形图保留真实检索入口。
            assert.equal(await page.locator('.hm-output-grid .hm-output-card').count(), 3)
            assert.equal(await page.locator('.hm-overview .demo-label').count(), 1)
            assert.equal(await page.locator('.hm-output-grid a, .discipline-grid a, main a[href*="field="]').count(), 0)
            assert.equal(await page.locator('.home-latest .text-link').getAttribute('href'), '/archive/outputs?type=paper&sort=recency')
            if (width === 1366) {
                await page.locator('.browse-index').click()
                await page.waitForFunction(() => window.scrollY > 100)
                await page.locator('.site-footer a[href="#main-content"]').click()
                await page.waitForFunction(() => window.scrollY < 100)
            }
            assert.ok(await page.evaluate(() => document.querySelector('.plot').getBoundingClientRect().bottom <=
                document.querySelector('.hm-overview').getBoundingClientRect().top))
            await page.keyboard.press('/')
            await page.waitForSelector('#home-query:focus')
            await page.keyboard.type('gt?')
            assert.equal(await page.locator('#home-query').inputValue(), 'gt?')
            assert.equal(await page.locator('dialog[open]').count(), 0)
            assert.ok(await page.locator('#home-query').evaluate(input => {
                const css = getComputedStyle(input)
                const ctx = document.createElement('canvas').getContext('2d')
                ctx.font = css.font
                return ctx.measureText(input.placeholder).width <= input.clientWidth - parseFloat(css.paddingLeft) - parseFloat(css.paddingRight)
            }))
            await page.locator('.plot').focus()
            await page.keyboard.press('ArrowRight')
            assert.match(await page.locator('figcaption').innerText(), /数学/)
            const box = await page.locator('.plot-surface').boundingBox()
            const session = await page.context().newCDPSession(page)
            for (const [type, dx] of [['touchStart', 160], ['touchMove', 70], ['touchEnd', 0]]) {
                await session.send('Input.dispatchTouchEvent', { type, touchPoints: dx ? [{ x: box.x + dx, y: box.y + 50 }] : [] })
            }
            await page.waitForFunction(() => document.querySelector('figcaption').innerText.includes('材料'))
            await page.locator('a.atlas-link').click()
            await page.waitForURL('**/archive/outputs')
            await page.waitForSelector('main:focus')
            await page.keyboard.press('?')
            await page.waitForSelector('dialog[open]')
            await page.keyboard.press('Escape')
            await page.waitForSelector('dialog[open]', {state: 'detached'})
            await page.waitForSelector('#archive-query')
            await page.keyboard.press('/')
            await page.waitForSelector('#archive-query:focus')
            await page.keyboard.type('/?')
            assert.equal(await page.locator('#archive-query').inputValue(), '/?')
            await page.locator('.theme-button').click()
            await page.reload()
            await page.waitForSelector(dark ? 'html[data-theme=light] .brand' : 'html[data-theme=dark] .brand')
            if (width <= 900) {
                await page.locator('.menu-button').click()
                await page.waitForSelector('.primary-nav a:focus')
                await page.keyboard.press('Escape')
                await page.waitForSelector('.menu-button:focus')
                await page.locator('.menu-button').click()
            }
            await page.locator('.primary-nav a[href="/stats"]').click()
            await page.waitForSelector('main:focus')
            // 其余面板保持 503，确认局部失败时仍能操作已有数据。
            const snapshot = result => ({ state: 'ready', snapshot: { dataStatus: 'available', result,
                meta: { snapshotId: 'test', metricVersion: 'v1', dataAsOf: '2026-12-18T00:00:00Z', isMock: true } } })
            const respond = (url, data) => page.route(url, route => route.fulfill({ json: { code: 0, data, message: 'ok', traceId: 'ui' } }))
            await respond('**/stats/trends?*', snapshot([2024, 2025].map((year, i) =>
                ({ year, outputCount: i + 1, yearOnYear: i ? 1 : null }))))
            await respond('**/stats/network/1?*', snapshot({ calculationNodeCount: 2,
                nodes: [{ id: '1', name: '甲', degreeCentrality: 1 }, { id: '2', name: '乙', degreeCentrality: 1 }],
                edges: [{ source: '1', target: '2', sharedOutputCount: 1 }] }))
            // 旧统计链接落到总览子页并保留范围；合作网络子页保留图内键盘与滑动切换。
            await page.goto('/stats?field=0812&scholar=1')
            assert.equal(new URL(page.url()).pathname, '/stats/overview')
            await page.goto('/stats/network?field=0812&scholar=1')
            const plot = page.locator('figure[aria-label^="合作网络"]')
            await plot.locator('button[aria-label="下一项"]').click()
            assert.ok((await plot.locator('figcaption').innerText()).includes('乙'))
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
            const summary = { id: '1', type: 'paper', title: '测试成果', authors: [], relatedDate: { value: '2025', precision: 'year' } }
            await respond('**/search/outputs?*', { items: [summary], total: 1, page: 1, size: 10, nextCursor: null,
                effectiveSort: 'relevance', facets: { type: [], field: [], year: [], institutionId: [] } })
            await respond('**/api/v1/outputs/1', { summary, fields: [], authorships: [], institutions: [], keywords: [], sources: [] })
            await page.goto('/archive/outputs?q=测试')
            await page.locator('main a[href$="/outputs/1"]').first().click()
            await page.waitForSelector('.record-title')
            assert.equal(await page.locator('.record-title').innerText(), summary.title)
            assert.equal(new URL(page.url()).pathname, '/archive/outputs/1')
            // 跨页过渡的布局稳定性：切换主页面时内容区不发生可见位移
            await page.goto('/')
            await page.waitForSelector('.model')
            await page.evaluate(() => { window.__cls = 0 })
            await page.locator(width > 900 ? '.primary-nav a[href="/archive/outputs"]' : '.quick-dock a[href="/archive/outputs"]').click()
            await page.waitForSelector('#archive-query')
            await page.waitForTimeout(600)
            const cls = await page.evaluate(() => window.__cls)
            stability[width] = { ...(stability[width] || {}), crossPageCls: cls }
            assert.ok(cls <= 0.02, width + ' 跨页过渡布局偏移超限 ' + cls)
            console.log(width, routes.length, 'routes and interactions checked')
            await page.close()
        }
        fs.mkdirSync('build/ui', { recursive: true })
        fs.writeFileSync(path.join('build/ui', 'walkthrough.json'), JSON.stringify({
            checkedAt: new Date().toISOString(), routes: routes.length, legacyRedirects: legacy.length, layoutShift: stability,
        }, null, 2))
        assert.deepEqual(errors, [])
    } finally {
        await browser?.close()
        server.httpServer.close()
    }
}
check().catch(error => { console.error(error); process.exitCode = 1 })
