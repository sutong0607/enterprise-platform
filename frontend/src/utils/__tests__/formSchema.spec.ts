import { describe, expect, it } from 'vitest'
import type { FormFieldSchema, FormOption, FormSchemaModel } from '../../types/form'
import {
  allowedRuleTypes,
  canIndexField,
  cloneJson,
  computeFieldStates,
  contextOfData,
  evaluateFormExpression,
  fieldLabel,
  fieldType,
  hasRequiredRule,
  isEmptyValue,
  isOptionType,
  optionLabel,
  validateForm,
} from '../formSchema'

const cascaderOptions = (options: unknown): FormOption[] => options as FormOption[]

const text = (key: string, extra: Partial<FormFieldSchema> = {}): FormFieldSchema => ({
  key,
  label: key,
  type: 'TEXT',
  ...extra,
})

describe('formSchema helpers', () => {
  it('clones JSON values deeply and keeps primitives untouched', () => {
    const source = { a: 1, b: [1, { c: 'x' }], d: null }
    const copy = cloneJson(source)
    expect(copy).toEqual(source)
    expect(copy).not.toBe(source)
    expect(copy.b).not.toBe(source.b)
    expect(cloneJson(5)).toBe(5)
    expect(cloneJson(null)).toBeNull()
  })

  it('derives field metadata (type, label, required, option/index capability)', () => {
    expect(fieldType({ key: 'a', label: '', type: 'select' })).toBe('SELECT')
    expect(fieldType({ key: 'a', label: '', type: undefined as never })).toBe('')
    expect(fieldLabel({ key: 'k', label: '  Name  ', type: 'TEXT' })).toBe('Name')
    expect(fieldLabel({ key: 'k', label: '', type: 'TEXT' })).toBe('k')
    expect(
      hasRequiredRule({ key: 'k', label: '', type: 'TEXT', rules: [{ type: 'required' }] }),
    ).toBe(true)
    expect(hasRequiredRule({ key: 'k', label: '', type: 'TEXT' })).toBe(false)
    expect(allowedRuleTypes('text')).toEqual(['minLength', 'maxLength', 'pattern'])
    expect(allowedRuleTypes('NUMBER')).toEqual(['min', 'max'])
    expect(allowedRuleTypes('DATE')).toEqual(['minDate', 'maxDate'])
    expect(allowedRuleTypes('MULTI_SELECT')).toEqual(['minItems', 'maxItems'])
    expect(allowedRuleTypes('ATTACHMENT')).toEqual(['maxFiles'])
    expect(allowedRuleTypes('SWITCH')).toEqual([])
    expect(isOptionType('select')).toBe(true)
    expect(isOptionType('TEXT')).toBe(false)
    expect(canIndexField('date_range')).toBe(true)
    expect(canIndexField('ATTACHMENT')).toBe(false)
  })

  it('treats only blank/empty values as empty', () => {
    expect(isEmptyValue(null)).toBe(true)
    expect(isEmptyValue(undefined)).toBe(true)
    expect(isEmptyValue('   ')).toBe(true)
    expect(isEmptyValue([])).toBe(true)
    expect(isEmptyValue({})).toBe(true)
    expect(isEmptyValue(0)).toBe(false)
    expect(isEmptyValue(false)).toBe(false)
    expect(isEmptyValue(['x'])).toBe(false)
  })

  it('evaluates the shared condition DSL with comparisons, arithmetic and logic', () => {
    const context = contextOfData({ age: 20, name: 'Alice', score: 3, ok: true })
    expect(evaluateFormExpression('$form.age >= 18', context)).toBe(true)
    expect(evaluateFormExpression('$form.score + 1 == 4', context)).toBe(true)
    expect(evaluateFormExpression('$form.name == "Alice" && $form.ok', context)).toBe(true)
    expect(evaluateFormExpression('$form.age < 18 && $form.name == "Bob"', context)).toBe(false)
    expect(evaluateFormExpression('$form.missing == null', context)).toBe(true)
    expect(evaluateFormExpression('1 + 2 * 3', context)).toBe(7)
    expect(() => evaluateFormExpression('   ', context)).toThrow('条件表达式不能为空')
    expect(() => evaluateFormExpression('a'.repeat(501), context)).toThrow('不能超过 500')
  })
})

