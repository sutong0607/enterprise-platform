<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type {
  FormDesignerModel,
  FormCascaderOption,
  FormFieldSchema,
  FormFieldType,
  FormLayoutGroup,
  FormLinkageSchema,
  FormOption,
  FormRule,
  FormValidatorSchema,
} from '../../../types/form'
import {
  allowedRuleTypes,
  canIndexField,
  cloneJson,
  fieldType,
  isOptionType,
} from '../../../utils/formSchema'

defineOptions({ name: 'FormDesigner' })

const props = withDefaults(
  defineProps<{
    modelValue: FormDesignerModel
    saving?: boolean
    formKeyLocked?: boolean
  }>(),
  { saving: false, formKeyLocked: false },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: FormDesignerModel): void
  (e: 'save', payload: FormDesignerModel): void
  (e: 'publish', payload: FormDesignerModel): void
}>()

const PALETTE: Array<{ type: FormFieldType; label: string }> = [
  { type: 'TEXT', label: '单行文本' },
  { type: 'TEXTAREA', label: '多行文本' },
  { type: 'NUMBER', label: '数字' },
  { type: 'DATE', label: '日期' },
  { type: 'DATE_RANGE', label: '日期区间' },
  { type: 'SELECT', label: '下拉（字典）' },
  { type: 'RADIO', label: '单选' },
  { type: 'MULTI_SELECT', label: '多选' },
  { type: 'SUBTABLE', label: '子表（明细）' },
  { type: 'ATTACHMENT', label: '附件' },
  { type: 'CASCADER', label: '级联' },
  { type: 'SWITCH', label: '开关' },
  { type: 'DESCRIPTION', label: '说明文本' },
]

const RULE_LABELS: Record<string, string> = {
  minLength: '最小长度',
  maxLength: '最大长度',
  pattern: '正则表达式',
  min: '最小值',
  max: '最大值',
  minItems: '最少选择项',
  maxItems: '最多选择项',
  minDate: '最早日期',
  maxDate: '最晚日期',
  maxFiles: '最多附件数',
}

const NUMERIC_RULES = new Set([
  'minLength',
  'maxLength',
  'min',
  'max',
  'minItems',
  'maxItems',
  'maxFiles',
])

const DEFAULT_RULE_VALUE: Record<string, number | string> = {
  minLength: 1,
  maxLength: 200,
  min: 0,
  max: 100,
  minItems: 1,
  maxItems: 10,
  minFiles: 3,
  maxFiles: 3,
  minDate: '',
  maxDate: '',
}

const state = reactive<FormDesignerModel>({
  formKey: props.modelValue?.formKey ?? '',
  formName: props.modelValue?.formName ?? '',
  remark: props.modelValue?.remark ?? '',
  schema: cloneJson(
    props.modelValue?.schema ?? {
      fields: [],
      validators: [],
      linkage: [],
      settings: {},
    },
  ),
  layout: cloneJson(
    props.modelValue?.layout ?? {
      columns: 2,
      groups: [],
      spans: {},
    },
  ),
})
if (!Array.isArray(state.schema.fields)) state.schema.fields = []
if (!Array.isArray(state.schema.validators)) state.schema.validators = []
if (!Array.isArray(state.schema.linkage)) state.schema.linkage = []
if (!state.layout || typeof state.layout !== 'object') state.layout = { columns: 2, groups: [] }
if (!Array.isArray(state.layout.groups)) state.layout.groups = []
if (!state.layout.spans || typeof state.layout.spans !== 'object') state.layout.spans = {}
if (!state.layout.columns) state.layout.columns = 2

watch(
  state,
  () => {
    emit('update:modelValue', cloneJson(state))
  },
  { deep: true },
)

// ------------------------------------------------------------------ selection / palette

const selectedIndex = ref<number | null>(null)
const selected = computed<FormFieldSchema | null>(() => {
  if (selectedIndex.value === null) return null
  return state.schema.fields[selectedIndex.value] ?? null
})

function ensureFieldShape(field: FormFieldSchema): void {
  if (!field.props || typeof field.props !== 'object') field.props = {}
  if (!Array.isArray(field.rules)) field.rules = []
}

let keyCounter = 1

function nextKey(): string {
  const keys = new Set(state.schema.fields.map((field) => field.key))
  let key = `field_${keyCounter}`
  while (keys.has(key)) {
    keyCounter += 1
    key = `field_${keyCounter}`
  }
  keyCounter += 1
  return key
}

