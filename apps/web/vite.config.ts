import { fileURLToPath, URL } from 'node:url'

import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

export default defineConfig({
    plugins: [vue()],
    resolve: {
        alias: {
            '@': fileURLToPath(new URL('./src', import.meta.url)),
        },
    },
    // 组件与路由冒烟测试：C1-07 接入前先固定“路由存在、页面能挂载”这条底线。
    test: {
        environment: 'jsdom',
        include: ['src/**/*.spec.ts'],
        restoreMocks: true,
        // 顶栏引用公开目录的站点标记，测试环境把根路径资源映射到真实文件
        alias: { '/mark.svg': fileURLToPath(new URL('./public/mark.svg', import.meta.url)) },
    },
    server: {
        port: 5173,
        // 工作区包（@asp/ui-tokens）通过符号链接指向 apps/packages，需要放开上一级目录
        fs: { allow: ['..'] },
        proxy: {
            // 开发期通过网关访问后端，与生产环境同构
            '/api': {
                target: process.env.ASP_GATEWAY_URL || 'http://127.0.0.1:8080',
                changeOrigin: true,
            },
        },
    },
})
