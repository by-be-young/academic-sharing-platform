import { expect, test, type Page } from '@playwright/test'
import samples from '../../../../tests/e2e/fixtures/c1-06-responses.json' with { type: 'json' }

const sample = samples.page04.getOutput.paper.data
const envelope = (data: unknown) => ({ code: 0, message: 'ok', traceId: 'browser-fixture', data })
const error = (status: number) => ({ code: status * 100 + 1, message: 'fixture-error', traceId: 'browser-' + status, details: [] })
const card = samples.page03.getScholarPortal.data.scholar
const searchResult = (items = [sample.summary]) => ({
    items, total: items.length, page: 1, size: 20, nextCursor: null, effectiveSort: 'relevance',
    facets: { type: [{ value: 'paper', count: items.length }], field: [{ value: '0812', count: items.length }],
        institutionId: [{ value: '11', count: items.length }], year: [{ value: '2024', count: items.length }] },
})
const assertNoOverflow = async (page: Page) => {
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(
        await page.evaluate(() => window.innerWidth),
    )
}

test('首页最近归档读取检索服务，失败后可重试并打开对应成果', async ({ page }) => {
    let attempts = 0
    await page.route('**/api/v1/search/outputs?*', async (route) => {
        const query = new URL(route.request().url()).searchParams
        expect(query.getAll('type')).toEqual(['paper'])
        expect(query.get('sort')).toBe('recency')
        expect(query.get('size')).toBe('3')
        attempts++
        if (attempts === 1) await route.fulfill({ status: 503, json: error(503) })
        else await route.fulfill({ json: envelope(searchResult()) })
    })
    await page.goto('/')
    const recent = page.getByRole('region', { name: '最近归档' })
    await expect(recent.getByRole('alert')).toContainText('browser-503')
    await expect(recent.getByRole('link', { name: '多源学术数据的实体关联与可解释消歧' })).toHaveCount(0)
    await recent.getByRole('button', { name: '重试' }).click()
    const link = recent.getByRole('link', { name: sample.summary.title, exact: true })
    await expect(link).toHaveAttribute('href', '/outputs/101?from=/')
    expect(attempts).toBe(2)
})

test('成果检索从网关显示结果，连续多选、URL 刷新、空态与窄屏', async ({ page }, info) => {
    const requests: URL[] = []
    await page.route('**/api/v1/search/outputs?*', async (route) => {
        const url = new URL(route.request().url())
        requests.push(url)
        if (url.searchParams.get('cursor') === 'expired') {
            await route.fulfill({ status: 400, json: { ...error(400), details: [{ field: 'cursor', reason: '已过期' }] } })
        } else {
            await route.fulfill({ json: envelope(searchResult(url.searchParams.get('q') === '无结果' ? [] : undefined)) })
        }
    })
    await page.goto('/search?type=paper')
    await expect(page.getByRole('link', { name: sample.summary.title, exact: true })).toBeVisible()
    await page.getByRole('button', { name: /^专利/ }).click()
    await expect.poll(() => requests.at(-1)?.searchParams.getAll('type')).toEqual(['paper', 'patent'])
    await page.locator('#archive-year-from').fill('2024')
    await page.locator('#archive-year-to').fill('2025')
    await page.getByRole('button', { name: '应用年份' }).click()
    await expect.poll(() => requests.at(-1)?.searchParams.get('yearTo')).toBe('2025')
    await page.reload()
    await expect(page.locator('#archive-year-from')).toHaveValue('2024')
    await expect(page.getByRole('button', { name: /^专利/ })).toHaveAttribute('aria-pressed', 'true')
    await page.setViewportSize({ width: 360, height: 850 })
    await expect(page.getByRole('link', { name: sample.summary.title, exact: true })).toBeVisible()
    await assertNoOverflow(page)
    await page.screenshot({ path: info.outputPath('01-search-mobile.png'), fullPage: true })
    await page.locator('#archive-query').fill('无结果')
    await page.getByRole('button', { name: '检索成果' }).click()
    await expect(page.getByRole('heading', { name: '没有匹配的成果' })).toBeVisible()
    await page.screenshot({ path: info.outputPath('01-search-empty.png'), fullPage: true })
    await page.goto('/search?q=archive&type=paper&cursor=expired')
    await expect(page.getByRole('alert')).toContainText('已过期')
    await page.getByRole('button', { name: /从第一页重新查询/ }).click()
    await expect(page.getByRole('link', { name: sample.summary.title, exact: true })).toBeVisible()
    expect(new URL(page.url()).searchParams.get('q')).toBe('archive')
    expect(new URL(page.url()).searchParams.has('cursor')).toBe(false)
})