function defaultOptions(): FormOption[] {
  return [
    { label: '选项1', value: '1' },
    { label: '选项2', value: '2' },
  ]
}

function makeField(type: FormFieldType, label: string): FormFieldSchema {
  const field: FormFieldSchema = {
    key: nextKey(),
    label,
    type,
    required: false,
    props: {},
    rules: [],
  }
  if (isOptionType(type)) field.props = { options: defaultOptions() }
  if (type === 'CASCADER') {
    const cascaderOptions: FormCascaderOption[] = [
      { label: '选项1', value: '1', children: [{ label: '子项1', value: '1-1' }] },
      { label: '选项2', value: '2' },
    ]
    field.props = {
      options: cascaderOptions,
    }
  }
  if (type === 'SUBTABLE') {
    field.props = {
      columns: [
        { key: 'item', label: '物品', type: 'TEXT', required: true, props: {}, rules: [] },
        { key: 'qty', label: '数量', type: 'NUMBER', props: {}, rules: [] },
      ],
      maxRows: 20,
    }
  }
  if (type === 'ATTACHMENT') {
    field.rules = [{ type: 'maxFiles', value: 3 }]
  }
  return field
}

function addField(type: string): void {
  const palette = PALETTE.find((item) => item.type === type)
  const field = makeField(type as FormFieldType, palette?.label ?? type)
  state.schema.fields.push(field)
  selectedIndex.value = state.schema.fields.length - 1
}

function selectField(index: number): void {
  const field = state.schema.fields[index]
  if (field) ensureFieldShape(field)
  selectedIndex.value = index
}

function removeFieldAt(index: number): void {
  const removed = state.schema.fields[index]
  if (!removed) return
  state.schema.fields.splice(index, 1)
  if (state.schema.linkage) {
    state.schema.linkage = state.schema.linkage.filter((rule) => rule.target !== removed.key)
  }
  if (state.schema.validators) {
    state.schema.validators = state.schema.validators.filter(
      (validator) => !(validator.fields ?? []).includes(removed.key),
    )
  }
  for (const group of state.layout.groups ?? []) {
    group.fields = group.fields.filter((key) => key !== removed.key)
  }
  if (state.layout.spans) delete state.layout.spans[removed.key]
  if (selectedIndex.value !== null) {
    if (selectedIndex.value === index) {
      selectedIndex.value = state.schema.fields.length
        ? Math.min(index, state.schema.fields.length - 1)
        : null
    } else if (selectedIndex.value > index) {
      selectedIndex.value -= 1
    }
  }
}

function removeSelected(): void {
  if (selectedIndex.value !== null) removeFieldAt(selectedIndex.value)
}

const draggingType = ref<string | null>(null)
const draggingIndex = ref<number | null>(null)

function onPaletteDragStart(type: string, event?: DragEvent): void {
  draggingType.value = type
  draggingIndex.value = null
  if (event?.dataTransfer) {
    event.dataTransfer.effectAllowed = 'copy'
    try {
      event.dataTransfer.setData('text/plain', type)
    } catch {
      // jsdom may not implement a full DataTransfer
    }
  }
}

function onFieldDragStart(index: number, event?: DragEvent): void {
  draggingIndex.value = index
  draggingType.value = null
  if (event?.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    try {
      event.dataTransfer.setData('text/plain', String(index))
    } catch {
      // ignore
    }
  }
}

function onCanvasDragOver(event: DragEvent): void {
  event.preventDefault()
}

function onCanvasDrop(): void {
  if (draggingType.value) addField(draggingType.value)
  draggingType.value = null
  draggingIndex.value = null
}

function onFieldDrop(targetIndex: number): void {
  if (draggingType.value) {
    addField(draggingType.value)
    draggingType.value = null
    draggingIndex.value = null
    return
  }
  const from = draggingIndex.value
  if (from === null || from === targetIndex) {
    draggingIndex.value = null
    return
  }
  const [moved] = state.schema.fields.splice(from, 1)
  if (moved) {
    const next = Math.max(0, Math.min(targetIndex, state.schema.fields.length))
    state.schema.fields.splice(next, 0, moved)
    selectedIndex.value = next
  }
  draggingIndex.value = null
}

// ------------------------------------------------------------------ property panel

