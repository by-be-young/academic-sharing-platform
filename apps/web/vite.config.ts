import { fileURLToPath, URL } from 'node:url'

import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

const gatewayProxy = {
    target: process.env.ASP_GATEWAY_URL ?? 'http://127.0.0.1:8080',
    changeOrigin: true,
}

export default defineConfig({
    plugins: [vue()],
    resolve: {
        alias: {
            '@': fileURLToPath(new URL('./src', import.meta.url)),
        },
    },
    server: {
        port: 5173,
        // 工作区包（@asp/ui-tokens）通过符号链接指向 apps/packages，需要放开上一级目录
        fs: { allow: ['..'] },
        proxy: {
            // 开发期通过网关访问后端，与生产环境同构
            '^/api(?:/|$)': gatewayProxy,
            '^/health/ready(?:\\?|$)': gatewayProxy,
        },
    },
})
