import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import FormDesigner from '../FormDesigner.vue'
import type { FormDesignerModel, FormFieldSchema } from '../../../../types/form'

function emptyModel(): FormDesignerModel {
  return {
    formKey: '',
    formName: '',
    remark: '',
    schema: { fields: [], validators: [], linkage: [], settings: {} },
    layout: { columns: 2, groups: [], spans: {} },
  }
}

function textField(key: string, label: string): FormFieldSchema {
  return { key, label, type: 'TEXT', required: false, props: {}, rules: [] }
}

function mountDesigner(model: FormDesignerModel = emptyModel()) {
  const updates: FormDesignerModel[] = []
  const wrapper = mount(FormDesigner, {
    props: {
      modelValue: model,
      'onUpdate:modelValue': (value: FormDesignerModel) => {
        updates.push(value)
      },
    },
    global: { plugins: [ElementPlus] },
  })
  return { wrapper, updates }
}

function payloadOf(wrapper: ReturnType<typeof mount>): FormDesignerModel {
  return (wrapper.vm as unknown as { getPayload: () => FormDesignerModel }).getPayload()
}

describe('FormDesigner', () => {
  it('drags a palette field onto the canvas, edits its label and emits save/publish payloads', async () => {
    const { wrapper, updates } = mountDesigner()

    await wrapper.find('[data-testid="designer-palette-TEXT"]').trigger('dragstart')
    await wrapper.find('[data-testid="designer-canvas"]').trigger('drop')
    await nextTick()

    expect(payloadOf(wrapper).schema.fields).toHaveLength(1)
    const dragged = payloadOf(wrapper).schema.fields[0]!
    expect(dragged.type).toBe('TEXT')
    expect(dragged.key).toBe('field_1')
    expect(wrapper.find('[data-testid="designer-field-field_1"]').exists()).toBe(true)

    // click-to-add fallback for SELECT (with default options so the schema stays saveable)
    await wrapper.find('[data-testid="designer-palette-SELECT"]').trigger('click')
    await nextTick()
    const selectField = payloadOf(wrapper).schema.fields[1]!
    expect(selectField.type).toBe('SELECT')
    expect(selectField.props?.options).toHaveLength(2)

    await wrapper.find('[data-testid="designer-field-field_1"]').trigger('click')
    await nextTick()
    expect(wrapper.find('[data-testid="designer-label-input"]').exists()).toBe(true)
    await wrapper.find('[data-testid="designer-label-input"]').setValue('请假事由')
    await nextTick()

    expect(payloadOf(wrapper).schema.fields[0]!.label).toBe('请假事由')
    expect(updates.at(-1)?.schema.fields[0]!.label).toBe('请假事由')

    await wrapper.find('[data-testid="designer-save"]').trigger('click')
    await wrapper.find('[data-testid="designer-publish"]').trigger('click')
    const saved = wrapper.emitted('save') as FormDesignerModel[][]
    const published = wrapper.emitted('publish') as FormDesignerModel[][]
    expect(saved).toHaveLength(1)
    expect(saved[0]![0]!.schema.fields[0]!.label).toBe('请假事由')
    expect(published).toHaveLength(1)
    expect(published[0]![0]!.schema.fields.map((field) => field.type)).toEqual(['TEXT', 'SELECT'])
  })

  it('configures validation rules, cross-field validators, linkage and layout groups', async () => {
    const model = emptyModel()
    model.schema.fields = [textField('a', '字段A'), textField('b', '字段B')]
    const { wrapper } = mountDesigner(model)

    await wrapper.find('[data-testid="designer-field-a"]').trigger('click')
    await nextTick()

    // rule: default type is minLength for a TEXT field
    await wrapper.find('[data-testid="designer-add-rule"]').trigger('click')
    await nextTick()
    expect(payloadOf(wrapper).schema.fields[0]!.rules?.[0]).toEqual({
      type: 'minLength',
      value: 1,
    })

    // cross-field validator
    await wrapper.find('[data-testid="designer-add-validator"]').trigger('click')
    await nextTick()
    const expression = wrapper.find('[data-testid="designer-validator-expression"]')
    await expression.setValue('$form.a != ""')
    await nextTick()
    expect(payloadOf(wrapper).schema.validators?.[0]?.expression).toBe('$form.a != ""')

    // linkage rule (default when references the first field, target the second)
    await wrapper.find('[data-testid="designer-add-linkage"]').trigger('click')
    await nextTick()
    const linkage = payloadOf(wrapper).schema.linkage ?? []
    expect(linkage).toHaveLength(1)
    expect(linkage[0]!.target).toBe('b')
    const whenInput = wrapper.find('[data-testid="designer-linkage-when"]')
    await whenInput.setValue('$form.a == "1"')
    await nextTick()
    expect(payloadOf(wrapper).schema.linkage?.[0]?.when).toBe('$form.a == "1"')

    // layout group
    await wrapper.find('[data-testid="designer-add-group"]').trigger('click')
    await nextTick()
    const groupTitle = wrapper.find('input[placeholder="分组标题"]')
    await groupTitle.setValue('基本信息')
    await nextTick()
    expect(payloadOf(wrapper).layout.groups?.[0]?.title).toBe('基本信息')
  })

  it('shows the JSON preview, keeps it in sync, and supports removing a selected field', async () => {
    const model = emptyModel()
    model.formKey = 'demo_form'
    model.formName = '演示表单'
    model.schema.fields = [textField('a', '字段A'), textField('b', '字段B')]
    const { wrapper } = mountDesigner(model)

    await wrapper.find('[data-testid="designer-toggle-json"]').trigger('click')
    await nextTick()
    const preview = wrapper.find('[data-testid="designer-json-preview"]')
    expect(preview.exists()).toBe(true)
    expect((preview.element as HTMLTextAreaElement).value).toContain('"label": "字段A"')

    await wrapper.find('[data-testid="designer-field-a"]').trigger('click')
    await nextTick()
    await wrapper.find('[data-testid="designer-label-input"]').setValue('字段A-更新')
    await nextTick()
    expect((preview.element as HTMLTextAreaElement).value).toContain('字段A-更新')

    await wrapper.find('[data-testid="designer-field-a"]').trigger('click')
    await nextTick()
    ;(wrapper.vm as unknown as { removeSelected: () => void }).removeSelected()
    await nextTick()
    expect(payloadOf(wrapper).schema.fields.map((field) => field.key)).toEqual(['b'])
    expect((preview.element as HTMLTextAreaElement).value).not.toContain('字段A-更新')
  })
})
