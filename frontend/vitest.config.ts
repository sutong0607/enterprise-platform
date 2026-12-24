import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [vue()],
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    include: ['src/**/__tests__/**/*.spec.ts'],
    clearMocks: true,
    css: false,
    coverage: {
      provider: 'v8',
      reporter: ['text-summary', 'json-summary', 'lcov', 'html'],
      reportsDirectory: './coverage',
      // Stage 13 gate scope: request layer, stores, router, permission directive, key components
      // and shared utils. Page views are covered by the Playwright E2E suite instead.
      include: [
        'src/api/**/*.ts',
        'src/stores/**/*.ts',
        'src/router/**/*.ts',
        'src/directives/**/*.ts',
        'src/components/**/*.{ts,vue}',
        'src/utils/**/*.ts',
      ],
      exclude: ['src/**/__tests__/**', 'src/test/**', 'src/types/**', 'src/**/*.d.ts'],
      thresholds: {
        lines: 70,
        statements: 70,
        branches: 55,
        functions: 65,
      },
    },
  },
})
