import { beforeEach, describe, expect, it } from 'vitest'
import { defineComponent, h, nextTick, withDirectives } from 'vue'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../../stores/auth'
import { vAuth } from '../auth'

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
})

function mountHost() {
  const Host = defineComponent({
    setup() {
      return () =>
        h('div', [
          withDirectives(h('button', { id: 'allowed' }, 'allowed'), [
            [vAuth, 'system:user:create'],
          ]),
          withDirectives(h('button', { id: 'denied' }, 'denied'), [[vAuth, 'system:user:delete']]),
          withDirectives(h('button', { id: 'any-of' }, 'any-of'), [
            [vAuth, ['system:user:delete', 'system:user:update']],
          ]),
          withDirectives(h('button', { id: 'none-of' }, 'none-of'), [
            [vAuth, ['x:y:z', 'system:user:delete']],
          ]),
          withDirectives(h('button', { id: 'empty' }, 'empty'), [[vAuth, '']]),
        ])
    },
  })
  return mount(Host, { global: { plugins: [pinia], directives: { auth: vAuth } } })
}

function display(wrapper: ReturnType<typeof mountHost>, id: string): string {
  return (wrapper.find(`#${id}`).element as HTMLElement).style.display
}

describe('v-auth directive', () => {
  it('shows elements when any required permission is held and hides the rest', () => {
    const auth = useAuthStore()
    auth.permissions = ['system:user:create', 'system:user:update']
    const wrapper = mountHost()

    expect(display(wrapper, 'allowed')).not.toBe('none')
    expect(wrapper.find('#allowed').attributes('data-auth-hidden')).toBeUndefined()
    expect(display(wrapper, 'denied')).toBe('none')
    expect(wrapper.find('#denied').attributes('data-auth-hidden')).toBe('true')
    expect(display(wrapper, 'any-of')).not.toBe('none')
    expect(display(wrapper, 'none-of')).toBe('none')
    expect(display(wrapper, 'empty')).toBe('none')
  })

  it('hides everything when no permissions are loaded', () => {
    const wrapper = mountHost()
    for (const id of ['allowed', 'denied', 'any-of', 'none-of', 'empty']) {
      expect(display(wrapper, id)).toBe('none')
    }
  })

  it('re-evaluates on component update when permissions change', async () => {
    const auth = useAuthStore()
    auth.permissions = []
    const Host = defineComponent({
      setup() {
        const a = useAuthStore()
        return () =>
          h('div', { 'data-count': a.permissions.length }, [
            withDirectives(h('button', { id: 'dynamic' }, 'dynamic'), [[vAuth, 'perm-x']]),
          ])
      },
    })
    const wrapper = mount(Host, { global: { plugins: [pinia], directives: { auth: vAuth } } })
    expect(display(wrapper, 'dynamic')).toBe('none')

    auth.permissions = ['perm-x']
    await nextTick()
    expect(display(wrapper, 'dynamic')).not.toBe('none')
    expect(wrapper.find('#dynamic').attributes('data-auth-hidden')).toBeUndefined()
  })
})
