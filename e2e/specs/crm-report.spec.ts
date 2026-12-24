import { expect, test } from '@playwright/test'
import { Api, RID, closeRedis, tag } from '../support/api'

test.describe('主流程 · CRM 与报表', () => {
  let api: Api
  test.beforeAll(async () => {
    api = await Api.create()
  })
  test.afterAll(async () => {
    await api.dispose()
    await closeRedis()
  })

  test('创建客户 → 数据集参数查询 → 看板发布 → 查看返回客户数据', async () => {
    const admin = await api.login('admin', 'Admin@123456')
    const token = admin.accessToken
    const customerNo = tag('E13CUST')
    const customerName = `E2E 客户 ${RID}`

    const customer = await api.ok<any>('POST', '/crm/customers', {
      token,
      data: { customerNo, customerName, customerLevel: 'A', phone: '13800000000' },
    })
    expect(customer.id).toBeTruthy()

    const list = await api.ok<any>('GET', `/crm/customers?keyword=${encodeURIComponent(customerNo)}`, {
      token,
    })
    expect(list.total).toBe(1)
    expect(list.list[0].customerName).toBe(customerName)

    const dataset = await api.ok<any>('POST', '/report/datasets', {
      token,
      data: {
        datasetName: `E13 客户明细 ${RID}`,
        description: 'Stage 13 E2E 参数化数据集',
        sqlTemplate:
          'SELECT c.customer_no, c.customer_name FROM crm_customer c WHERE c.customer_no = :customerNo ORDER BY c.customer_no',
        params: [
          {
            name: 'customerNo',
            label: '客户编号',
            type: 'STRING',
            defaultValue: '',
            required: true,
          },
        ],
        fields: [
          { name: 'customer_no', label: '客户编号', type: 'STRING' },
          { name: 'customer_name', label: '客户名称', type: 'STRING' },
        ],
        timeoutSeconds: 10,
        maxRows: 100,
        cacheSeconds: 0,
      },
    })
    expect(dataset.id).toBeTruthy()

    const run = await api.ok<any>('POST', `/report/datasets/${dataset.id}/test-run`, {
      token,
      data: { params: { customerNo } },
    })
    expect(run.rowCount).toBe(1)
    expect(run.dataSource).toBe('primary')
    expect(run.rows[0].customer_no).toBe(customerNo)
    expect(run.rows[0].customer_name).toBe(customerName)

    // SQL guard rejects a non-SELECT template.
    const badDataset = await api.call('POST', '/report/datasets', {
      token,
      data: {
        datasetName: `E13 非法数据集 ${RID}`,
        sqlTemplate: 'DELETE FROM crm_customer',
        params: [],
        fields: [],
      },
    })
    expect(badDataset.status).toBe(400)

    const dashboard = await api.ok<any>('POST', '/report/dashboards', {
      token,
      data: {
        dashboardName: `E13 客户看板 ${RID}`,
        description: 'Stage 13 E2E 看板',
        gridCols: 12,
        visibleRoleIds: [],
        refreshSeconds: 0,
        cacheSeconds: 0,
        widgets: [
          {
            title: 'E2E 客户明细',
            widgetType: 'TABLE',
            datasetId: dataset.id,
            params: { customerNo },
            fieldMap: {},
            options: {},
            x: 0,
            y: 0,
            w: 12,
            h: 4,
          },
        ],
      },
    })
    expect(dashboard.status).toBe('DRAFT')

    const preview = await api.ok<any>('POST', `/report/dashboards/${dashboard.id}/preview`, {
      token,
    })
    expect(preview.results).toHaveLength(1)
    expect(preview.results[0].error).toBeNull()
    expect(preview.results[0].data.rows[0].customer_no).toBe(customerNo)

    const published = await api.ok<any>('POST', `/report/dashboards/${dashboard.id}/publish`, {
      token,
    })
    expect(published.status).toBe('PUBLISHED')
    const available = await api.ok<any[]>('GET', '/report/dashboards/available', { token })
    expect(available.map((item) => String(item.id))).toContain(String(dashboard.id))

    const viewed = await api.ok<any>('POST', `/report/dashboards/${dashboard.id}/view`, { token })
    expect(viewed.results[0].data.rows[0].customer_name).toBe(customerName)
  })
})
