/** 从可编辑 SVG 导出说明书用 PNG；浏览器依赖配置与 check-ui.cjs 相同。 */
const fs = require('node:fs')
const path = require('node:path')
const { pathToFileURL } = require('node:url')
const { chromium } = require(process.env.ASP_PLAYWRIGHT_MODULE || 'playwright')
;(async () => {
 const folder = path.resolve(__dirname, '../../docs/05-构件设计/ui/figures/design')
 const browser = await chromium.launch({ headless:true, executablePath:process.env.ASP_CHROME_EXECUTABLE || (process.platform === 'win32' ? path.join(process.env.ProgramFiles,'Google/Chrome/Application/chrome.exe') : undefined) })
 const page = await browser.newPage({deviceScaleFactor:2})
 for (const file of fs.readdirSync(folder).filter(f => f.endsWith('.svg'))) {
  await page.goto(pathToFileURL(path.join(folder,file)).href)
  const size = await page.locator('svg').evaluate(el => ({width:el.viewBox.baseVal.width,height:el.viewBox.baseVal.height}))
  await page.setViewportSize(size)
  await page.locator('svg').screenshot({path:path.join(folder,file.replace('.svg','.png'))})
  const overflow = await page.locator('svg text').evaluateAll(els => els.filter(el => { const r = el.getBBox(); const v = el.ownerSVGElement.viewBox.baseVal; return r.x < 0 || r.y < 0 || r.x+r.width > v.width || r.y+r.height > v.height }).map(el => el.textContent))
  if (overflow.length) throw new Error(file+' 文本越界: '+overflow.join(', '))
  console.log(file+' -> PNG')
 }
 await browser.close()
})().catch(e => { console.error(e);process.exit(1) })
