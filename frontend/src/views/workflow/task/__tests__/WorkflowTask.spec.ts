import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { nextTick } from 'vue'
import type {
  WorkflowInstanceDetailView,
  WorkflowTaskCounts,
  WorkflowTaskView as WorkflowTaskRow,
} from '../../../../types/workflow'
import { vAuth } from '../../../../directives/auth'
import { useAuthStore } from '../../../../stores/auth'

const mocks = vi.hoisted(() => ({
  listTodoTasks: vi.fn(),
  listDoneTasks: vi.fn(),
  getTaskCounts: vi.fn(),
  getInstanceDetail: vi.fn(),
  approveTask: vi.fn(),
  rejectTask: vi.fn(),
  transferTask: vi.fn(),
  addSignTask: vi.fn(),
  withdrawTask: vi.fn(),
  updateTaskFormData: vi.fn(),
  getDictOptions: vi.fn(),
}))

vi.mock('../../../../api/workflow', () => ({
  listTodoTasks: mocks.listTodoTasks,
  listDoneTasks: mocks.listDoneTasks,
  getTaskCounts: mocks.getTaskCounts,
  getInstanceDetail: mocks.getInstanceDetail,
  approveTask: mocks.approveTask,
  rejectTask: mocks.rejectTask,
  transferTask: mocks.transferTask,
  addSignTask: mocks.addSignTask,
  withdrawTask: mocks.withdrawTask,
  updateTaskFormData: mocks.updateTaskFormData,
}))
vi.mock('../../../../api/system', () => ({ getDictOptions: mocks.getDictOptions }))

import WorkflowTaskView from '../index.vue'

function task(overrides: Partial<WorkflowTaskRow> = {}): WorkflowTaskRow {
  return {
    id: 't1',
    instanceId: 'i1',
    nodeExecId: 'ne1',
    nodeKey: 'review',
    nodeName: '会签审批',
    taskName: '会签审批',
    assigneeId: '1',
    assigneeName: '管理员',
    assigneeType: 'USER',
    approveMode: 'ALL',
    approveCount: 0,
    requiredCount: 2,
    status: 'PENDING',
    dueAt: null,
    finishedAt: null,
    createdAt: '2026-12-24 18:00:00',
    instanceTitle: 'S8 待办标题',
    instanceStatus: 'RUNNING',
    instanceBusinessKey: 'S8-INBOX-1',
    defKey: 's8_inbox',
    ...overrides,
  }
}

function detail(): WorkflowInstanceDetailView {
  return {
    instance: {
      id: 'i1',
      defId: 'd1',
      defKey: 's8_inbox',
      defVersion: 1,
      businessKey: 'S8-INBOX-1',
      businessType: null,
      title: 'S8 待办标题',
      status: 'RUNNING',
      currentNodeKey: 'review',
      currentNodeName: '会签审批',
      formData: { amount: 5000 },
      variables: {},
      formKey: null,
      formVersion: null,
      formInstanceId: null,
      startedBy: '2',
      startedByName: '张三',
      startedAt: '2026-12-24 18:00:00',
      endedAt: null,
      createdAt: '2026-12-24 18:00:00',
    },
    definition: null,
    nodes: [
      {
        id: 'ne1',
        nodeKey: 'review',
        nodeName: '会签审批',
        nodeType: 'APPROVAL',
        visitNo: 1,
        status: 'RUNNING',
        approveMode: 'ALL',
        requiredCount: 2,
        approveCount: 0,
        enteredAt: '2026-12-24 18:00:00',
        finishedAt: null,
        dueAt: null,
        timeoutAction: null,
        remindedAt: null,
        timeoutAt: null,
        branchTarget: null,
      },
    ],
    tasks: [task()],
    records: [
      {
        id: 'r1',
        instanceId: 'i1',
        taskId: 't1',
        nodeKey: 'review',
        nodeName: '会签审批',
        action: 'APPROVE',
        operatorId: '2',
        operatorName: '张三',
        comment: '同意',
        targetUserId: '0',
        createdAt: '2026-12-24 18:02:00',
      },
    ],
    formSchema: null,
    formLayout: null,
  }
}

