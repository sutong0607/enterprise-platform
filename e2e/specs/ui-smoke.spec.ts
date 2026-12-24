import { expect, test } from '@playwright/test'
import { closeRedis, loginUi } from '../support/api'

test.describe('主流程 · 前端关键页面可访问性', () => {
  test.afterAll(async () => {
    await closeRedis()
  })

  test('登录后可打开 CRM / 流程 / 表单 / 报表 / 计费页面且无 5xx', async ({ page }) => {
    const pageErrors: string[] = []
    const serverErrors: string[] = []
    page.on('pageerror', (error) => pageErrors.push(error.message))
    page.on('response', (response) => {
      if (response.status() >= 500) serverErrors.push(`${response.status()} ${response.url()}`)
    })

    await loginUi(page, 'admin', 'Admin@123456')

    const pages: Array<[string, string]> = [
      ['/crm/customer', 'h1:has-text("客户管理")'],
      ['/workflow/definition', 'h1:has-text("流程定义")'],
      ['/form/definition', 'h1:has-text("表单定义")'],
      ['/report/dataset', '[data-testid=report-dataset-page]'],
      ['/report/dashboard', '[data-testid=report-dashboard-page]'],
      ['/billing/plan', '[data-testid=billing-plan-page]'],
      ['/billing/subscription', '[data-testid=billing-subscription-page]'],
      ['/billing/bill', '[data-testid=billing-bill-page]'],
      ['/billing/payment', '[data-testid=billing-payment-page]'],
    ]
    for (const [path, selector] of pages) {
      await page.goto(path, { waitUntil: 'domcontentloaded' })
      await page.locator(selector).first().waitFor({ timeout: 25_000 })
      await page.waitForTimeout(250)
    }
    await page.screenshot({ path: 'test-results/ui-main-pages.png', fullPage: true })

    expect(pageErrors, 'uncaught page errors').toEqual([])
    expect(serverErrors, '5xx responses').toEqual([])
  })
})
