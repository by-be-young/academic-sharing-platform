import { createPinia } from 'pinia'
import { createApp } from 'vue'

import '@asp/ui-tokens/tokens.css'
import './styles/app.css'
import './styles/atlas.css'
import './styles/archive.css'
import './styles/stats.css'
import './styles/workbench.css'
import './styles/home.css'
import './styles/motion.css'

import App from './App.vue'
import { installNavigationRecovery } from './composables/navigationRecovery'
import { initTheme } from './composables/useTheme'
import { mountRevealListeners, revealDirective } from './directives/reveal'
import { router } from './router'

// 主题必须在挂载前落到 <html> 上，避免首帧闪白
initTheme()
mountRevealListeners()
// 必须在 use(router) 触发首屏导航前安装，确保首屏懒加载失败也能恢复
installNavigationRecovery(router)

createApp(App)
    .use(createPinia())
    .use(router)
    .directive('reveal', revealDirective)
    .mount('#app')
