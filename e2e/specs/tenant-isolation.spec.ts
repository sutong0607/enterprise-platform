import { expect, test } from '@playwright/test'
import { Api, RID, closeRedis, mysqlConfigured, redisGet, withMysql } from '../support/api'

const OTHER_TENANT_ID = 19002
const OTHER_USER_ID = 19001
const ADMIN_BCRYPT = '$2a$10$ilBaRYtUn3ZPx37oVpTngO9gEIGjjV2rROcwYZ7WRDgwW6atwGNNu'
const TENANT_CODE = `e13-tenant-${RID.toLowerCase()}`

test.describe('主流程 · 多租户隔离', () => {
  let api: Api
  let fixtureReady = false

  test.beforeAll(async () => {
    api = await Api.create()
    if (!mysqlConfigured()) return
    // Same approach as the backend RBAC tests: a second tenant fixture in sys_tenant/sys_user.
    await withMysql(async (conn) => {
      await conn.query('DELETE FROM sys_user WHERE id = ?', [OTHER_USER_ID])
      await conn.query('DELETE FROM sys_tenant WHERE id = ?', [OTHER_TENANT_ID])
      await conn.query(
        'INSERT INTO sys_tenant (id, tenant_id, tenant_code, tenant_name, status, expire_at) VALUES (?, ?, ?, ?, 1, ?)',
        [OTHER_TENANT_ID, OTHER_TENANT_ID, TENANT_CODE, `E2E 另一租户 ${RID}`, '2099-12-31 23:59:59.000'],
      )
      await conn.query(
        'INSERT INTO sys_user (id, tenant_id, username, password, nickname, status) VALUES (?, ?, ?, ?, ?, 1)',
        [OTHER_USER_ID, OTHER_TENANT_ID, 'admin', ADMIN_BCRYPT, 'E2E 异租户管理员'],
      )
    })
    fixtureReady = true
  })

  test.afterAll(async () => {
    if (fixtureReady) {
      await withMysql(async (conn) => {
        await conn.query('DELETE FROM sys_user WHERE id = ?', [OTHER_USER_ID])
        await conn.query('DELETE FROM sys_tenant WHERE id = ?', [OTHER_TENANT_ID])
      }).catch(() => undefined)
    }
    await api.dispose()
    await closeRedis()
  })

  test('租户 1 管理员不可见/不可读租户 2 用户；tenantCode 登录进入租户 2', async () => {
    test.skip(!mysqlConfigured(), 'set E2E_MYSQL_HOST/.. to enable database fixture checks')
    expect(fixtureReady).toBe(true)

    const admin = await api.login('admin', 'Admin@123456')

    // Cross-tenant read is 404 (existence not leaked) and tenant-1 list excludes tenant-2 ids.
    await api.expectStatus('GET', `/system/users/${OTHER_USER_ID}`, { token: admin.accessToken }, 404)
    const list = await api.ok<any>('GET', '/system/users', { token: admin.accessToken })
    expect((list as any[]).map((row) => String(row.id))).not.toContain(String(OTHER_USER_ID))

    // The same username 'admin' plus tenantCode logs into the second tenant.
    const other = await api.login('admin', 'Admin@123456', TENANT_CODE)
    const me = await api.ok<any>('GET', '/auth/me', { token: other.accessToken })
    expect(String(me.user.tenantId)).toBe(String(OTHER_TENANT_ID))
    expect(String(me.user.id)).toBe(String(OTHER_USER_ID))

    // No role in tenant 2: permission checks evaluate inside that tenant and deny billing access.
    await api.expectStatus('GET', '/billing/plans', { token: other.accessToken }, 403)

    // Unknown tenant code is rejected with a clear error envelope.
    const badCaptcha = await api.ok<any>('GET', '/auth/captcha')
    const badCode = await api.call('POST', '/auth/login', {
      data: {
        username: 'admin',
        password: 'Admin@123456',
        uuid: badCaptcha.uuid,
        code: await redisGet(`auth:captcha:${badCaptcha.uuid}`),
        tenantCode: 'no-such-tenant-e13',
      },
    })
    expect(badCode.status).toBe(400)
  })
})
