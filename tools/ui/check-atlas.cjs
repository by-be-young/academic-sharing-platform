/** C2-12 生产包浏览器走查。模拟网关失败与部分成功场景，避免操作真实账号。 */
const { chromium } = require(process.env.ASP_PLAYWRIGHT_MODULE || 'playwright')
const assert = require('node:assert/strict')
const path = require('node:path')
const routes = ['/', '/search', '/scholars', '/scholars/1', '/outputs/1', '/stats', '/claim',
    '/claim/status', '/profile/manage', '/admin/collection', '/admin/claims', '/admin/governance',
    '/admin/audit', '/admin/access', '/docs', '/login', '/missing']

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
                if (['/', '/stats', '/admin/claims'].includes(url)) {
                    await page.waitForTimeout(350)
                    await page.screenshot({ path: path.join('build/ui', width + url.replaceAll('/', '-') + '.png') })
                }
            }
            await page.goto('/')
            assert.ok(await page.evaluate(() => document.querySelector('.plot').getBoundingClientRect().bottom <=
                document.querySelector('.overview-band').getBoundingClientRect().top))
            await page.keyboard.press('/')
            await page.waitForSelector('#home-query:focus')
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
            await page.waitForURL('**/search?field=0805')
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
            await page.goto('/stats?field=0812&scholar=1')
            for (const [title, expected] of [['领域趋势', '2025'], ['合作网络', '乙']]) {
                const plot = page.locator('figure[aria-label^="' + title + '"]')
                await plot.locator('button[aria-label="下一项"]').click()
                assert.ok((await plot.locator('figcaption').innerText()).includes(expected))
            }
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
            const summary = { id: '1', type: 'paper', title: '测试成果', authors: [], relatedDate: { value: '2025', precision: 'year' } }
            await respond('**/search/outputs?*', { items: [summary], total: 1, page: 1, size: 10, nextCursor: null,
                effectiveSort: 'relevance', facets: { type: [], field: [], year: [], institutionId: [] } })
            await respond('**/api/v1/outputs/1', { summary, fields: [], authorships: [], institutions: [], keywords: [], sources: [] })
            await page.goto('/search?q=测试')
            await page.locator('main a[href="/outputs/1"]').first().click()
            await page.waitForSelector('.record-title')
            assert.equal(await page.locator('.record-title').innerText(), summary.title)
            console.log(width, routes.length, 'routes and interactions checked')
            await page.close()
        }
        assert.deepEqual(errors, [])
    } finally {
        await browser?.close()
        server.httpServer.close()
    }
}
check().catch(error => { console.error(error); process.exitCode = 1 })
