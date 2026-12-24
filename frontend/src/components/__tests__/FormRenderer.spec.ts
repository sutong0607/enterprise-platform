import { beforeEach, describe, expect, it } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import { nextTick, ref } from 'vue'
import FormRenderer from '../FormRenderer.vue'
import { validateForm } from '../../utils/formSchema'
import type { FormFieldSchema, FormSchemaModel } from '../../types/form'

interface ValidationResult {
  valid: boolean
  data: Record<string, unknown>
  errors: string[]
  fieldErrors: Record<string, string>
  message: string
}

const options = (...pairs: string[]) => {
  const out: Array<{ label: string; value: string }> = []
  for (let i = 0; i + 1 < pairs.length; i += 2) out.push({ label: pairs[i]!, value: pairs[i + 1]! })
  return out
}

function field(
  key: string,
  label: string,
  type: string,
  extra: Partial<FormFieldSchema> = {},
): FormFieldSchema {
  return { key, label, type, ...extra }
}

async function mountRenderer(
  schema: FormSchemaModel,
  initial: Record<string, unknown>,
  readonly = false,
) {
  const model = ref<Record<string, unknown>>({ ...initial })
  const holder: { wrapper?: ReturnType<typeof mount> } = {}
  const wrapper = mount(FormRenderer, {
    props: {
      schema,
      layout: { columns: 2 },
      readonly,
      modelValue: model.value,
      'onUpdate:modelValue': (value: Record<string, unknown>) => {
        model.value = value
        if (holder.wrapper) void holder.wrapper.setProps({ modelValue: value })
      },
    },
    global: { plugins: [ElementPlus] },
  })
  holder.wrapper = wrapper
  await flushPromises()
  await nextTick()
  return { wrapper, model }
}

function validateOf(wrapper: ReturnType<typeof mount>): ValidationResult {
  return (wrapper.vm as unknown as { validate: () => ValidationResult }).validate()
}

beforeEach(() => {
  setActivePinia(createPinia())
})

