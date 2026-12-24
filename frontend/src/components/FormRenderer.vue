<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import FormFieldControl from './FormFieldControl.vue'
import { getDownloadUrl } from '../api/files'
import { useDictStore } from '../stores/dict'
import type {
  FormCascaderOption,
  FormFieldSchema,
  FormLayoutModel,
  FormOption,
  FormSchemaModel,
} from '../types/form'
import type { FormFieldState, FormValidationResult } from '../utils/formSchema'
import {
  cloneJson,
  computeFieldStates,
  fieldLabel,
  fieldType,
  validateForm,
} from '../utils/formSchema'

defineOptions({ name: 'FormRenderer' })

const props = withDefaults(
  defineProps<{
    schema?: FormSchemaModel | null
    layout?: FormLayoutModel | null
    readonly?: boolean
    disabled?: boolean
  }>(),
  { schema: null, layout: null, readonly: false, disabled: false },
)

const model = defineModel<Record<string, unknown>>({ default: () => ({}) })
const dict = useDictStore()
const errors = ref<Record<string, string>>({})
const summary = ref('')

const data = computed<Record<string, unknown>>(() => model.value ?? {})
const states = computed<Record<string, FormFieldState>>(() =>
  computeFieldStates(props.schema, data.value),
)

function clampColumns(value: unknown, fallback = 2): number {
  const n = Number(value)
  return Number.isFinite(n) && n >= 1 && n <= 4 ? Math.floor(n) : fallback
}

const schemaFields = computed<FormFieldSchema[]>(() => props.schema?.fields ?? [])

const visibleFields = computed(() =>
  schemaFields.value.filter((field) => states.value[field.key]?.visible !== false),
)

interface RenderGroup {
  title: string
  columns: number
  fields: FormFieldSchema[]
}

const groups = computed<RenderGroup[]>(() => {
  const cols = clampColumns(props.layout?.columns)
  const layoutGroups = props.layout?.groups ?? []
  if (layoutGroups.length) {
    const grouped = new Set<string>()
    const out: RenderGroup[] = []
    for (const group of layoutGroups) {
      const fields = (group.fields ?? [])
        .map((key) => schemaFields.value.find((field) => field.key === key))
        .filter(
          (field): field is FormFieldSchema =>
            !!field && states.value[field.key]?.visible !== false,
        )
      for (const field of fields) grouped.add(field.key)
      if (fields.length) {
        out.push({
          title: group.title ?? '',
          columns: clampColumns(group.columns, cols),
          fields,
        })
      }
    }
    const rest = visibleFields.value.filter((field) => !grouped.has(field.key))
    if (rest.length) out.push({ title: '', columns: cols, fields: rest })
    return out
  }
  return [{ title: '', columns: cols, fields: visibleFields.value }]
})

function spanFor(field: FormFieldSchema, columns: number): number {
  const raw = Number(props.layout?.spans?.[field.key] ?? 1)
  const span = Number.isFinite(raw) ? Math.floor(raw) : 1
  return Math.max(1, Math.min(span, columns))
}

function dictOptions(dictType: string): FormOption[] | undefined {
  const raw = (dict.options as Record<string, Array<{ dictLabel: string; dictValue: string }>>)[
    dictType
  ]
  if (!raw) return undefined
  return raw.map((item) => ({ label: item.dictLabel, value: String(item.dictValue) }))
}

function loadDicts(): void {
  const types = new Set<string>()
  const collect = (fields: FormFieldSchema[]): void => {
    for (const field of fields) {
      const dictType = field.props?.dictType
      if (typeof dictType === 'string' && dictType.trim()) types.add(dictType.trim())
      if (Array.isArray(field.props?.columns)) collect(field.props.columns)
    }
  }
  collect(schemaFields.value)
  for (const type of types) void dict.load(type)
}