const keyDraft = ref('')
const cascaderDraft = ref('')
const columnsDraft = ref('')
const newRuleType = ref('')

watch(
  selectedIndex,
  () => {
    const field = selected.value
    if (field) ensureFieldShape(field)
    keyDraft.value = field?.key ?? ''
    cascaderDraft.value =
      field && fieldType(field) === 'CASCADER'
        ? JSON.stringify(field.props?.options ?? [], null, 2)
        : ''
    columnsDraft.value =
      field && fieldType(field) === 'SUBTABLE'
        ? JSON.stringify(field.props?.columns ?? [], null, 2)
        : ''
    const types = field ? allowedRuleTypes(fieldType(field)) : []
    if (!types.includes(newRuleType.value)) newRuleType.value = types[0] ?? ''
  },
  { immediate: true },
)

function commitKey(): void {
  const field = selected.value
  if (!field) return
  const nextKey = keyDraft.value.trim()
  if (!/^[A-Za-z_][A-Za-z0-9_]{0,63}$/.test(nextKey)) {
    ElMessage.warning('字段标识需以字母或下划线开头，仅含字母/数字/下划线（1~64 位）')
    keyDraft.value = field.key
    return
  }
  if (nextKey !== field.key && state.schema.fields.some((item) => item.key === nextKey)) {
    ElMessage.warning('字段标识不能重复')
    keyDraft.value = field.key
    return
  }
  if (nextKey === field.key) return
  const oldKey = field.key
  field.key = nextKey
  for (const group of state.layout.groups ?? []) {
    group.fields = group.fields.map((key) => (key === oldKey ? nextKey : key))
  }
  if (state.layout.spans && state.layout.spans[oldKey] !== undefined) {
    state.layout.spans[nextKey] = state.layout.spans[oldKey] as number
    delete state.layout.spans[oldKey]
  }
  for (const rule of state.schema.linkage ?? []) {
    if (rule.target === oldKey) rule.target = nextKey
  }
  for (const validator of state.schema.validators ?? []) {
    if (validator.fields) {
      validator.fields = validator.fields.map((key) => (key === oldKey ? nextKey : key))
    }
  }
  keyDraft.value = nextKey
}

function onIndexedChange(value: boolean | string | number): void {
  const field = selected.value
  if (!field) return
  const enabled = value === true
  field.indexed = enabled
  if (enabled && ['TEXT', 'TEXTAREA'].includes(fieldType(field))) {
    const rules = (field.rules ??= [])
    if (!rules.some((rule) => rule.type === 'maxLength')) {
      rules.push({ type: 'maxLength', value: 200 })
    }
  }
  if (!enabled) delete field.indexed
}

const optionSource = computed<'static' | 'dict'>(() =>
  selected.value?.props?.dictType ? 'dict' : 'static',
)

function setOptionSource(value: string | number | boolean | undefined): void {
  const field = selected.value
  if (!field) return
  field.props ??= {}
  if (value === 'dict') {
    delete field.props.options
    if (!field.props.dictType) field.props.dictType = 'dict_type'
  } else {
    delete field.props.dictType
    if (!Array.isArray(field.props.options) || field.props.options.length === 0) {
      field.props.options = defaultOptions()
    }
  }
}

function addOption(): void {
  const field = selected.value
  if (!field) return
  field.props ??= {}
  if (!Array.isArray(field.props.options)) field.props.options = []
  field.props.options.push({ label: `选项${field.props.options.length + 1}`, value: '' })
}

function removeOption(index: number): void {
  selected.value?.props?.options?.splice(index, 1)
}

function applyCascaderDraft(): void {
  const field = selected.value
  if (!field) return
  try {
    const parsed: unknown = JSON.parse(cascaderDraft.value || '[]')
    if (!Array.isArray(parsed)) throw new Error('必须是数组')
    field.props ??= {}
    field.props.options = parsed
  } catch {
    ElMessage.warning('级联选项 JSON 不合法（应为树形数组）')
  }
}

function applyColumnsDraft(): void {
  const field = selected.value
  if (!field) return
  try {
    const parsed: unknown = JSON.parse(columnsDraft.value || '[]')
    if (!Array.isArray(parsed)) throw new Error('必须是数组')
    field.props ??= {}
    field.props.columns = parsed
  } catch {
    ElMessage.warning('子表列定义 JSON 不合法（应为字段数组）')
  }
}

// ------------------------------------------------------------------ rules