describe('FormRenderer', () => {
  it('renders every field type from schema, applies defaults and validates required fields', async () => {
    const schema: FormSchemaModel = {
      fields: [
        field('name', '姓名', 'TEXT', { required: true }),
        field('days', '请假天数', 'NUMBER', {
          required: true,
          rules: [
            { type: 'min', value: 1 },
            { type: 'max', value: 10 },
          ],
        }),
        field('leaveType', '请假类型', 'SELECT', {
          required: true,
          props: { options: options('事假', 'PERSONAL', '病假', 'SICK') },
        }),
        field('startDate', '开始日期', 'DATE'),
        field('tags', '标签', 'MULTI_SELECT', {
          props: { options: options('重要', 'RED', '普通', 'BLUE') },
        }),
        field('urgent', '加急', 'SWITCH'),
        field('country', '国家', 'TEXT', { defaultValue: '中国' }),
        field('note', '说明', 'DESCRIPTION', { props: { description: '请如实填写' } }),
      ],
      validators: [],
      linkage: [],
      settings: {},
    }
    const { wrapper, model } = await mountRenderer(schema, { days: 2, leaveType: 'PERSONAL' })

    expect(wrapper.find('[data-testid="form-renderer"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="form-field-name"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="form-field-days"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="form-field-startDate"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="form-field-tags"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="form-field-urgent"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('请如实填写')

    // default value is applied to the emitted v-model data
    expect(model.value.country).toBe('中国')

    const missing = validateOf(wrapper)
    expect(missing.valid).toBe(false)
    expect(missing.errors).toEqual(['姓名不能为空'])
    expect(missing.fieldErrors.name).toBe('姓名不能为空')
    expect(missing.message).toBe('表单校验失败：姓名不能为空')
    await nextTick()
    expect(wrapper.find('[data-testid="form-renderer-summary"]').text()).toContain(
      '表单校验失败：姓名不能为空',
    )

    await wrapper.find('[data-testid="form-field-name"] input').setValue('张三')
    await nextTick()
    const valid = validateOf(wrapper)
    expect(valid.valid).toBe(true)
    expect(valid.data.name).toBe('张三')
    expect(valid.data.days).toBe(2)
    expect(valid.data.country).toBe('中国')
    await nextTick()
    expect(wrapper.find('[data-testid="form-renderer-summary"]').exists()).toBe(false)
  })

  it('produces the same range / pattern / cross-field messages as the backend validator', async () => {
    const schema: FormSchemaModel = {
      fields: [
        field('days', '请假天数', 'NUMBER', {
          required: true,
          rules: [
            { type: 'min', value: 1 },
            { type: 'max', value: 10 },
          ],
        }),
        field('code', '编码', 'TEXT', {
          rules: [{ type: 'pattern', pattern: '^[A-Z]{2}\\d{3}$' }],
        }),
        field('startDate', '开始日期', 'DATE', { required: true }),
        field('endDate', '结束日期', 'DATE', { required: true }),
      ],
      validators: [
        { expression: '$form.endDate > $form.startDate', message: '结束日期必须晚于开始日期' },
      ],
      linkage: [],
      settings: {},
    }

    const invalid = await mountRenderer(schema, {
      days: 11,
      code: 'bad',
      startDate: '2026-05-10',
      endDate: '2026-05-01',
    })
    const rejected = validateOf(invalid.wrapper)
    expect(rejected.valid).toBe(false)
    expect(rejected.errors).toEqual([
      '请假天数不能大于10',
      '编码格式不正确',
      '结束日期必须晚于开始日期',
    ])
    expect(rejected.message).toBe(
      '表单校验失败：请假天数不能大于10；编码格式不正确；结束日期必须晚于开始日期',
    )
    expect(rejected.fieldErrors).toEqual({
      days: '请假天数不能大于10',
      code: '编码格式不正确',
    })

    const valid = await mountRenderer(schema, {
      days: 3,
      code: 'AB123',
      startDate: '2026-05-01',
      endDate: '2026-05-03',
    })
    expect(validateOf(valid.wrapper).valid).toBe(true)

    const badDate = validateForm(schema, {
      days: 3,
      code: 'AB123',
      startDate: '2026-13-01',
      endDate: '2026-05-03',
    })
    expect(badDate.errors).toEqual(['开始日期必须是有效的日期（yyyy-MM-dd）'])

    const badRange = validateForm(
      {
        ...schema,
        validators: [],
      },
      { days: 0, code: 'AB123', startDate: '2026-05-01', endDate: '2026-05-03' },
    )
    expect(badRange.errors).toEqual(['请假天数不能小于1'])
  })

  it('applies linkage visibility, required, disabled and option changes and drops hidden values', async () => {
    const schema: FormSchemaModel = {
      fields: [
        field('leaveType', '请假类型', 'SELECT', {
          required: true,
          props: { options: options('事假', 'PERSONAL', '病假', 'SICK') },
        }),
        field('subType', '请假子类型', 'RADIO', {
          props: { options: options('年假', 'A', '调休', 'B') },
        }),
        field('sickNote', '病假说明', 'TEXT'),
        field('legacy', '旧编码', 'TEXT', { rules: [{ type: 'maxLength', value: 2 }] }),
      ],
      validators: [],
      linkage: [
        { when: '$form.leaveType != "SICK"', target: 'sickNote', visible: false, required: false },
        { when: '$form.leaveType == "SICK"', target: 'sickNote', visible: true, required: true },
        {
          when: '$form.leaveType == "SICK"',
          target: 'subType',
          options: options('病假-门诊', 'C', '病假-住院', 'D'),
        },
        { when: '$form.leaveType == "SICK"', target: 'legacy', disabled: true },
      ],
      settings: {},
    }

    const { wrapper, model } = await mountRenderer(schema, {
      leaveType: 'PERSONAL',
      subType: 'A',
      sickNote: 'stale',
    })
    await wrapper.setProps({ modelValue: model.value })
    await nextTick()

    // hidden field is removed from the v-model data and not rendered
    expect(model.value.sickNote).toBeUndefined()
    expect(wrapper.find('[data-testid="form-field-sickNote"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('年假')

    model.value = { ...model.value, leaveType: 'SICK', subType: 'C' }
    await wrapper.setProps({ modelValue: model.value })
    await nextTick()
    expect(wrapper.find('[data-testid="form-field-sickNote"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('病假-门诊')
    expect(wrapper.text()).not.toContain('年假')

    const required = validateOf(wrapper)
    expect(required.valid).toBe(false)
    expect(required.errors).toEqual(['病假说明不能为空'])

    model.value = {
      ...model.value,
      sickNote: '医院证明',
      subType: 'C',
      legacy: 'longer',
    }
    await wrapper.setProps({ modelValue: model.value })
    await nextTick()
    // disabled field skips validation -> legacy stays valid despite maxLength 2
    expect(validateOf(wrapper).valid).toBe(true)

    model.value = { leaveType: 'PERSONAL', subType: 'A', legacy: 'longer' }
    await wrapper.setProps({ modelValue: model.value })
    await nextTick()
    const legacyError = validateOf(wrapper)
    expect(legacyError.valid).toBe(false)
    expect(legacyError.errors).toEqual(['旧编码长度不能超过2个字符'])
  })

  it('renders readonly values (select labels, switch, subtable) without editable controls', async () => {
    const schema: FormSchemaModel = {
      fields: [
        field('name', '姓名', 'TEXT', { required: true }),
        field('days', '请假天数', 'NUMBER'),
        field('leaveType', '请假类型', 'SELECT', {
          props: { options: options('事假', 'PERSONAL', '病假', 'SICK') },
        }),
        field('urgent', '加急', 'SWITCH'),
        field('startDate', '开始日期', 'DATE'),
        field('remark', '备注', 'TEXTAREA'),
        field('items', '物品明细', 'SUBTABLE', {
          props: {
            columns: [
              field('item', '物品', 'TEXT', { required: true }),
              field('qty', '数量', 'NUMBER'),
            ],
          },
        }),
      ],
      validators: [],
      linkage: [],
      settings: {},
    }
    const { wrapper } = await mountRenderer(
      schema,
      {
        name: '张三',
        days: 3,
        leaveType: 'SICK',
        urgent: true,
        startDate: '2026-05-01',
        remark: '备注内容',
        items: [{ item: '电脑', qty: 2 }],
      },
      true,
    )

    expect(wrapper.find('[data-testid="form-readonly-name"]').text()).toBe('张三')
    expect(wrapper.find('[data-testid="form-readonly-days"]').text()).toBe('3')
    expect(wrapper.find('[data-testid="form-readonly-leaveType"]').text()).toBe('病假')
    expect(wrapper.find('[data-testid="form-readonly-urgent"]').text()).toBe('是')
    expect(wrapper.find('[data-testid="form-readonly-startDate"]').text()).toBe('2026-05-01')
    expect(wrapper.find('[data-testid="form-readonly-remark"]').text()).toBe('备注内容')
    expect(wrapper.find('[data-testid="form-field-name"] input').exists()).toBe(false)
    expect(wrapper.find('[data-testid="form-field-days"] input').exists()).toBe(false)
    expect(wrapper.find('[data-testid="form-field-name"]').text()).toContain('姓名')
    expect(wrapper.find('[data-testid="form-readonly-subtable"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="form-readonly-subtable"]').text()).toContain('电脑')
    expect(wrapper.find('[data-testid="form-readonly-subtable"]').text()).toContain('2')
  })
})