function applyDefaults(): void {
  if (props.readonly || !props.schema) return
  const current = { ...(model.value ?? {}) }
  let changed = false
  for (const field of schemaFields.value) {
    if (
      (current[field.key] === undefined || current[field.key] === null) &&
      field.defaultValue !== undefined
    ) {
      current[field.key] = cloneJson(field.defaultValue)
      changed = true
    }
  }
  if (changed) model.value = current
}

watch(
  () => props.schema,
  () => {
    applyDefaults()
    loadDicts()
  },
  { immediate: true },
)

// Values of fields hidden by linkage are removed from the emitted v-model (keeps frontend and
// backend normalization identical: hidden fields are dropped and not validated).
watch(
  states,
  (next) => {
    if (props.readonly) return
    const current = { ...(model.value ?? {}) }
    let changed = false
    for (const field of schemaFields.value) {
      if (next[field.key]?.visible === false && current[field.key] !== undefined) {
        delete current[field.key]
        changed = true
      }
    }
    if (changed) model.value = current
    if (Object.keys(errors.value).length) {
      const remaining: Record<string, string> = {}
      for (const [key, message] of Object.entries(errors.value)) {
        if (next[key]?.visible !== false) remaining[key] = message
      }
      if (Object.keys(remaining).length !== Object.keys(errors.value).length) {
        errors.value = remaining
      }
    }
  },
  { immediate: true },
)

function setField(key: string, value: unknown): void {
  const next = { ...(model.value ?? {}) }
  if (value === undefined) delete next[key]
  else next[key] = value
  model.value = next
  if (errors.value[key]) {
    const remaining = { ...errors.value }
    delete remaining[key]
    errors.value = remaining
    if (Object.keys(remaining).length === 0) summary.value = ''
  }
}

function rowsOf(value: unknown): Array<Record<string, unknown>> {
  if (!Array.isArray(value)) return []
  return value.filter((item): item is Record<string, unknown> => !!item && typeof item === 'object')
}

function columnsOf(field: FormFieldSchema): FormFieldSchema[] {
  return field.props?.columns ?? []
}

function rowLimitReached(field: FormFieldSchema): boolean {
  const maxRows = typeof field.props?.maxRows === 'number' ? field.props.maxRows : 500
  return rowsOf(data.value[field.key]).length >= maxRows
}

function addRow(key: string): void {
  const next = [...rowsOf(data.value[key]), {}]
  setField(key, next)
}

function removeRow(key: string, index: number): void {
  const next = rowsOf(data.value[key]).filter((_, i) => i !== index)
  setField(key, next)
}

function setSubCell(key: string, rowIndex: number, columnKey: string, value: unknown): void {
  const rows = rowsOf(data.value[key]).map((row) => ({ ...row }))
  const target = rows[rowIndex]
  if (!target) return
  target[columnKey] = value
  setField(key, rows)
}

function choiceOptions(field: FormFieldSchema, state?: FormFieldState): FormOption[] {
  if (Array.isArray(state?.optionsOverride)) return state.optionsOverride
  if (Array.isArray(field.props?.options)) return field.props.options
  if (state?.dictType || field.props?.dictType) {
    return dictOptions(state?.dictType ?? field.props?.dictType ?? '') ?? []
  }
  return []
}

function formatValue(
  field: FormFieldSchema,
  state: FormFieldState | undefined,
  value: unknown,
): string {
  if (value === undefined || value === null || value === '') return '—'
  const type = fieldType(field)
  if (type === 'SWITCH') return value === true ? '是' : '否'
  if (type === 'DATE_RANGE' && Array.isArray(value)) return value.join(' ~ ')
  if (type === 'MULTI_SELECT' && Array.isArray(value)) {
    const options = choiceOptions(field, state)
    return value
      .map((item) => options.find((option) => option.value === item)?.label ?? String(item))
      .join('、')
  }
  if (type === 'SELECT' || type === 'RADIO') {
    const options = choiceOptions(field, state)
    return options.find((option) => option.value === value)?.label ?? String(value)
  }
  if (type === 'CASCADER' && Array.isArray(value)) return cascadePathLabel(field, value as string[])
  if (type === 'ATTACHMENT' && Array.isArray(value)) {
    return value
      .map((item) =>
        item && typeof item === 'object'
          ? String(
              (item as Record<string, unknown>).name ??
                (item as Record<string, unknown>).fileId ??
                '',
            )
          : '',
      )
      .filter(Boolean)
      .join('、')
  }
  if (typeof value === 'boolean') return value ? '是' : '否'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}

