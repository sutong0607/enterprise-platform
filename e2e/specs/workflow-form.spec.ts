import { expect, test } from '@playwright/test'
import { Api, closeRedis, tag } from '../support/api'

test.describe('主流程 · 表单引擎 + 审批流', () => {
  let api: Api
  test.beforeAll(async () => {
    api = await Api.create()
  })
  test.afterAll(async () => {
    await api.dispose()
    await closeRedis()
  })

  test('表单定义发布 → 表单校验拦截 → 发起审批 → 审批通过', async () => {
    const admin = await api.login('admin', 'Admin@123456')
    const token = admin.accessToken

    const formKey = tag('E13FORM').toLowerCase()
    const form = await api.ok<any>('POST', '/form/definitions', {
      token,
      data: {
        formKey,
        formName: `E2E 请假表单 ${formKey}`,
        schema: {
          fields: [
            {
              key: 'days',
              label: '请假天数',
              type: 'NUMBER',
              required: true,
              rules: [{ type: 'min', value: 1 }],
            },
            { key: 'reason', label: '事由', type: 'TEXT' },
          ],
        },
        remark: 'Stage 13 E2E',
      },
    })
    expect(form.status).toBe('DRAFT')
    const published = await api.ok<any>('POST', `/form/definitions/${form.id}/publish`, { token })
    expect(published.status).toBe('ACTIVE')

    const defKey = `${formKey}_flow`
    const definition = {
      nodes: [
        { key: 'start', name: '开始', type: 'START' },
        {
          key: 'approve',
          name: '审批',
          type: 'APPROVAL',
          approvalMode: 'ANY',
          approver: { type: 'USER', userIds: ['1'] },
        },
        { key: 'end', name: '结束', type: 'END' },
      ],
      edges: [
        { from: 'start', to: 'approve' },
        { from: 'approve', to: 'end' },
      ],
      settings: { rejectPolicy: 'TO_STARTER' },
    }
    const workflow = await api.ok<any>('POST', '/workflow/definitions', {
      token,
      data: { defKey, defName: `E2E 审批流程 ${defKey}`, definition, remark: 'Stage 13 E2E' },
    })
    const wfPublished = await api.ok<any>('POST', `/workflow/definitions/${workflow.id}/publish`, {
      token,
    })
    expect(wfPublished.status).toBe('ACTIVE')

    const badBusinessKey = tag('E13BAD')
    const invalid = await api.call('POST', '/workflow/instances', {
      token,
      data: {
        defKey,
        businessKey: badBusinessKey,
        title: `E2E 非法表单 ${badBusinessKey}`,
        formKey,
        formData: { days: 0 },
        variables: {},
      },
    })
    expect(invalid.status).toBe(400)
    expect(invalid.body.message).toContain('表单校验失败')

    const businessKey = tag('E13GOOD')
    const started = await api.ok<any>('POST', '/workflow/instances', {
      token,
      data: {
        defKey,
        businessKey,
        title: `E2E 请假审批 ${businessKey}`,
        formKey,
        formData: { days: 3, reason: 'E2E 年假' },
        variables: {},
      },
    })
    expect(started.instance.status).toBe('RUNNING')
    expect(started.instance.currentNodeKey).toBe('approve')
    const task = (started.tasks as any[]).find((item) => item.status === 'PENDING')
    expect(task, 'a pending approval task must be created').toBeTruthy()

    // The form instance was persisted with the validated payload.
    const formInstances = await api.ok<any>('GET', `/form/instances?formKey=${formKey}&size=10`, {
      token,
    })
    expect(formInstances.total).toBeGreaterThanOrEqual(1)
    expect(formInstances.list[0].businessKey).toBe(businessKey)

    const approved = await api.ok<any>('POST', `/workflow/tasks/${task.id}/approve`, {
      token,
      data: { comment: 'E2E 同意' },
    })
    expect(approved.instance.status).toBe('APPROVED')

    // Duplicate businessKey is rejected: workflow start is idempotent.
    const duplicate = await api.call('POST', '/workflow/instances', {
      token,
      data: {
        defKey,
        businessKey,
        title: `E2E 重复 ${businessKey}`,
        formKey,
        formData: { days: 3 },
        variables: {},
      },
    })
    expect(duplicate.status).toBe(400)
  })
})
