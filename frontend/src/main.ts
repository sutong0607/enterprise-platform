import { createPinia } from 'pinia'
// Stage 14: Element Plus components are auto-imported on demand by unplugin-vue-components
// (see vite.config.ts) instead of registering the whole library; keep only base CSS variables
// (locale is provided by <el-config-provider> in App.vue).
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import { createApp } from 'vue'
import App from './App.vue'
import { setAuthAdapter } from './api/http'
import { vAuth } from './directives/auth'
import router, { handleSessionExpired } from './router'
import { useAuthStore } from './stores/auth'
import { initMonitoring } from './utils/monitoring'
import './style.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.directive('auth', vAuth)

// The http layer asks this adapter for the in-memory token and delegates a 401
// to the store's single-flight refresh; an unrecoverable 401 lands on /login.
const auth = useAuthStore(pinia)
setAuthAdapter({
  getAccessToken: () => auth.accessToken,
  hasRefreshToken: () => auth.hasRefreshToken,
  refresh: () => auth.refresh(),
  onAuthFailure: () => handleSessionExpired(),
})

app.use(router)
// Sentry + Web Vitals are inactive when VITE_SENTRY_DSN is not set.
initMonitoring(app)
app.mount('#app')