function cascadePathLabel(field: FormFieldSchema, path: string[]): string {
  const labels: string[] = []
  let current: FormCascaderOption[] = (field.props?.options ?? []) as FormCascaderOption[]
  for (const part of path) {
    const matched = current.find((node) => node.value === part)
    if (!matched) {
      labels.push(part)
      break
    }
    labels.push(matched.label)
    current = matched.children ?? []
  }
  return labels.join(' / ')
}

function readonlyText(field: FormFieldSchema): string {
  return formatValue(field, states.value[field.key], data.value[field.key])
}

function attachmentFiles(value: unknown): Array<{ fileId: string; name?: string }> {
  if (!Array.isArray(value)) return []
  return value
    .filter((item): item is Record<string, unknown> => !!item && typeof item === 'object')
    .map((item) => ({
      fileId: String(item.fileId ?? ''),
      name: typeof item.name === 'string' ? item.name : undefined,
    }))
    .filter((item) => item.fileId)
}

async function openAttachment(file: { fileId: string }): Promise<void> {
  try {
    const result = await getDownloadUrl(file.fileId)
    if (result?.url) window.open(result.url, '_blank', 'noopener')
  } catch {
    // The http layer already shows the error toast.
  }
}

function validate(): FormValidationResult {
  const result = validateForm(props.schema, model.value ?? {}, {
    dictOptions,
  })
  errors.value = { ...result.fieldErrors }
  summary.value = result.message
  return result
}

function resetValidation(): void {
  errors.value = {}
  summary.value = ''
}

function getData(): Record<string, unknown> {
  return { ...(model.value ?? {}) }
}

defineExpose({ validate, resetValidation, getData })
</script>