test('学者检索按机构、领域、姓名排序和页码发请求', async ({ page }, info) => {
    let request: URL | undefined
    await page.route('**/api/v1/search/scholars?*', async (route) => {
        request = new URL(route.request().url())
        await route.fulfill({ json: envelope({ items: [card], total: 50, page: Number(request.searchParams.get('page')),
            size: 20, nextCursor: 'unused', facets: [{ name: 'field', buckets: [{ key: '0812', count: 50 }] }] }) })
    })
    await page.goto('/scholars?q=张&field=0812&field=0802&inst=11&inst=12&sort=name&page=2')
    await expect(page.getByRole('link').filter({ hasText: card.name })).toBeVisible()
    expect(request?.searchParams.getAll('field')).toEqual(['0812', '0802'])
    expect(request?.searchParams.getAll('institutionId')).toEqual(['11', '12'])
    expect(request?.searchParams.get('sort')).toBe('name')
    await page.getByRole('button', { name: '下一页' }).click()
    await expect.poll(() => request?.searchParams.get('page')).toBe('3')
    expect(request?.searchParams.has('cursor')).toBe(false)
    await page.screenshot({ path: info.outputPath('02-scholar-search-fixture.png'), fullPage: true })
})

test('成果联想可降级，409 手动重读保留已提交筛选和未提交输入', async ({ page }) => {
    const requests: URL[] = []
    await page.route('**/api/v1/search/suggest?*', async (route) => {
        const url = new URL(route.request().url())
        if (url.searchParams.get('prefix') === '数据') {
            await route.fulfill({ json: envelope([{ text: sample.summary.title, entityType: 'output', entityId: '101' }]) })
        } else {
            await route.fulfill({ status: 503, json: error(503) })
        }
    })
    await page.route('**/api/v1/search/outputs?*', async (route) => {
        requests.push(new URL(route.request().url()))
        if (requests.length === 2) await route.fulfill({ status: 409, json: error(409) })
        else await route.fulfill({ json: envelope(searchResult()) })
    })
    await page.goto('/search?type=paper&inst=11&inst=12&sort=unknown')
    await expect(page.getByRole('link', { name: sample.summary.title, exact: true })).toBeVisible()
    await expect(page.getByLabel('排序')).toHaveValue('relevance')
    expect(requests[0]?.searchParams.getAll('institutionId')).toEqual(['11', '12'])
    expect(requests[0]?.searchParams.get('sort')).toBe('unknown')
    const keyword = page.locator('#archive-query')
    await keyword.fill('数据')
    const suggestion = page.getByRole('button', { name: sample.summary.title, exact: true })
    await expect(suggestion).toBeVisible()
    await suggestion.click()
    await expect(page.getByRole('heading', { name: '记录已变更，请重新读取' })).toBeVisible()
    const suggestionFailure = page.waitForResponse((response) => response.url().includes('/search/suggest?') && response.status() === 503)
    await keyword.fill('接着输入')
    await suggestionFailure
    await expect(suggestion).toHaveCount(0)
    await page.getByRole('button', { name: '重新读取' }).click()
    await expect(page.getByRole('link', { name: sample.summary.title, exact: true })).toBeVisible()
    await expect(keyword).toHaveValue('接着输入')
    expect(requests[2]?.search).toBe(requests[1]?.search)
})

test('门户聚合面板更新时保留成功区域，也不重载成果列表', async ({ page }) => {
    let portalRequests = 0
    let listRequests = 0
    const response = structuredClone(samples.page03.getScholarPortal.data)
    const release = { resolve: () => {} }
    const pending = new Promise<void>((resolve) => { release.resolve = resolve })
    await page.route('**/api/v1/scholars/1', async (route) => {
        portalRequests++
        if (portalRequests === 1) {
            const stale = { ...response, panelStatus: { ...response.panelStatus,
                outputCounts: { ...response.panelStatus.outputCounts, state: 'stale' } } }
            await route.fulfill({ json: envelope(stale) })
        } else {
            await pending
            await route.fulfill({ json: envelope(response) })
        }
    })
    await page.route('**/api/v1/scholars/1/outputs?*', async (route) => {
        listRequests++
        await route.fulfill({ json: samples.page03.listScholarOutputs })
    })
    try {
        await page.goto('/scholars/1')
        const output = page.getByRole('link', { name: sample.summary.title, exact: true })
        await expect(output).toBeVisible()
        const counts = page.getByRole('region', { name: '成果计数' })
        await expect(counts).toContainText('旧数据')
        await page.getByRole('button', { name: '重新获取门户信息' }).click()
        await expect.poll(() => portalRequests).toBe(2)
        await expect(page.getByRole('button', { name: '正在更新门户信息' })).toBeDisabled()
        await expect(page.getByRole('region', { name: '研究领域' })).toContainText('0812')
        await expect(output).toBeVisible()
        release.resolve()
        await expect(counts).toContainText('数据时间')
        expect(listRequests).toBe(1)
    } finally { release.resolve() }
})