const ruleTypes = computed(() =>
  selected.value ? allowedRuleTypes(fieldType(selected.value)) : [],
)

function addRule(): void {
  const field = selected.value
  if (!field || !newRuleType.value) return
  const type = newRuleType.value
  const rule: FormRule = { type }
  if (type === 'pattern') rule.pattern = ''
  else if (NUMERIC_RULES.has(type)) rule.value = DEFAULT_RULE_VALUE[type] ?? 0
  else if (type === 'minDate' || type === 'maxDate') rule.value = ''
  ;(field.rules ??= []).push(rule)
}

function removeRule(index: number): void {
  selected.value?.rules?.splice(index, 1)
}

function ruleNumber(rule: FormRule): number | undefined {
  return typeof rule.value === 'number' ? rule.value : undefined
}

function setRuleNumber(rule: FormRule, value: number | null | undefined): void {
  rule.value = value ?? 0
}

function ruleString(rule: FormRule): string {
  return typeof rule.value === 'string' ? rule.value : ''
}

function setRuleString(rule: FormRule, value: string | null | undefined): void {
  rule.value = value ?? ''
}

function rulePattern(rule: FormRule): string {
  return typeof rule.pattern === 'string' ? rule.pattern : ''
}

function setRulePattern(rule: FormRule, value: string | null | undefined): void {
  rule.pattern = value ?? ''
}

function setRuleMessage(rule: FormRule, value: string | null | undefined): void {
  rule.message = value ?? ''
}

// ------------------------------------------------------------------ layout

function addGroup(): void {
  const group: FormLayoutGroup = {
    title: `分组${(state.layout.groups?.length ?? 0) + 1}`,
    columns: state.layout.columns ?? 2,
    fields: [],
  }
  state.layout.groups ??= []
  state.layout.groups.push(group)
}

function removeGroup(index: number): void {
  state.layout.groups?.splice(index, 1)
}

function setGroupColumns(group: FormLayoutGroup, value: unknown): void {
  group.columns = Number(value)
}

function setGroupFields(groupIndex: number, value: unknown): void {
  const keys = Array.isArray(value) ? (value as string[]) : []
  const groups = state.layout.groups ?? []
  groups.forEach((group, index) => {
    if (index !== groupIndex) group.fields = group.fields.filter((key) => !keys.includes(key))
  })
  const target = groups[groupIndex]
  if (target) target.fields = keys
}

// ------------------------------------------------------------------ linkage / validators

function addLinkage(): void {
  const keys = state.schema.fields.map((field) => field.key)
  if (!keys.length) return
  state.schema.linkage ??= []
  state.schema.linkage.push({
    when: `$form.${keys[0]} != null`,
    target: keys[1] ?? keys[0],
    visible: true,
  })
}

function removeLinkage(index: number): void {
  state.schema.linkage?.splice(index, 1)
}

function triState(value: boolean | undefined): string {
  return value === undefined ? '' : value ? 'true' : 'false'
}

function setTriState(
  rule: FormLinkageSchema,
  key: 'visible' | 'disabled' | 'required',
  raw: unknown,
): void {
  const value = String(raw ?? '')
  if (value === '') delete rule[key]
  else rule[key] = value === 'true'
}

function setWhen(rule: FormLinkageSchema, value: string | null | undefined): void {
  rule.when = value ?? ''
}

function setTarget(rule: FormLinkageSchema, value: unknown): void {
  rule.target = String(value ?? '')
}

function linkageOptionsText(rule: FormLinkageSchema): string {
  return Array.isArray(rule.options) ? JSON.stringify(rule.options) : ''
}

function setLinkageOptions(rule: FormLinkageSchema, text: string | null | undefined): void {
  const raw = String(text ?? '').trim()
  if (!raw) {
    delete rule.options
    return
  }
  try {
    const parsed: unknown = JSON.parse(raw)
    if (!Array.isArray(parsed)) throw new Error('选项覆盖必须是数组')
    rule.options = parsed as FormOption[]
  } catch {
    ElMessage.warning('覆盖选项 JSON 不合法（应为 [{label,value}] 数组）')
  }
}

function addValidator(): void {
  state.schema.validators ??= []
  state.schema.validators.push({ expression: '', message: '' })
}

function removeValidator(index: number): void {
  state.schema.validators?.splice(index, 1)
}