describe('computeFieldStates linkage', () => {
  const schema: FormSchemaModel = {
    fields: [
      text('kind'),
      text('detail', { disabled: true, props: { dictType: '  demo_dict ' } }),
      {
        key: 'level',
        label: 'level',
        type: 'SELECT',
        props: { options: [{ label: 'A', value: 'a' }] },
        required: true,
      },
    ],
    linkage: [
      {
        when: '$form.kind == "vip"',
        target: 'detail',
        visible: false,
        disabled: false,
        required: true,
        options: [{ label: 'VIP', value: 'vip' }],
      },
      { when: 'bad((', target: 'level', visible: false },
      { when: '$form.kind == "vip"', target: 'missing', visible: false },
      { when: '', target: 'level', visible: false },
    ],
  }

  it('initialises defaults and applies matching linkage rules', () => {
    const states = computeFieldStates(schema, { kind: 'vip' })
    expect(states.kind).toMatchObject({ visible: true, required: false })
    expect(states.detail).toMatchObject({
      visible: false,
      disabled: false,
      required: true,
      dictType: 'demo_dict',
      optionsOverride: [{ label: 'VIP', value: 'vip' }],
    })
    expect(states.level.optionsOverride).toEqual([{ label: 'A', value: 'a' }])
    expect(states.level.required).toBe(true)
  })

  it('keeps non-matching / malformed linkage at defaults and handles empty schema', () => {
    const states = computeFieldStates(schema, { kind: 'normal' })
    expect(states.detail.visible).toBe(true)
    expect(states.detail.disabled).toBe(true)
    expect(states.level.visible).toBe(true)
    expect(computeFieldStates(null, {})).toEqual({})
    expect(computeFieldStates({ fields: [] }, {})).toEqual({})
  })
})