test('登录恢复原路径，单次 CSRF 轮换后继续读取受限门户', async ({ page }) => {
    let refreshes = 0
    await page.route('**/api/v1/**', async (route) => {
        const request = route.request()
        const path = new URL(request.url()).pathname
        const session = (suffix: string) => ({ accessToken: 'access-' + suffix, csrfToken: 'csrf-' + suffix,
            expiresIn: 900, identity: { accountId: '7', username: 'fixture', permissions: [], scholarId: '2' } })
        if (path.endsWith('/auth/login')) {
            expect(request.postDataJSON()).toEqual({ username: 'fixture', password: 'synthetic-test-password' })
            await route.fulfill({ json: envelope(session('old')) })
        } else if (path.endsWith('/auth/refresh')) {
            expect(request.headers()['x-csrf-token']).toBe('csrf-old')
            refreshes++
            await route.fulfill({ json: envelope(session('new')) })
        } else if (path.endsWith('/scholars/2') && request.headers()['authorization'] === 'Bearer access-new') {
            const data = structuredClone(samples.page03.getScholarPortal.data)
            data.scholar.id = '2'
            await route.fulfill({ json: envelope(data) })
        } else if (path.endsWith('/outputs')) {
            await route.fulfill({ json: samples.page03.listScholarOutputs })
        } else if (path.endsWith('/completeness')) {
            await route.fulfill({ status: 403, json: error(403) })
        } else {
            await route.fulfill({ status: 401, json: error(401) })
        }
    })
    await page.goto('/scholars/2?type=paper&page=2')
    await expect(page.getByRole('heading', { name: '请登录后继续' })).toBeVisible()
    await page.getByRole('main').getByRole('link', { name: /^登录/ }).click()
    await expect(page).toHaveURL((url) => url.searchParams.get('returnTo') === '/scholars/2?type=paper&page=2')
    await page.getByLabel('账号').fill('fixture')
    await page.getByLabel('密码').fill('synthetic-test-password')
    await page.getByRole('button', { name: /^登录/ }).click()
    await expect(page.getByRole('heading', { name: card.name + '的学者门户' })).toBeVisible()
    expect(new URL(page.url()).searchParams.get('page')).toBe('2')
    expect(new URL(page.url()).searchParams.get('type')).toBe('paper')
    expect(refreshes).toBe(1)
    await expect(page.getByRole('region', { name: '门户完善度' }).getByRole('alert')).toContainText('当前账号没有访问权限')
    expect(await page.evaluate(() => [...Object.keys(localStorage), ...Object.keys(sessionStorage)]
        .some((key) => /token|csrf|identity/i.test(key)))).toBe(false)
})

test('成果详情的推荐失败可以局部重试，主详情与来源保留', async ({ page }, info) => {
    let attempt = 0
    await page.route('**/api/v1/outputs/101**', async (route) => {
        const path = new URL(route.request().url()).pathname
        if (path.endsWith('/related')) {
            attempt++
            if (attempt === 1) await route.fulfill({ status: 503, json: error(503) })
            else await route.fulfill({ json: samples.page04.getRelatedOutputs })
        } else if (path.endsWith('/supplement')) await route.fulfill({ json: samples.page04.getOutputSupplement })
        else if (path.endsWith('/source-completeness')) await route.fulfill({ json: samples.page04.getSourceCompleteness })
        else await route.fulfill({ json: samples.page04.getOutput.paper, headers: { 'X-Resource-Version': '4' } })
    })
    await page.goto('/outputs/101')
    await expect(page.getByRole('heading', { name: sample.summary.title })).toBeVisible()
    await expect(page.getByRole('region', { name: '公开来源' }).getByRole('link').first()).toBeVisible()
    const related = page.getByRole('region', { name: '相关成果推荐' })
    await expect(related.getByRole('alert')).toContainText('browser-503')
    await page.screenshot({ path: info.outputPath('04-output-partial-failure.png'), fullPage: true })
    await related.getByRole('button', { name: /^重试/ }).click()
    await expect(related.getByRole('alert')).toHaveCount(0)
    await expect.poll(() => attempt).toBe(2)
    await expect(page.getByRole('heading', { name: sample.summary.title })).toBeVisible()
})

