import { defineConfig } from '@playwright/test'

/**
 * Stage 13 Playwright E2E.
 *
 * The suite runs against an already started real stack (backend 8080 + frontend 5173 +
 * MySQL 8.4 + Redis 7 + MinIO). It never starts or mocks the services; see e2e/README.md.
 * Environment:
 *   E2E_WEB_URL (default http://127.0.0.1:5173), E2E_API_URL (default http://127.0.0.1:8080)
 *   E2E_REDIS_HOST / E2E_REDIS_PORT / E2E_REDIS_PASSWORD (captcha lookup)
 *   E2E_MYSQL_HOST / E2E_MYSQL_PORT / E2E_MYSQL_USER / E2E_MYSQL_PASSWORD / E2E_MYSQL_DATABASE
 *   E2E_BILLING_CALLBACK_SECRET (must equal backend BILLING_CALLBACK_SECRET)
 */
export default defineConfig({
  testDir: './specs',
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  timeout: 120_000,
  expect: { timeout: 15_000 },
  reporter: [
    ['list'],
    ['json', { outputFile: 'test-results/results.json' }],
    ['html', { outputFolder: 'playwright-report', open: 'never' }],
  ],
  use: {
    baseURL: process.env.E2E_WEB_URL ?? 'http://127.0.0.1:5173',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
    actionTimeout: 15_000,
    navigationTimeout: 30_000,
  },
  outputDir: 'test-results/artifacts',
})