describe('validateForm', () => {
  it('applies defaults and normalises a valid multi-type form', () => {
    const schema: FormSchemaModel = {
      fields: [
        { key: 'note', label: '描述', type: 'DESCRIPTION' },
        text('name', { defaultValue: ' default ', rules: [{ type: 'minLength', value: 2 }] }),
        { key: 'age', label: 'Age', type: 'NUMBER', rules: [{ type: 'min', value: 18 }] },
        {
          key: 'birth',
          label: 'Birth',
          type: 'DATE',
          rules: [{ type: 'maxDate', value: '2030-01-01' }],
        },
        { key: 'range', label: 'Range', type: 'DATE_RANGE' },
        {
          key: 'city',
          label: 'City',
          type: 'SELECT',
          props: {
            options: [
              { label: 'A', value: 'a' },
              { label: 'B', value: 'b' },
            ],
          },
        },
        {
          key: 'tags',
          label: 'Tags',
          type: 'MULTI_SELECT',
          props: {
            options: [
              { label: 'X', value: 'x' },
              { label: 'Y', value: 'y' },
            ],
          },
          rules: [
            { type: 'minItems', value: 1 },
            { type: 'maxItems', value: 2 },
          ],
        },
        { key: 'agree', label: 'Agree', type: 'SWITCH' },
        {
          key: 'area',
          label: 'Area',
          type: 'CASCADER',
          props: {
            options: cascaderOptions([
              { label: 'ZJ', value: 'zj', children: [{ label: 'HZ', value: 'hz' }] },
              { label: 'SH', value: 'sh' },
            ]),
          },
        },
        {
          key: 'rows',
          label: 'Rows',
          type: 'SUBTABLE',
          props: {
            columns: [
              text('item', { required: true }),
              { key: 'qty', label: 'Qty', type: 'NUMBER' },
            ],
            maxRows: 2,
          },
        },
        {
          key: 'files',
          label: 'Files',
          type: 'ATTACHMENT',
          rules: [{ type: 'maxFiles', value: 2 }],
        },
        text('locked', { disabled: true }),
      ],
    }
    const result = validateForm(schema, {
      age: '20',
      birth: '1990-01-01',
      range: ['2024-01-01', '2024-01-31'],
      city: 'a',
      tags: ['x', 'x'],
      agree: true,
      area: ['zj', 'hz'],
      rows: [{ item: 'book', qty: 2 }],
      files: [{ fileId: 1, name: 'a.pdf' }],
      locked: 'keep',
    })
    expect(result.valid).toBe(true)
    expect(result.errors).toEqual([])
    expect(result.data).toMatchObject({
      name: ' default ',
      age: 20,
      city: 'a',
      tags: ['x'],
      agree: true,
      area: ['zj', 'hz'],
      rows: [{ item: 'book', qty: 2 }],
      files: [{ fileId: '1', name: 'a.pdf' }],
      locked: 'keep',
    })
    expect(result.data).not.toHaveProperty('note')
  })

  it('reports required, numeric, text and date rule failures', () => {
    const schema: FormSchemaModel = {
      fields: [
        text('req', { required: true }),
        text('short', { rules: [{ type: 'minLength', value: 3 }] }),
        text('long', { rules: [{ type: 'maxLength', value: 2, message: '太长了' }] }),
        text('code', { rules: [{ type: 'pattern', pattern: '^[A-Z]+$' }] }),
        {
          key: 'age',
          label: 'Age',
          type: 'NUMBER',
          rules: [
            { type: 'min', value: 1 },
            { type: 'max', value: 120 },
          ],
        },
        {
          key: 'birth',
          label: 'Birth',
          type: 'DATE',
          rules: [{ type: 'minDate', value: '2000-01-01' }],
        },
      ],
    }
    const result = validateForm(schema, {
      short: 'ab',
      long: 'abc',
      code: 'abc',
      age: 200,
      birth: '1999-12-31',
    })
    expect(result.valid).toBe(false)
    expect(result.errors).toEqual(
      expect.arrayContaining([
        'req不能为空',
        'short长度不能少于3个字符',
        '太长了',
        'code格式不正确',
        'Age不能大于120',
        'Birth不能早于2000-01-01',
      ]),
    )
    expect(result.fieldErrors.req).toBe('req不能为空')
    expect(result.message).toContain('表单校验失败：')
  })

  it('rejects type mismatches for every field family', () => {
    const schema: FormSchemaModel = {
      fields: [
        text('text'),
        { key: 'num', label: 'num', type: 'NUMBER' },
        { key: 'date', label: 'date', type: 'DATE' },
        { key: 'range', label: 'range', type: 'DATE_RANGE' },
        { key: 'sel', label: 'sel', type: 'SELECT' },
        { key: 'multi', label: 'multi', type: 'MULTI_SELECT' },
        { key: 'sw', label: 'sw', type: 'SWITCH' },
        { key: 'area', label: 'area', type: 'CASCADER' },
        { key: 'rows', label: 'rows', type: 'SUBTABLE' },
        { key: 'files', label: 'files', type: 'ATTACHMENT' },
        { key: 'weird', label: 'weird', type: 'UNKNOWN' },
      ],
    }
    const result = validateForm(schema, {
      text: 5,
      num: 'not-a-number',
      date: '2024-02-30',
      range: ['2024-02-01'],
      sel: 3,
      multi: 'x',
      sw: 'yes',
      area: 'zj',
      rows: 'x',
      files: 'x',
      weird: 'x',
    })
    expect(result.valid).toBe(false)
    expect(result.errors).toHaveLength(11)
    expect(result.fieldErrors.date).toBe('date必须是有效的日期（yyyy-MM-dd）')
    expect(result.fieldErrors.weird).toContain('不受支持')
  })

  it('validates options, dictionaries, arrays and cascader paths', () => {
    const schema: FormSchemaModel = {
      fields: [
        {
          key: 'city',
          label: 'city',
          type: 'SELECT',
          props: { options: [{ label: 'A', value: 'a' }] },
        },
        { key: 'dict', label: 'dict', type: 'RADIO', props: {} },
        {
          key: 'multi',
          label: 'multi',
          type: 'MULTI_SELECT',
          props: {
            options: [
              { label: 'X', value: 'x' },
              { label: 'Y', value: 'y' },
            ],
          },
        },
        {
          key: 'area',
          label: 'area',
          type: 'CASCADER',
          props: {
            options: cascaderOptions([
              { label: 'ZJ', value: 'zj', children: [{ label: 'HZ', value: 'hz' }] },
              { label: 'SH', value: 'sh' },
            ]),
          },
        },
        { key: 'range', label: 'range', type: 'DATE_RANGE' },
      ],
    }
    const result = validateForm(schema, {
      city: 'z',
      dict: 'nope',
      multi: ['x', 'z'],
      area: ['zj'],
      range: ['2024-02-02', '2024-02-01'],
    })
    expect(result.fieldErrors.city).toBe('city的值不在可选项内')
    expect(result.fieldErrors.dict).toBe('dict的值不在可选项内')
    expect(result.fieldErrors.multi).toBe('multi的值不在可选项内')
    expect(result.fieldErrors.area).toBe('area必须选择到最后一级')
    expect(result.fieldErrors.range).toBe('range的开始日期不能晚于结束日期')
  })

  it('uses loaded dictionaries and rejects empty dictionaries', () => {
    const schema: FormSchemaModel = {
      fields: [{ key: 'dict', label: 'dict', type: 'SELECT', props: { dictType: 'demo' } }],
    }
    expect(
      validateForm(schema, { dict: 'b' }, { dictOptions: () => [{ label: 'B', value: 'b' }] })
        .valid,
    ).toBe(true)
    expect(
      validateForm(schema, { dict: 'b' }, { dictOptions: () => [] }).fieldErrors.dict,
    ).toContain('字典 demo 没有可用选项')
    expect(validateForm(schema, { dict: 'b' }, { dictOptions: () => undefined }).valid).toBe(true)
  })

  it('validates subtables, attachments, cascader tails and max rows', () => {
    const schema: FormSchemaModel = {
      fields: [
        {
          key: 'rows',
          label: 'rows',
          type: 'SUBTABLE',
          props: { maxRows: 1, columns: [text('item', { required: true })] },
        },
        {
          key: 'files',
          label: 'files',
          type: 'ATTACHMENT',
          rules: [{ type: 'maxFiles', value: 1 }],
        },
        {
          key: 'area',
          label: 'area',
          type: 'CASCADER',
          props: {
            options: cascaderOptions([
              { label: 'ZJ', value: 'zj', children: [{ label: 'HZ', value: 'hz' }] },
              { label: 'SH', value: 'sh' },
            ]),
          },
        },
      ],
    }
    expect(validateForm(schema, { rows: [{}, {}] }).fieldErrors.rows).toBe('rows最多1行')
    expect(validateForm(schema, { rows: [{ item: '', item2: 1 }] }).fieldErrors.rows).toContain(
      'rows第1行item不能为空',
    )
    expect(
      validateForm(schema, { files: [{ fileId: 1, name: 'a' }, { fileId: 2 }] }).fieldErrors.files,
    ).toBe('files最多上传1个附件')
    expect(validateForm(schema, { files: [{ name: 'no id' }] }).fieldErrors.files).toContain(
      '缺少 fileId',
    )
    expect(validateForm(schema, { area: ['zj', 'nj'] }).fieldErrors.area).toBe(
      'area的值不在可选项内',
    )
    expect(validateForm(schema, { area: ['sh', 'x'] }).fieldErrors.area).toBe(
      'area的值不在可选项内',
    )
  })

  it('runs cross-field validators and honours disabled / linkage-hidden fields', () => {
    const schema: FormSchemaModel = {
      fields: [
        { key: 'start', label: 'Start', type: 'NUMBER' },
        { key: 'end', label: 'End', type: 'NUMBER' },
        text('hidden', { disabled: true }),
      ],
      validators: [
        { expression: '$form.end >= $form.start', message: '结束不能小于开始' },
        { expression: '$form.end > $form.start' },
        { expression: 'bad((' },
      ],
      linkage: [{ when: '$form.end == 100', target: 'hidden', disabled: false }],
    }
    const bad = validateForm(schema, { start: 5, end: 1 })
    expect(bad.valid).toBe(false)
    expect(bad.errors).toEqual(expect.arrayContaining(['结束不能小于开始', '表单跨字段校验失败']))
    const good = validateForm(schema, { start: 1, end: 10, hidden: 'kept' })
    expect(good.valid).toBe(true)
    expect(good.data).toEqual({ start: 1, end: 10, hidden: 'kept' })
  })

  it('handles null schema/data and labels option values', () => {
    expect(validateForm(null, null)).toEqual({
      valid: true,
      data: {},
      errors: [],
      fieldErrors: {},
      message: '',
    })
    const field: FormFieldSchema = {
      key: 'c',
      label: 'C',
      type: 'SELECT',
      props: { options: [{ label: 'One', value: '1' }] },
    }
    expect(optionLabel(field, '1')).toBe('One')
    expect(optionLabel(field, '2')).toBe('2')
    expect(optionLabel(field, 'x', [{ label: 'Override', value: 'x' }])).toBe('Override')
  })
})
