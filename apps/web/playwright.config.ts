import { defineConfig, devices } from '@playwright/test'

const external = process.env.ASP_C107_WEB_URL
const baseURL = external ?? 'http://127.0.0.1:5175'

export default defineConfig({
    testDir: './tests/browser',
    workers: 1,
    outputDir: 'test-results/c1-07',
    use: {
        ...devices['Desktop Chrome'],
        baseURL,
        launchOptions: process.env.ASP_CHROME_EXECUTABLE ? { executablePath: process.env.ASP_CHROME_EXECUTABLE } : {},
    },
    webServer: external ? undefined : {
        command: 'npm run dev -- --host 127.0.0.1 --port 5175 --strictPort',
        url: baseURL,
    },
})