const counts: WorkflowTaskCounts = { todo: 1, done: 2 }

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  mocks.listTodoTasks.mockResolvedValue({ list: [task()], total: 1, page: 1, size: 10 })
  mocks.listDoneTasks.mockResolvedValue({ list: [], total: 0, page: 1, size: 10 })
  mocks.getTaskCounts.mockResolvedValue(counts)
  mocks.getInstanceDetail.mockResolvedValue(detail())
  mocks.approveTask.mockResolvedValue({
    ...detail(),
    instance: { ...detail().instance, status: 'APPROVED' },
    tasks: [task({ status: 'APPROVED' })],
  })
  mocks.rejectTask.mockResolvedValue(detail())
  mocks.transferTask.mockResolvedValue(detail())
  mocks.addSignTask.mockResolvedValue(detail())
  mocks.withdrawTask.mockResolvedValue(detail())
  mocks.getDictOptions.mockResolvedValue([])

  const auth = useAuthStore()
  auth.user = {
    id: '1',
    tenantId: '1',
    username: 'admin',
    nickname: '管理员',
    realName: '管理员',
    deptId: '1',
    mobile: null,
    email: null,
    avatar: null,
    status: 1,
  }
  auth.permissions = [
    'workflow:task:list',
    'workflow:task:approve',
    'workflow:task:reject',
    'workflow:task:transfer',
    'workflow:task:addsign',
    'workflow:task:withdraw',
  ]
})

function mountPage() {
  return mount(WorkflowTaskView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

describe('WorkflowTaskView (待办/已办)', () => {
  it('loads todo tasks, counts and switches to done tasks via the tab', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(mocks.listTodoTasks).toHaveBeenCalledWith({ page: 1, size: 10, keyword: undefined })
    expect(mocks.getTaskCounts).toHaveBeenCalledTimes(1)
    expect(wrapper.text()).toContain('S8 待办标题')
    expect(wrapper.text()).toContain('会签审批')
    expect(wrapper.find('[data-testid="workflow-task-counts"]').text()).toContain('待办 1')
    expect(wrapper.find('[data-testid="workflow-task-counts"]').text()).toContain('已办 2')

    await wrapper.find('[data-testid="task-tab-done"] input').setValue(true)
    await flushPromises()
    await nextTick()
    expect(mocks.listDoneTasks).toHaveBeenCalledTimes(1)
    expect(wrapper.find('[data-testid="task-tab-done"]').classes()).toContain('is-active')
  })

  it('opens the detail drawer and approves a PENDING task through the prompt + API', async () => {
    const promptSpy = vi
      .spyOn(ElMessageBox, 'prompt')
      .mockResolvedValue({ value: '同意', action: 'confirm' } as never)

    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await wrapper.find('[data-testid="task-open-t1"]').trigger('click')
    await flushPromises()
    await nextTick()
    expect(mocks.getInstanceDetail).toHaveBeenCalledWith('i1')
    expect(wrapper.find('[data-testid="workflow-detail"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('S8 待办标题')
    expect(wrapper.find('[data-testid="task-approve"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="task-reject"]').exists()).toBe(true)

    await wrapper.find('[data-testid="task-approve"]').trigger('click')
    await flushPromises()
    await nextTick()

    expect(promptSpy).toHaveBeenCalledTimes(1)
    expect(mocks.approveTask).toHaveBeenCalledWith('t1', '同意')
    expect(mocks.listTodoTasks).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="task-approve"]').exists()).toBe(false)
  })

  it('hides approve actions for a task already handled (not PENDING)', async () => {
    mocks.getInstanceDetail.mockResolvedValue({
      ...detail(),
      tasks: [task({ status: 'APPROVED' })],
      instance: { ...detail().instance, status: 'APPROVED' },
    })
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    await wrapper.find('[data-testid="task-open-t1"]').trigger('click')
    await flushPromises()
    await nextTick()

    expect(wrapper.find('[data-testid="workflow-detail"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="task-approve"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="task-reject"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('仅可查看详情')
  })
})
