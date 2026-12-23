import { beforeEach, describe, expect, it } from 'vitest'
import { h, nextTick } from 'vue'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../../stores/auth'
import Auth from '../Auth.vue'

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
})

function mountAuth(perm: string | string[]) {
  return mount(Auth, {
    props: { perm },
    slots: {
      default: () => h('button', { id: 'action' }, '新增'),
      'no-perm': () => h('span', { id: 'denied' }, '无权限'),
    },
    global: { plugins: [pinia] },
  })
}

describe('<Auth> component', () => {
  it('renders the default slot when the permission is held', () => {
    const auth = useAuthStore()
    auth.permissions = ['system:user:create']
    const wrapper = mountAuth('system:user:create')

    expect(wrapper.find('#action').exists()).toBe(true)
    expect(wrapper.find('#denied').exists()).toBe(false)
  })

  it('renders the no-perm slot when the permission is missing', () => {
    const auth = useAuthStore()
    auth.permissions = []
    const wrapper = mountAuth('system:user:create')

    expect(wrapper.find('#action').exists()).toBe(false)
    expect(wrapper.find('#denied').exists()).toBe(true)
  })

  it('supports any-of semantics for an array of permission codes', () => {
    const auth = useAuthStore()
    auth.permissions = ['system:user:update']

    expect(mountAuth(['system:user:create', 'system:user:update']).find('#action').exists()).toBe(
      true,
    )
    expect(mountAuth(['system:user:delete']).find('#denied').exists()).toBe(true)
  })

  it('reacts when permissions change', async () => {
    const auth = useAuthStore()
    auth.permissions = []
    const wrapper = mountAuth('system:user:create')
    expect(wrapper.find('#denied').exists()).toBe(true)

    auth.permissions = ['system:user:create']
    await nextTick()

    expect(wrapper.find('#action').exists()).toBe(true)
    expect(wrapper.find('#denied').exists()).toBe(false)
  })
})