test('受限门户刷新被拒后保留登录回跳，不发访客请求覆盖提示', async ({ page }) => {
    let guestReads = 0
    await page.route('**/api/v1/**', async (route) => {
        const { pathname } = new URL(route.request().url())
        if (pathname.endsWith('/login')) {
            await route.fulfill({ json: envelope({ accessToken: 'access-fixture', csrfToken: 'csrf-fixture',
                expiresIn: 900, identity: { accountId: '7', username: 'fixture', permissions: [], scholarId: '2' } }) })
        } else if (pathname.endsWith('/refresh')) {
            await route.fulfill({ status: 403, json: error(403) })
        } else if (route.request().headers().authorization) {
            await route.fulfill({ status: 401, json: error(401) })
        } else {
            guestReads++
            await route.fulfill({ status: 403, json: error(403) })
        }
    })
    const target = '/scholars/2?type=paper&page=2'
    await page.goto('/login?' + new URLSearchParams({ returnTo: target }))
    await page.getByLabel('账号').fill('fixture')
    await page.getByLabel('密码').fill('synthetic-test-password')
    await page.getByRole('button', { name: /^登录/ }).click()
    await expect(page.getByRole('heading', { name: '请登录后继续' })).toBeVisible()
    await expect(page.getByRole('alert')).toContainText('browser-403')
    const link = await page.getByRole('main').getByRole('link', { name: '登录' }).getAttribute('href')
    expect(new URL(link!, page.url()).searchParams.get('returnTo')).toBe(target)
    expect(guestReads).toBe(0)
})

test.describe('真实网关', () => {
    test.skip(process.env.ASP_C107_LIVE !== '1', '需要已启动的 C1-06 隔离联调网关')

    test('成果检索 → 成果详情 → 学者门户，并验证受限门户', async ({ page }, info) => {
        const title = '数据治理与数字馆藏'
        await page.goto('/')
        const recent = page.getByRole('region', { name: '最近归档' })
        await expect(recent.getByRole('link', { name: title, exact: true })).toBeVisible()
        await expect(recent.getByRole('link', { name: '张示例', exact: true }).first()).toBeVisible()
        await page.goto('/search?' + new URLSearchParams({ q: '张示例' }))
        await expect(page.getByRole('link', { name: title, exact: true })).toBeVisible()
        await page.goto('/search?' + new URLSearchParams({ q: title, type: 'paper' }))
        await page.getByRole('link', { name: title, exact: true }).click()
        await expect(page).toHaveURL(/\/outputs\/101/)
        await expect(page.getByRole('region', { name: '来源完整度' })).toContainText('来源 2 条')
        await page.screenshot({ path: info.outputPath('04-actual-output.png'), fullPage: true })
        await page.getByRole('region', { name: '作者与署名' }).getByRole('link', { name: /张示例/ }).click()
        await expect(page.getByRole('heading', { name: '张示例的学者门户' })).toBeVisible()
        await page.getByRole('button', { name: '研究足迹' }).click()
        await expect(page.getByRole('link', { name: title, exact: true })).toBeVisible()
        await page.screenshot({ path: info.outputPath('03-actual-portal.png'), fullPage: true })
        await page.goto('/scholars/2')
        await expect(page.getByRole('heading', { name: '当前账号没有访问权限' })).toBeVisible()
        await page.screenshot({ path: info.outputPath('03-actual-forbidden.png'), fullPage: true })
        for (const [id, title, subtypeField] of [
            ['102', '数据溯源方法', '专利号'], ['103', '机构档案研究', '项目编号'], ['104', '示例科技奖', '奖项名称'],
        ]) {
            await page.goto('/outputs/' + id)
            await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
            await expect(page.getByText(subtypeField, { exact: true })).toBeVisible()
        }
    })

    test('学者检索区分真实响应成功与基线缺路由', async ({ page }) => {
        const response = page.waitForResponse((item) => item.url().includes('/api/v1/search/scholars?'))
        await page.goto('/scholars?q=张示例')
        const found = await response
        expect([200, 404]).toContain(found.status())
        if (found.status() === 404) {
            await expect(page.getByRole('heading', { name: '学者检索服务暂时不可用' })).toBeVisible()
        } else {
            const { data } = await found.json()
            if (data.items.length) await expect(page.getByRole('main').getByRole('link', { name: new RegExp(data.items[0].name) }).first()).toBeVisible()
            else await expect(page.getByRole('heading', { name: '没有匹配的学者' })).toBeVisible()
        }
    })
})