function setValidatorExpression(
  validator: FormValidatorSchema,
  value: string | null | undefined,
): void {
  validator.expression = value ?? ''
}

function setValidatorMessage(
  validator: FormValidatorSchema,
  value: string | null | undefined,
): void {
  validator.message = value ?? ''
}

// ------------------------------------------------------------------ preview / actions

const showJson = ref(false)

const jsonPreview = computed(() =>
  JSON.stringify({ schema: state.schema, layout: state.layout }, null, 2),
)

function getPayload(): FormDesignerModel {
  return cloneJson(state)
}

function handleSave(): void {
  emit('save', getPayload())
}

function handlePublish(): void {
  emit('publish', getPayload())
}

defineExpose({ addField, selectField, removeSelected, getPayload })
</script>

<template>
  <div class="form-designer" data-testid="form-designer">
    <div class="form-designer__meta">
      <el-input
        v-model="state.formKey"
        placeholder="表单标识 formKey（字母/数字/下划线/中划线）"
        :disabled="formKeyLocked"
        data-testid="designer-form-key"
      />
      <el-input v-model="state.formName" placeholder="表单名称" data-testid="designer-form-name" />
      <el-input v-model="state.remark" placeholder="备注" />
    </div>

    <div class="form-designer__toolbar">
      <span class="form-designer__hint">从左侧拖拽字段到画布，或点击字段快速添加</span>
      <div class="form-designer__actions">
        <el-button size="small" data-testid="designer-toggle-json" @click="showJson = !showJson">
          JSON 预览
        </el-button>
        <el-button
          type="primary"
          size="small"
          :loading="saving"
          data-testid="designer-save"
          @click="handleSave"
        >
          保存草稿
        </el-button>
        <el-button
          type="success"
          size="small"
          :loading="saving"
          data-testid="designer-publish"
          @click="handlePublish"
        >
          保存并发布
        </el-button>
      </div>
    </div>

    <div class="form-designer__body">
      <aside class="form-designer__palette">
        <div class="form-designer__panel-title">字段类型</div>
        <div
          v-for="item in PALETTE"
          :key="item.type"
          class="palette-item"
          draggable="true"
          :data-testid="`designer-palette-${item.type}`"
          @dragstart="onPaletteDragStart(item.type, $event)"
          @click="addField(item.type)"
        >
          {{ item.label }}
        </div>
      </aside>

      <div
        class="form-designer__canvas"
        data-testid="designer-canvas"
        @dragover.prevent="onCanvasDragOver"
        @drop.prevent="onCanvasDrop"
      >
        <div v-if="!state.schema.fields.length" class="form-designer__empty">
          拖拽字段到这里，或点击左侧字段类型
        </div>
        <div
          v-for="(field, index) in state.schema.fields"
          :key="field.key"
          class="canvas-field"
          :class="{ 'canvas-field--selected': selectedIndex === index }"
          draggable="true"
          :data-testid="`designer-field-${field.key}`"
          @click="selectField(index)"
          @dragstart="onFieldDragStart(index, $event)"
          @dragover.prevent
          @drop.stop.prevent="onFieldDrop(index)"
        >
          <div class="canvas-field__head">
            <strong>{{ field.label || field.key }}</strong>
            <el-tag size="small" effect="plain">{{ field.type }}</el-tag>
          </div>
          <div class="canvas-field__meta">
            <code>{{ field.key }}</code>
            <span v-if="field.required">必填</span>
            <span v-if="field.indexed">可索引</span>
          </div>
          <el-button link type="danger" size="small" @click.stop="removeFieldAt(index)">
            删除
          </el-button>
        </div>
      </div>

      <aside class="form-designer__panel" data-testid="designer-property-panel">
        <div class="form-designer__panel-title">属性面板</div>
        <template v-if="selected">
          <el-form label-position="top" size="small">
            <el-form-item label="字段标识（key）">
              <el-input v-model="keyDraft" data-testid="designer-key-input" @change="commitKey" />
            </el-form-item>
            <el-form-item label="字段名称">
              <el-input v-model="selected.label" data-testid="designer-label-input" />
            </el-form-item>
            <el-form-item label="字段类型">
              <el-tag effect="plain">{{ selected.type }}</el-tag>
            </el-form-item>
            <el-form-item label="占位提示">
              <el-input v-model="selected.props!.placeholder" placeholder="请输入…" />
            </el-form-item>
            <el-form-item label="说明文字">
              <el-input v-model="selected.props!.description" placeholder="展示在字段旁的说明" />
            </el-form-item>
            <el-form-item label="必填 / 可索引">
              <el-checkbox
                :model-value="selected.required === true"
                data-testid="designer-required"
                @update:model-value="
                  (value: boolean | string | number) => (selected!.required = value === true)
                "
              >
                必填
              </el-checkbox>
              <el-checkbox
                :model-value="selected.indexed === true"
                :disabled="!canIndexField(fieldType(selected))"
                data-testid="designer-indexed"
                @update:model-value="onIndexedChange"
              >
                可索引字段
              </el-checkbox>
            </el-form-item>

            <template v-if="isOptionType(fieldType(selected))">
              <el-form-item label="选项来源">
                <el-radio-group :model-value="optionSource" @update:model-value="setOptionSource">
                  <el-radio value="static">静态选项</el-radio>
                  <el-radio value="dict">字典</el-radio>
                </el-radio-group>
              </el-form-item>
              <el-form-item v-if="optionSource === 'dict'" label="字典 type">
                <el-input v-model="selected.props!.dictType" data-testid="designer-dict-type" />
              </el-form-item>
              <template v-else>
                <div
                  v-for="(option, optionIndex) in selected.props!.options"
                  :key="optionIndex"
                  class="option-row"
                >
                  <el-input v-model="option.label" placeholder="显示名" size="small" />
                  <el-input v-model="option.value" placeholder="值" size="small" />
                  <el-button link type="danger" @click="removeOption(optionIndex)">删除</el-button>
                </div>
                <el-button size="small" data-testid="designer-add-option" @click="addOption">
                  添加选项
                </el-button>
              </template>
            </template>

            <el-form-item v-if="fieldType(selected) === 'CASCADER'" label="级联选项（树形 JSON）">
              <el-input
                v-model="cascaderDraft"
                type="textarea"
                :rows="6"
                @change="applyCascaderDraft"
              />
            </el-form-item>
            <template v-if="fieldType(selected) === 'SUBTABLE'">
              <el-form-item label="子表列定义（JSON）">
                <el-input
                  v-model="columnsDraft"
                  type="textarea"
                  :rows="8"
                  @change="applyColumnsDraft"
                />
              </el-form-item>
              <el-form-item label="最多行数">
                <el-input-number v-model="selected.props!.maxRows" :min="1" :max="500" />
              </el-form-item>
            </template>
            <el-form-item v-if="fieldType(selected) === 'ATTACHMENT'" label="允许的类型">
              <el-input v-model="selected.props!.accept" placeholder="例如 .pdf,image/*" />
            </el-form-item>

            <el-form-item :label="`校验规则（${(selected.rules ?? []).length}）`">
              <div class="rule-list">
                <div
                  v-for="(rule, ruleIndex) in selected.rules ?? []"
                  :key="ruleIndex"
                  class="rule-row"
                >
                  <span class="rule-row__type">{{ RULE_LABELS[rule.type] ?? rule.type }}</span>
                  <el-input-number
                    v-if="NUMERIC_RULES.has(rule.type)"
                    :model-value="ruleNumber(rule)"
                    :min="0"
                    size="small"
                    controls-position="right"
                    @update:model-value="
                      (value: number | null | undefined) => setRuleNumber(rule, value)
                    "
                  />
                  <el-input
                    v-else-if="rule.type === 'pattern'"
                    :model-value="rulePattern(rule)"
                    placeholder="正则表达式"
                    size="small"
                    @update:model-value="
                      (value: string | null | undefined) => setRulePattern(rule, value)
                    "
                  />
                  <el-date-picker
                    v-else-if="rule.type === 'minDate' || rule.type === 'maxDate'"
                    type="date"
                    value-format="YYYY-MM-DD"
                    :model-value="ruleString(rule)"
                    size="small"
                    @update:model-value="
                      (value: string | null | undefined) => setRuleString(rule, value)
                    "
                  />
                  <el-input
                    :model-value="rule.message ?? ''"
                    placeholder="自定义提示（可选）"
                    size="small"
                    @update:model-value="
                      (value: string | null | undefined) => setRuleMessage(rule, value)
                    "
                  />
                  <el-button link type="danger" @click="removeRule(ruleIndex)">删除</el-button>
                </div>
                <div class="rule-add">
                  <el-select v-model="newRuleType" size="small" :disabled="!ruleTypes.length">
                    <el-option
                      v-for="type in ruleTypes"
                      :key="type"
                      :label="RULE_LABELS[type] ?? type"
                      :value="type"
                    />
                  </el-select>
                  <el-button
                    size="small"
                    :disabled="!newRuleType"
                    data-testid="designer-add-rule"
                    @click="addRule"
                  >
                    添加规则
                  </el-button>
                </div>
              </div>
            </el-form-item>
          </el-form>
        </template>
        <el-empty v-else description="选择画布中的字段后编辑属性" :image-size="50" />
      </aside>
    </div>

    <div class="form-designer__bottom">
      <section class="form-designer__layout">
        <div class="form-designer__panel-title">布局（layout_json）</div>
        <el-form label-position="top" size="small">
          <el-form-item label="栅格列数">
            <el-select v-model="state.layout.columns" data-testid="designer-layout-columns">
              <el-option v-for="n in [1, 2, 3, 4]" :key="n" :label="`${n} 列`" :value="n" />
            </el-select>
          </el-form-item>
          <div
            v-for="(group, groupIndex) in state.layout.groups ?? []"
            :key="groupIndex"
            class="layout-group"
          >
            <el-input v-model="group.title" placeholder="分组标题" size="small" />
            <el-select
              :model-value="group.columns ?? state.layout.columns ?? 2"
              size="small"
              style="width: 84px"
              @update:model-value="(value: unknown) => setGroupColumns(group, value)"
            >
              <el-option v-for="n in [1, 2, 3, 4]" :key="n" :label="`${n} 列`" :value="n" />
            </el-select>
            <el-select
              :model-value="group.fields"
              multiple
              collapse-tags
              size="small"
              placeholder="选择分组字段"
              style="flex: 1"
              @update:model-value="(value: unknown) => setGroupFields(groupIndex, value)"
            >
              <el-option
                v-for="field in state.schema.fields"
                :key="field.key"
                :label="`${field.label || field.key} (${field.key})`"
                :value="field.key"
              />
            </el-select>
            <el-button link type="danger" @click="removeGroup(groupIndex)">删除分组</el-button>
          </div>
          <el-button size="small" data-testid="designer-add-group" @click="addGroup">
            添加分组
          </el-button>
        </el-form>
      </section>

      <section class="form-designer__linkage">
        <div class="form-designer__panel-title">联动规则（linkage）</div>
        <div
          v-for="(rule, ruleIndex) in state.schema.linkage ?? []"
          :key="ruleIndex"
          class="linkage-row"
        >
          <el-input
            :model-value="rule.when"
            placeholder='条件表达式，如 $form.leaveType == "SICK"'
            size="small"
            data-testid="designer-linkage-when"
            @update:model-value="(value: string | null | undefined) => setWhen(rule, value)"
          />
          <el-select
            :model-value="rule.target"
            placeholder="目标字段"
            size="small"
            @update:model-value="(value: unknown) => setTarget(rule, value)"
          >
            <el-option
              v-for="field in state.schema.fields"
              :key="field.key"
              :label="`${field.label || field.key} (${field.key})`"
              :value="field.key"
            />
          </el-select>
          <el-select
            :model-value="triState(rule.visible)"
            size="small"
            @update:model-value="(value: unknown) => setTriState(rule, 'visible', value)"
          >
            <el-option label="显隐不改变" value="" />
            <el-option label="显示" value="true" />
            <el-option label="隐藏" value="false" />
          </el-select>
          <el-select
            :model-value="triState(rule.disabled)"
            size="small"
            @update:model-value="(value: unknown) => setTriState(rule, 'disabled', value)"
          >
            <el-option label="禁用不改变" value="" />
            <el-option label="启用" value="false" />
            <el-option label="禁用" value="true" />
          </el-select>
          <el-select
            :model-value="triState(rule.required)"
            size="small"
            @update:model-value="(value: unknown) => setTriState(rule, 'required', value)"
          >
            <el-option label="必填不改变" value="" />
            <el-option label="必填" value="true" />
            <el-option label="非必填" value="false" />
          </el-select>
          <el-input
            :model-value="linkageOptionsText(rule)"
            placeholder="覆盖选项 JSON（可选）"
            size="small"
            @change="(value: string) => setLinkageOptions(rule, value)"
          />
          <el-button link type="danger" @click="removeLinkage(ruleIndex)">删除</el-button>
        </div>
        <el-button
          size="small"
          :disabled="!state.schema.fields.length"
          data-testid="designer-add-linkage"
          @click="addLinkage"
        >
          添加联动规则
        </el-button>
      </section>
    </div>

    <section class="form-designer__validators">
      <div class="form-designer__panel-title">跨字段校验（validators）</div>
      <div
        v-for="(validator, validatorIndex) in state.schema.validators ?? []"
        :key="validatorIndex"
        class="validator-row"
      >
        <el-input
          :model-value="validator.expression"
          placeholder="表达式，如 $form.endDate > $form.startDate"
          size="small"
          data-testid="designer-validator-expression"
          @update:model-value="
            (value: string | null | undefined) => setValidatorExpression(validator, value)
          "
        />
        <el-input
          :model-value="validator.message ?? ''"
          placeholder="校验失败提示"
          size="small"
          @update:model-value="
            (value: string | null | undefined) => setValidatorMessage(validator, value)
          "
        />
        <el-button link type="danger" @click="removeValidator(validatorIndex)">删除</el-button>
      </div>
      <el-button size="small" data-testid="designer-add-validator" @click="addValidator">
        添加跨字段校验
      </el-button>
    </section>

    <div v-if="showJson" class="form-designer__json">
      <el-input
        type="textarea"
        :rows="14"
        readonly
        :model-value="jsonPreview"
        data-testid="designer-json-preview"
      />
    </div>
  </div>