<template>
  <div v-if="schema" class="form-renderer" data-testid="form-renderer">
    <el-alert
      v-if="summary"
      :title="summary"
      type="error"
      :closable="false"
      show-icon
      class="form-renderer__summary"
      data-testid="form-renderer-summary"
    />
    <section
      v-for="(group, groupIndex) in groups"
      :key="groupIndex"
      class="form-renderer__group"
      :data-testid="`form-group-${groupIndex}`"
    >
      <h4 v-if="group.title" class="form-renderer__group-title">{{ group.title }}</h4>
      <div
        class="form-renderer__grid"
        :style="{ gridTemplateColumns: `repeat(${group.columns}, minmax(0, 1fr))` }"
      >
        <div
          v-for="field in group.fields"
          :key="field.key"
          class="form-renderer__item"
          :style="{ gridColumn: `span ${spanFor(field, group.columns)}` }"
          :data-testid="`form-field-${field.key}`"
        >
          <template v-if="fieldType(field) === 'DESCRIPTION'">
            <div class="form-renderer__description">
              {{ field.props?.description || field.label }}
            </div>
          </template>
          <template v-else>
            <el-form-item
              :label="fieldLabel(field)"
              :required="states[field.key]?.required === true"
              :error="errors[field.key]"
            >
              <template v-if="readonly">
                <el-table
                  v-if="fieldType(field) === 'SUBTABLE'"
                  :data="rowsOf(data[field.key])"
                  size="small"
                  border
                  data-testid="form-readonly-subtable"
                >
                  <el-table-column
                    v-for="column in columnsOf(field)"
                    :key="column.key"
                    :label="fieldLabel(column)"
                    min-width="110"
                  >
                    <template #default="{ row }">{{
                      formatValue(column, undefined, row[column.key])
                    }}</template>
                  </el-table-column>
                </el-table>
                <div
                  v-else-if="fieldType(field) === 'ATTACHMENT'"
                  class="form-renderer__readonly form-renderer__attachments"
                >
                  <template v-if="attachmentFiles(data[field.key]).length">
                    <el-link
                      v-for="file in attachmentFiles(data[field.key])"
                      :key="file.fileId + '-' + (file.name ?? '')"
                      type="primary"
                      :underline="false"
                      @click="openAttachment(file)"
                    >
                      {{ file.name || file.fileId }}
                    </el-link>
                  </template>
                  <span v-else>—</span>
                </div>
                <span
                  v-else
                  class="form-renderer__readonly"
                  :data-testid="`form-readonly-${field.key}`"
                  >{{ readonlyText(field) }}</span
                >
              </template>
              <template v-else-if="fieldType(field) === 'SUBTABLE'">
                <div class="form-renderer__subtable">
                  <el-table :data="rowsOf(data[field.key])" size="small" border>
                    <el-table-column
                      v-for="column in columnsOf(field)"
                      :key="column.key"
                      :label="fieldLabel(column)"
                      min-width="120"
                    >
                      <template #default="{ row, $index }">
                        <FormFieldControl
                          :field="column"
                          :model-value="row[column.key]"
                          :disabled="disabled || states[field.key]?.disabled === true"
                          @update:model-value="
                            (value: unknown) => setSubCell(field.key, $index, column.key, value)
                          "
                        />
                      </template>
                    </el-table-column>
                    <el-table-column label="操作" width="86">
                      <template #default="{ $index }">
                        <el-button
                          link
                          type="danger"
                          :disabled="disabled || states[field.key]?.disabled === true"
                          @click="removeRow(field.key, $index)"
                        >
                          删除
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                  <el-button
                    size="small"
                    :disabled="
                      disabled || states[field.key]?.disabled === true || rowLimitReached(field)
                    "
                    data-testid="form-subtable-add"
                    @click="addRow(field.key)"
                  >
                    添加行
                  </el-button>
                </div>
              </template>
              <template v-else>
                <FormFieldControl
                  :field="field"
                  :model-value="data[field.key]"
                  :disabled="disabled || states[field.key]?.disabled === true"
                  :state="states[field.key]"
                  @update:model-value="(value: unknown) => setField(field.key, value)"
                />
              </template>
            </el-form-item>
          </template>
        </div>
      </div>
    </section>
  </div>
  <div v-else class="form-renderer form-renderer--empty" data-testid="form-renderer-empty">
    <el-empty description="表单未定义字段" :image-size="60" />
  </div>
</template>

<style scoped>
.form-renderer {
  display: flex;
  flex-direction: column;
  gap: 12px;
  width: 100%;
}

.form-renderer__summary {
  margin-bottom: 4px;
}

.form-renderer__group {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.form-renderer__group-title {
  margin: 4px 0 0;
  padding-left: 8px;
  border-left: 3px solid var(--el-color-primary, #409eff);
  font-size: 14px;
  font-weight: 600;
}

.form-renderer__grid {
  display: grid;
  gap: 4px 16px;
  width: 100%;
}

.form-renderer__item {
  min-width: 0;
}

.form-renderer__item :deep(.el-form-item) {
  margin-bottom: 14px;
}

.form-renderer__item :deep(.el-form-item__label) {
  color: var(--app-text-muted, #475569);
}

.form-renderer__readonly {
  display: block;
  min-height: 22px;
  padding: 2px 0;
  color: var(--app-text, #1f2937);
  line-height: 1.6;
  word-break: break-word;
}

.form-renderer__attachments {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.form-renderer__description {
  padding: 2px 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.form-renderer__subtable {
  width: 100%;
}

.form-renderer__subtable :deep(.el-button + .el-button) {
  margin-left: 0;
}
</style>
