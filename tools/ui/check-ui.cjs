/** 浏览器验收与原型截图；依赖外部提供的 Playwright，可通过 ASP_* 环境变量指定。 */

const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const { chromium } = require(process.env.ASP_PLAYWRIGHT_MODULE || 'playwright')
const outputDir = path.resolve(process.env.ASP_UI_ARTIFACTS || 'build/ui')
fs.mkdirSync(outputDir, { recursive: true })
;(async () => {
    const browser = await chromium.launch({
        headless: true,
        executablePath:
            process.env.ASP_CHROME_EXECUTABLE ||
            (process.platform === 'win32'
                ? path.join(
                      process.env.ProgramFiles,
                      'Google/Chrome/Application/chrome.exe',
                  )
                : undefined),
    })
    const page = await browser.newPage({
        viewport: { width: 1280, height: 900 },
        colorScheme: 'light',
        reducedMotion: 'reduce',
    })
    const errors = []
    const requests = []
    const fixtures = require('../../tests/e2e/fixtures/c1-06-responses.json')
    const unexpected = []
    page.on('pageerror', (e) => errors.push(e.message))
    page.on('request', (r) => {
        if (new URL(r.url()).pathname.startsWith('/api/v1/')) requests.push(r.url())
    })
    // 布局验收注入固定契约响应，与真实联调使用同一份可公开样本。
    await page.route('**/api/v1/**', async (route) => {
        const url = new URL(route.request().url())
        const entries = {
            '/api/v1/search/suggest': { code: 0, message: 'ok', traceId: 'ui-layout', data: [] },
            '/api/v1/scholars/1': fixtures.page03.getScholarPortal,
            '/api/v1/scholars/1/outputs': fixtures.page03.listScholarOutputs,
            '/api/v1/outputs/101': fixtures.page04.getOutput.paper,
            '/api/v1/outputs/101/related': fixtures.page04.getRelatedOutputs,
            '/api/v1/outputs/101/supplement': fixtures.page04.getOutputSupplement,
            '/api/v1/outputs/101/source-completeness': fixtures.page04.getSourceCompleteness,
        }
        if (url.pathname === '/api/v1/search/outputs') {
            const empty = url.searchParams.get('q') === '一个不存在的研究关键词'
            const data = {
                items: empty ? [] : [fixtures.page04.getOutput.paper.data.summary],
                total: empty ? 0 : 21,
                page: Number(url.searchParams.get('page')) || 1,
                size: 20, nextCursor: null, effectiveSort: 'relevance',
                facets: { type: [], institutionId: [], year: [], field: [{ value: '0812', count: 21 }] },
            }
            await route.fulfill({ json: { code: 0, message: 'ok', traceId: 'ui-layout', data } })
        } else if (entries[url.pathname]) {
            await route.fulfill({ json: entries[url.pathname] })
        } else {
            if (url.pathname !== '/api/v1/outputs/unknown') unexpected.push(url.pathname)
            await route.fulfill({ status: 404, json: { code: 40401, message: 'Not Found', traceId: 'ui-layout', details: [] } })
        }
    })
    async function capture(options) {
        await page.evaluate(() => {
            document.activeElement?.blur()
            window.scrollTo(0, 0)
        })
        await page.evaluate(
            () => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))),
        )
        await page.screenshot(options)
    }
    const base = process.env.ASP_UI_BASE_URL || 'http://127.0.0.1:5173'
    async function openLayout(route) {
        await page.goto(base + route)
        if (route === '/search?type=paper') await page.locator('.output-row').first().waitFor()
        if (route === '/scholars/1') await page.getByRole('heading', { name: '张示例的学者门户' }).waitFor()
        if (route === '/outputs/101') await page.locator('.record-title').waitFor()
    }
    const checks = []
    for (const width of [360, 768, 1280, 1920, 2560]) {
        await page.setViewportSize({ width, height: 900 })
        for (const route of [
            '/',
            '/search?type=paper',
            '/scholars',
            '/scholars/1',
            '/outputs/101',
            '/claim',
            '/admin/collection',
            '/admin/claims',
            '/stats',
            '/admin/governance',
            '/admin/audit',
            '/admin/access',
            '/claim/status',
            '/profile/manage',
            '/login',
            '/docs',
        ]) {
            await openLayout(route)
            await page.locator('h1').waitFor()
            const overflow = await page.evaluate(() => ({
                scroll: document.documentElement.scrollWidth,
                client: document.documentElement.clientWidth,
            }))
            assert.ok(
                overflow.scroll <= overflow.client + 1,
                route + ' overflows at ' + width + ': ' + JSON.stringify(overflow),
            )
            checks.push(width + ' ' + route)
        }
    }
    await page.setViewportSize({ width: 1280, height: 900 })
    await page.goto(base + '/search?type=paper')
    await page.locator('.output-row').first().waitFor()
    await page.getByRole('button', { name: '下一页', exact: true }).click()
    await page.waitForURL('**page=2')
    await page.getByRole('checkbox', { name: /0812/ }).check()
    await page.waitForURL((url) => url.searchParams.get('field') === '0812' && !url.searchParams.has('page'))
    await page.goBack()
    await page.waitForURL('**page=2')
    await page.getByRole('searchbox', { name: '检索关键词' }).fill('一个不存在的研究关键词')
    await page.getByRole('button', { name: '检索成果', exact: true }).click()
    await page.getByRole('heading', { name: '没有匹配的成果' }).waitFor()
    await page.goto(base + '/search')
    await page.getByRole('heading', { name: '你想探索什么？' }).waitFor()
    await page.goto(base + '/outputs/unknown')
    await page.getByRole('heading', { name: '未找到这项成果' }).waitFor()
    await page.goto(base + '/claim')
    await page.getByRole('button', { name: '下一步', exact: true }).click()
    await page.getByRole('alert').waitFor()
    await page.getByLabel('目标学者').selectOption('S002')
    await page.getByRole('button', { name: '下一步', exact: true }).click()
    await page.getByRole('button', { name: '下一步', exact: true }).click()
    await page.getByRole('alert').waitFor()
    const fileInput = page.locator('input[type=file]')
    await fileInput.setInputFiles({
        name: 'invalid.txt',
        mimeType: 'text/plain',
        buffer: Buffer.from('sample'),
    })
    assert.ok((await page.getByRole('alert').innerText()).includes('PDF'))
    await fileInput.setInputFiles({
        name: 'too-large.pdf',
        mimeType: 'application/pdf',
        buffer: Buffer.alloc(6 * 1024 * 1024),
    })
    assert.ok((await page.getByRole('alert').innerText()).includes('5 MB'))
    await fileInput.setInputFiles(
        [0, 1, 2, 3].map((i) => ({
            name: 'sample-' + i + '.pdf',
            mimeType: 'application/pdf',
            buffer: Buffer.alloc(5 * 1024 * 1024),
        })),
    )
    assert.equal(await page.locator('.evidence-list li').count(), 4)
    await page.getByRole('button', { name: '添加样例材料', exact: true }).click()
    assert.ok((await page.getByRole('alert').innerText()).includes('20 MB'))
    await fileInput.setInputFiles({
        name: 'overflow.pdf',
        mimeType: 'application/pdf',
        buffer: Buffer.from('sample'),
    })
    assert.ok((await page.getByRole('alert').innerText()).includes('20 MB'))
    for (let i = 0; i < 4; i++) await page.locator('.evidence-list button').first().click()
    await page.getByRole('button', { name: '添加样例材料', exact: true }).click()
    await page.getByRole('button', { name: '下一步', exact: true }).click()
    await page.getByRole('button', { name: '生成申请预览', exact: true }).click()
    await page.getByRole('alert').waitFor()
    await page.getByRole('checkbox').check()
    await page.getByRole('button', { name: '生成申请预览', exact: true }).click()
    await page.getByRole('heading', { name: '申请信息已在本地预览' }).waitFor()
    await page.goto(base + '/admin/collection')
    await page.getByRole('button', { name: '失败', exact: true }).click()
    await page.locator('.queue-detail h2').filter({ hasText: '材料科学' }).waitFor()
    await page.getByRole('button', { name: '重试中', exact: true }).click()
    await page.getByRole('heading', { name: '暂无可查看的任务' }).waitFor()
    await page.getByRole('button', { name: '全部', exact: true }).click()
    await page.getByRole('button', { name: '新建样例任务', exact: true }).click()
    await page.getByLabel('任务名称').fill('测试任务（虚构样例）')
    await page.getByRole('button', { name: '添加本地预览', exact: true }).click()
    await page.getByRole('heading', { name: '测试任务（虚构样例）' }).waitFor()
    await page.getByRole('button', { name: '预览停止', exact: true }).click()
    assert.ok((await page.locator('.queue-detail').innerText()).includes('已停止'))
    await page.goto(base + '/admin/claims')
    await page.getByRole('button', { name: '预览通过', exact: true }).click()
    await page.getByRole('alert').waitFor()
    for (const text of ['清晰', '有效', '一致'])
        await page.getByRole('checkbox', { name: new RegExp(text) }).check()
    await page.getByLabel('审核依据 / 驳回理由').fill('样例核验：材料清晰、有效且与档案一致。')
    await page.getByRole('button', { name: '预览通过', exact: true }).click()
    await page.getByRole('status').waitFor()
    await page.goto(base + '/admin/claims')
    await page.getByLabel('审核依据 / 驳回理由').fill('样例：机构信息不一致，请核实后新建申请。')
    await page.getByRole('button', { name: '预览驳回', exact: true }).click()
    assert.ok((await page.locator('.queue-detail').innerText()).includes('已驳回'))
    for (const state of ['loading', 'error', 'forbidden', 'empty']) {
        await page.goto(base + '/claim?uiState=' + state)
        await capture({ path: outputDir + '/state-' + state + '.png' })
        if (state === 'error') {
            await page.getByRole('button', { name: '重试', exact: true }).click()
            await page.waitForURL((url) => !url.searchParams.has('uiState'))
        }
    }
    await page.goto(base + '/')
    await page.keyboard.press('Tab')
    assert.equal(await page.evaluate(() => document.activeElement.textContent), '跳转到主要内容')
    await page.getByRole('button', { name: '切换暗色模式' }).click()
    assert.equal(await page.locator('html').getAttribute('data-theme'), 'dark')
    await page.reload()
    assert.equal(await page.locator('html').getAttribute('data-theme'), 'dark')
    await capture({ path: outputDir + '/home-dark.png', fullPage: true })
    await page.getByRole('button', { name: '切换亮色模式' }).click()
    await page.setViewportSize({ width: 360, height: 800 })
    await page.reload()
    await capture({ path: outputDir + '/home-mobile.png', fullPage: true })
    await page.getByRole('button', { name: '打开导航菜单' }).click()
    await page.keyboard.press('Escape')
    assert.equal(
        await page.getByRole('button', { name: '打开导航菜单' }).getAttribute('aria-expanded'),
        'false',
    )
    await page.getByRole('button', { name: '打开导航菜单' }).click()
    await page.getByRole('navigation', { name: '主导航' }).getByRole('link', { name: '成果档案' }).click()
    assert.equal(
        await page.getByRole('button', { name: '打开导航菜单' }).getAttribute('aria-expanded'),
        'false',
    )
    await page.goto(base + '/search?type=paper')
    await capture({ path: outputDir + '/search-mobile.png', fullPage: true })
    await page.setViewportSize({ width: 1280, height: 900 })
    for (const [route, file] of [
        ['/search?type=paper', 'search-desktop'],
        ['/claim?scholar=S002', 'claim-desktop'],
        ['/admin/claims', 'review-desktop'],
        ['/outputs/101', 'output-desktop'],
    ]) {
        await openLayout(route)
        await capture({ path: outputDir + '/' + file + '.png', fullPage: true })
    }
    await page.goto(base + '/')
    await capture({ path: outputDir + '/home-final.png', fullPage: false })

    await page.goto(base + '/search?type=unknown&page=-1')
    await page.getByRole('heading', { name: '检索参数无效' }).waitFor()
    await page.getByRole('button', { name: '重置检索条件' }).click()
    await page.getByRole('heading', { name: '你想探索什么？' }).waitFor()
    await page.goto(base + '/admin/claims')
    await page.getByLabel('审核边界样张').selectOption('self')
    await page.getByRole('button', { name: '预览通过', exact: true }).click()
    assert.ok((await page.getByRole('alert').innerText()).includes('不能审核自己的申请'))
    await page.getByLabel('审核边界样张').selectOption('conflict')
    await page.getByRole('button', { name: '预览通过', exact: true }).click()
    assert.ok((await page.getByRole('alert').innerText()).includes('状态已发生变化'))
    await page.goto(base + '/stats')
    await page.getByLabel('快照状态预览').selectOption('missing')
    await page.getByRole('heading', { name: '统计快照尚未生成' }).waitFor()
    assert.equal(await page.locator('.metric-strip').count(), 0)
    await page.getByLabel('快照状态预览').selectOption('failed')
    await page.getByRole('alert').waitFor()
    assert.equal(await page.locator('.metric-strip strong').first().innerText(), '12')
    await page.getByRole('button', { name: '合作网络', exact: true }).click()
    await page.getByRole('button', { name: '陈予安', exact: true }).click()
    assert.equal(
        await page.getByRole('button', { name: '陈予安', exact: true }).getAttribute('aria-pressed'),
        'true',
    )
    await page.getByLabel('网络领域').selectOption('0701')
    await page.getByLabel('学者机构（样例当前信息）').selectOption('示例研究院')
    await page.getByText('当前范围没有网络节点，请调整领域或机构。', { exact: true }).waitFor()
    await page.getByLabel('网络领域').selectOption('')
    await page.getByLabel('学者机构（样例当前信息）').selectOption('')
    await page.getByLabel('路径结果样张').selectOption('none')
    assert.ok((await page.getByRole('status').innerText()).includes('未找到合作路径'))
    await page.getByLabel('路径结果样张').selectOption('same')
    assert.ok((await page.getByRole('status').innerText()).includes('路径长度为 0'))
    await page.goto(base + '/outputs/101')
    await page.getByRole('region', { name: '相关成果推荐' }).locator('.output-row').first().waitFor()
    await page.goto(base + '/stats')
    await page.getByRole('button', { name: '领域热点', exact: true }).click()
    await page.getByRole('heading', { name: '主题演变 · 固定样张' }).waitFor()
    await page.goto(base + '/admin/governance')
    await page.getByRole('button', { name: '查看影响预览' }).click()
    await page.getByRole('heading', { name: '本次操作可能影响' }).waitFor()
    await page.getByRole('button', { name: '预览处理意见' }).click()
    assert.ok((await page.getByRole('status').innerText()).includes('填写'))
    await page.getByLabel('处理依据（只填写样例内容）').fill('核对来源与关联的虚构预览意见')
    await page.getByRole('button', { name: '预览处理意见' }).click()
    assert.ok((await page.getByRole('status').innerText()).includes('未执行'))
    await page.locator('.queue-item').nth(1).click()
    assert.equal(await page.locator('.impact-panel').count(), 0)
    await page.goto(base + '/admin/audit')
    await page.getByLabel('操作人、对象或动作').fill('DEMO-T003')
    assert.equal(await page.locator('tbody tr').count(), 1)
    await page.getByLabel('操作人、对象或动作').fill('不存在的对象')
    await page.getByRole('heading', { name: '没有符合条件的样例记录' }).waitFor()
    await page.goto(base + '/claim/status?status=rejected')
    assert.ok((await page.locator('main').innerText()).includes('补齐材料后提交新申请'))
    for (const state of [
        'submitted',
        'verifying',
        'pending_conditions',
        'expired',
        'suspended',
        'pending',
        'approved',
        'rejected',
        'revoked',
    ]) {
        await page.goto(base + '/claim/status?status=' + state)
        await page.locator('.profile-panel .tag').waitFor()
        assert.ok((await page.locator('.profile-panel .tag').innerText()).includes('固定样例'))
    }
    await page.goto(base + '/profile/manage')
    await page.getByLabel('研究简介').fill('')
    await page.getByRole('button', { name: '预览保存结果' }).click()
    assert.ok((await page.getByRole('status').innerText()).includes('填写'))
    await page.getByLabel('研究简介').fill('本地研究简介样例')
    await page.getByRole('button', { name: '预览保存结果' }).click()
    assert.ok((await page.getByRole('status').innerText()).includes('未改变'))
    await page.reload()
    assert.ok((await page.getByLabel('研究简介').inputValue()).includes('多源异构'))
    await page.goto(base + '/login')
    assert.equal(await page.getByLabel('密码', { exact: true }).getAttribute('autocomplete'), 'current-password')
    await page.goto(base + '/admin/access')
    await page.getByRole('button', { name: /认领审核/ }).click()
    assert.ok((await page.locator('.queue-detail').innerText()).includes('申请人不得自审'))
    // 暗色主题与减少动效下复查所有页面；主题只由本页工具按钮持久化。
    await page.getByRole('button', { name: '切换暗色模式' }).click()
    for (const route of [
        '/',
        '/search?type=paper',
        '/scholars',
        '/scholars/1',
        '/outputs/101',
        '/claim',
        '/admin/collection',
        '/admin/claims',
        '/stats',
        '/admin/governance',
        '/admin/audit',
        '/admin/access',
        '/claim/status',
        '/profile/manage',
        '/login',
        '/docs',
    ]) {
        await page.goto(base + route)
        await page.locator('h1').waitFor()
        const over = await page.evaluate(
            () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
        )
        assert.ok(over <= 1, route + ' dark overflow')
        checks.push('1280 dark ' + route)
    }
    await page.getByRole('button', { name: '切换亮色模式' }).click()
    const captures = [
        ['/', '01-home'],
        ['/search?type=paper', '02-search'],
        ['/scholars', '03-scholars'],
        ['/scholars/1', '04-scholar'],
        ['/outputs/101', '05-output'],
        ['/claim?scholar=S002', '06-claim'],
        ['/admin/collection', '07-collection'],
        ['/admin/claims', '08-review'],
        ['/stats', '09-stats'],
        ['/admin/governance', '10-governance'],
        ['/admin/audit', '11-audit'],
        ['/claim/status?status=rejected', '12-feedback'],
        ['/profile/manage', '13-maintain'],
        ['/login', '14-login'],
        ['/admin/access', '15-access'],
        ['/docs', '16-capabilities'],
    ]
    for (const [route, file] of captures) {
        await page.goto(base + route)
        await capture({ path: path.join(outputDir, file + '.png'), fullPage: true })
    }
    await page.setViewportSize({ width: 360, height: 900 })
    for (const [route, file] of captures.filter((_, i) => [1, 3, 4, 5, 6, 7].includes(i))) {
        await page.goto(base + route)
        await capture({ path: path.join(outputDir, file + '-mobile.png'), fullPage: true })
    }
    await page.setViewportSize({ width: 1280, height: 900 })
    await page.goto(base + '/admin/governance')
    await page.getByRole('button', { name: '查看影响预览' }).click()
    await capture({ path: path.join(outputDir, '10-governance-impact.png'), fullPage: true })
    await page.goto(base + '/stats')
    await page.getByRole('button', { name: '合作网络', exact: true }).click()
    await capture({ path: path.join(outputDir, '09-stats-network.png'), fullPage: true })
    await page.goto(base + '/search?type=paper')
    await page.getByRole('button', { name: '切换暗色模式' }).click()
    await capture({ path: path.join(outputDir, '02-search-dark.png'), fullPage: true })
    await page.getByRole('button', { name: '切换亮色模式' }).click()

    assert.deepEqual(errors, [])
    assert.deepEqual(unexpected, [])
    const report = {
        browser: await browser.version(),
        layoutChecks: checks.length,
        widths: [360, 768, 1280, 1920, 2560],
        workflows: [
            'search',
            'invalid-parameters',
            'history',
            'empty',
            'missing-record',
            'claim-materials',
            'collection',
            'review',
            'self-review',
            'review-conflict',
            'snapshot-states',
            'network-selection', 'network-filter', 'path-states', 'recommendation-fixture',
            'governance-preview',
            'audit-query',
            'claim-feedback',
            'profile-maintenance',
            'login-form',
            'access-scope',
            'state-preview',
            'keyboard',
            'theme',
            'mobile-menu',
        ],
        consoleErrors: errors,
        fixtureRequests: requests.length,
    }
    fs.writeFileSync(path.join(outputDir, 'report.json'), JSON.stringify(report, null, 2) + '\n')
    console.log(JSON.stringify(report))
    await browser.close()
})().catch((e) => {
    console.error(e)
    process.exit(1)
})