</template>

<style scoped>
.form-designer {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.form-designer__meta {
  display: grid;
  grid-template-columns: 1fr 1fr 1.4fr;
  gap: 8px;
}

.form-designer__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.form-designer__hint {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.form-designer__actions {
  display: flex;
  gap: 8px;
}

.form-designer__body {
  display: grid;
  grid-template-columns: 150px minmax(0, 1fr) 360px;
  gap: 10px;
  min-height: 360px;
}

.form-designer__palette,
.form-designer__canvas,
.form-designer__panel {
  border: 1px solid var(--el-border-color-lighter, #e5e7eb);
  border-radius: 6px;
  padding: 8px;
  background: var(--app-surface, #fff);
}

.form-designer__palette {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.palette-item {
  padding: 5px 8px;
  border: 1px dashed var(--el-border-color, #cbd5e1);
  border-radius: 4px;
  font-size: 12px;
  cursor: grab;
  user-select: none;
}

.palette-item:hover {
  border-color: var(--el-color-primary, #409eff);
  color: var(--el-color-primary, #409eff);
}

.form-designer__canvas {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 520px;
  overflow: auto;
}

.form-designer__empty {
  padding: 40px 10px;
  color: var(--app-text-muted, #94a3b8);
  font-size: 13px;
  text-align: center;
  border: 1px dashed var(--el-border-color, #cbd5e1);
  border-radius: 4px;
}

.canvas-field {
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter, #e5e7eb);
  border-radius: 5px;
  cursor: pointer;
}

.canvas-field--selected {
  border-color: var(--el-color-primary, #409eff);
  box-shadow: 0 0 0 1px var(--el-color-primary, #409eff);
}

.canvas-field__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.canvas-field__meta {
  display: flex;
  gap: 8px;
  margin-top: 4px;
  color: var(--app-text-muted, #64748b);
  font-size: 11px;
}

.form-designer__panel {
  max-height: 520px;
  overflow: auto;
}

.form-designer__panel-title {
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 600;
}

.form-designer__panel :deep(.el-form-item) {
  margin-bottom: 8px;
}

.option-row,
.rule-row,
.validator-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
  width: 100%;
}

.option-row :deep(.el-input),
.validator-row :deep(.el-input) {
  flex: 1;
  min-width: 90px;
}

.rule-row__type {
  width: 66px;
  font-size: 11px;
  color: var(--app-text-muted, #64748b);
}

.rule-add {
  display: flex;
  gap: 6px;
  width: 100%;
}

.form-designer__bottom {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.form-designer__layout,
.form-designer__linkage,
.form-designer__validators {
  border: 1px solid var(--el-border-color-lighter, #e5e7eb);
  border-radius: 6px;
  padding: 8px;
}

.layout-group,
.linkage-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
}

.layout-group :deep(.el-input) {
  flex: 1;
  min-width: 100px;
}

.form-designer__validators {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.form-designer__json :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}
</style>
