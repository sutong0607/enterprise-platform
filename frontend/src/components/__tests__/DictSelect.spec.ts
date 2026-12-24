import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import type { DictDataView } from '../../types/system'

const mocks = vi.hoisted(() => ({ getDictOptions: vi.fn() }))

vi.mock('../../api/system', () => ({
  getDictOptions: mocks.getDictOptions,
}))

import DictSelect from '../DictSelect.vue'
import { useDictStore } from '../../stores/dict'

function dictRow(overrides: Partial<DictDataView>): DictDataView {
  return {
    id: '1',
    dictType: 'user_status',
    dictLabel: '启用',
    dictValue: '1',
    cssClass: null,
    listClass: null,
    isDefault: 0,
    sortNo: 0,
    status: 1,
    remark: null,
    createdAt: null,
    updatedAt: null,
    ...overrides,
  }
}

const statusOptions: DictDataView[] = [
  dictRow({ id: '1', dictLabel: '来自接口-启用', dictValue: '1', sortNo: 10 }),
  dictRow({ id: '2', dictLabel: '来自接口-停用', dictValue: '0', sortNo: 20 }),
]
const genderOptions: DictDataView[] = [
  dictRow({ id: '3', dictType: 'gender', dictLabel: '来自接口-男', dictValue: '1' }),
]

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  mocks.getDictOptions.mockReset()
  mocks.getDictOptions.mockResolvedValue(statusOptions)
})

describe('DictSelect', () => {
  it('loads options from the dictionary API by dictType instead of hard-coded enums', async () => {
    const wrapper = mount(DictSelect, {
      props: { dictType: 'user_status' },
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()
    await nextTick()

    expect(mocks.getDictOptions).toHaveBeenCalledTimes(1)
    expect(mocks.getDictOptions).toHaveBeenCalledWith('user_status')
    const dict = useDictStore(pinia)
    expect(dict.optionsFor('user_status').map((item) => item.dictLabel)).toEqual([
      '来自接口-启用',
      '来自接口-停用',
    ])
    expect(dict.optionsFor('user_status').map((item) => item.dictValue)).toEqual(['1', '0'])

    // The labels rendered inside el-option come from the mocked API response only.
    const optionLabels = wrapper
      .findAllComponents({ name: 'ElOption' })
      .map((option) => option.props('label'))
    if (optionLabels.length) {
      expect(optionLabels).toEqual(['来自接口-启用', '来自接口-停用'])
    }
  })

  it('caches options per dictionary type and loads the new type when dictType changes', async () => {
    mocks.getDictOptions.mockResolvedValueOnce(statusOptions).mockResolvedValueOnce(genderOptions)
    const wrapper = mount(DictSelect, {
      props: { dictType: 'user_status' },
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()
    await nextTick()
    expect(mocks.getDictOptions).toHaveBeenCalledTimes(1)

    // A second component for the same type reuses the cached options (no duplicate request).
    mount(DictSelect, {
      props: { dictType: 'user_status' },
      global: { plugins: [pinia, ElementPlus] },
    })
    await flushPromises()
    expect(mocks.getDictOptions).toHaveBeenCalledTimes(1)

    await wrapper.setProps({ dictType: 'gender' })
    await flushPromises()
    await nextTick()

    expect(mocks.getDictOptions).toHaveBeenCalledTimes(2)
    expect(mocks.getDictOptions).toHaveBeenLastCalledWith('gender')
    expect(
      useDictStore(pinia)
        .optionsFor('gender')
        .map((item) => item.dictLabel),
    ).toEqual(['来自接口-男'])
  })
})
