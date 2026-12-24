import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { defineConfig, loadEnv } from 'vite'

// The dev server proxies /api to the Spring Boot admin API and strips the /api prefix.
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const proxyTarget = env.VITE_API_PROXY_TARGET || 'http://localhost:8080'
  const wsTarget = proxyTarget.replace(/^http/, 'ws')

  return {
    plugins: [vue(), Components({ dts: false, resolvers: [ElementPlusResolver()] })],
    build: {
      // Stage 14: modern target + vendor splitting for better caching/parallel loads. The entry
      // (Element Plus + Vue runtime) stays statically imported (existing global component usage);
      // ECharts/X6 designers remain lazy route chunks.
      target: 'es2022',
      chunkSizeWarningLimit: 1200,
      // Hidden source maps are only emitted when Sentry is configured (uploaded by CI with
      // sentry-cli; see docs/stage13-observability.md). Otherwise no source maps ship.
      sourcemap: env.VITE_SENTRY_DSN ? 'hidden' : false,
    },
    server: {
      port: 5173,
      proxy: {
        '/api': {
          target: proxyTarget,
          changeOrigin: true,
          rewrite: (path) => path.replace(/^\/api/, ''),
        },
        '/ws': {
          target: wsTarget,
          ws: true,
          changeOrigin: true,
        },
      },
    },
  }
})
