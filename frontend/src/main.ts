import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import { createApp } from 'vue'
import App from './App.vue'
import { setAuthAdapter } from './api/http'
import { vAuth } from './directives/auth'
import router, { handleSessionExpired } from './router'
import { useAuthStore } from './stores/auth'
import './style.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(ElementPlus, { locale: zhCn })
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
app.mount('#app')
