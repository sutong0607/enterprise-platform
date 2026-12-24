<script setup lang="ts">
import { computed, watch } from 'vue'
import DictSelect from './DictSelect.vue'
import FileUpload from './FileUpload.vue'
import { useDictStore } from '../stores/dict'
import type { FormCascaderOption, FormFieldSchema, FormOption } from '../types/form'
import type { FileView } from '../types/ops'
import type { FormFieldState } from '../utils/formSchema'
import { fieldLabel, fieldType } from '../utils/formSchema'

defineOptions({ name: 'FormFieldControl' })

const props = withDefaults(
  defineProps<{
    field: FormFieldSchema
    modelValue?: unknown
    disabled?: boolean
    state?: FormFieldState | null
  }>(),
  { modelValue: undefined, disabled: false, state: null },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: unknown): void
}>()

const dict = useDictStore()
const type = computed(() => fieldType(props.field))
const isDisabled = computed(() => props.disabled || props.state?.disabled === true)
const dictType = computed(() => props.state?.dictType ?? props.field.props?.dictType ?? '')
const placeholder = computed(
  () => props.field.props?.placeholder ?? `请输入${fieldLabel(props.field)}`,
)

const staticOrOverrideOptions = computed<FormOption[] | null>(() => {
  if (Array.isArray(props.state?.optionsOverride)) return props.state.optionsOverride
  if (Array.isArray(props.field.props?.options)) return props.field.props.options
  return null
})

const optionsList = computed<FormOption[]>(() => {
  if (staticOrOverrideOptions.value) return staticOrOverrideOptions.value
  if (dictType.value) {
    return dict.optionsFor(dictType.value).map((item) => ({
      label: item.dictLabel,
      value: String(item.dictValue),
    }))
  }
  return []
})

const cascaderOptions = computed(
  () => (props.field.props?.options ?? []) as unknown as FormCascaderOption[],
)

watch(
  dictType,
  (next) => {
    if (next) void dict.load(next)
  },
  { immediate: true },
)

const textValue = computed(() =>
  props.modelValue === undefined || props.modelValue === null ? '' : String(props.modelValue),
)
const numberValue = computed(() =>
  typeof props.modelValue === 'number' && Number.isFinite(props.modelValue)
    ? props.modelValue
    : undefined,
)
const dateValue = computed(() => (typeof props.modelValue === 'string' ? props.modelValue : ''))
const dateRangeValue = computed(() =>
  Array.isArray(props.modelValue) && props.modelValue.length === 2
    ? (props.modelValue as string[])
    : [],
)
const selectValue = computed(() =>
  typeof props.modelValue === 'string' || typeof props.modelValue === 'number'
    ? props.modelValue
    : '',
)
const multiValue = computed(() =>
  Array.isArray(props.modelValue) ? (props.modelValue as string[]) : [],
)
const switchValue = computed(() => props.modelValue === true)
const cascaderValue = computed(() =>
  Array.isArray(props.modelValue) ? (props.modelValue as string[]) : [],
)
const maxLengthValue = computed(() => {
  const rule = (props.field.rules ?? []).find((item) => item.type === 'maxLength')
  return typeof rule?.value === 'number' ? rule.value : undefined
})

interface AttachmentValue {
  fileId: string
  name?: string
}

const files = computed<AttachmentValue[]>(() => {
  if (!Array.isArray(props.modelValue)) return []
  return props.modelValue
    .filter((item): item is Record<string, unknown> => !!item && typeof item === 'object')
    .map((item) => ({
      fileId: String(item.fileId ?? ''),
      name: typeof item.name === 'string' ? item.name : undefined,
    }))
    .filter((item) => item.fileId)
})

const maxFiles = computed(() => {
  const rule = (props.field.rules ?? []).find((item) => item.type === 'maxFiles')
  return typeof rule?.value === 'number' ? rule.value : 50
})
const maxReached = computed(() => files.value.length >= maxFiles.value)

function update(value: unknown): void {
  emit('update:modelValue', value)
}

function onAttachmentUploaded(file: FileView): void {
  if (isDisabled.value || maxReached.value) return
  const next: AttachmentValue[] = [
    ...files.value,
    { fileId: String(file.id), name: file.originalName || file.fileName },
  ]
  update(next)
}

function removeAttachment(index: number): void {
  const next = files.value.filter((_, i) => i !== index)
  update(next)
}
</script>

<template>
  <div class="form-control" :data-field-type="type">
    <el-input
      v-if="type === 'TEXT'"
      :model-value="textValue"
      :placeholder="placeholder"
      :disabled="isDisabled"
      :maxlength="maxLengthValue"
      clearable
      @update:model-value="update"
    />
    <el-input
      v-else-if="type === 'TEXTAREA'"
      type="textarea"
      :rows="3"
      :model-value="textValue"
      :placeholder="placeholder"
      :disabled="isDisabled"
      @update:model-value="update"
    />
    <el-input-number
      v-else-if="type === 'NUMBER'"
      :model-value="numberValue"
      :disabled="isDisabled"
      :placeholder="placeholder"
      controls-position="right"
      style="width: 100%"
      @update:model-value="update"
    />
    <el-date-picker
      v-else-if="type === 'DATE'"
      type="date"
      value-format="YYYY-MM-DD"
      :model-value="dateValue"
      :placeholder="placeholder"
      :disabled="isDisabled"
      style="width: 100%"
      @update:model-value="update"
    />
    <el-date-picker
      v-else-if="type === 'DATE_RANGE'"
      type="daterange"
      value-format="YYYY-MM-DD"
      range-separator="至"
      start-placeholder="开始日期"
      end-placeholder="结束日期"
      :model-value="dateRangeValue"
      :disabled="isDisabled"
      style="width: 100%"
      @update:model-value="update"
    />
    <DictSelect
      v-else-if="type === 'SELECT' && dictType"
      :dict-type="dictType"
      :model-value="selectValue"
      :disabled="isDisabled"
      :placeholder="placeholder"
      clearable
      filterable
      @update:model-value="update"
    />
    <el-select
      v-else-if="type === 'SELECT'"
      :model-value="selectValue"
      :placeholder="placeholder"
      :disabled="isDisabled"
      clearable
      filterable
      style="width: 100%"
      @update:model-value="update"
    >
      <el-option
        v-for="option in optionsList"
        :key="option.value"
        :label="option.label"
        :value="option.value"
      />
    </el-select>
    <el-radio-group
      v-else-if="type === 'RADIO'"
      :model-value="selectValue"
      :disabled="isDisabled"
      @update:model-value="update"
    >
      <el-radio v-for="option in optionsList" :key="option.value" :value="option.value">
        {{ option.label }}
      </el-radio>
    </el-radio-group>
    <el-select
      v-else-if="type === 'MULTI_SELECT'"
      :model-value="multiValue"
      multiple
      collapse-tags
      collapse-tags-tooltip
      :placeholder="placeholder"
      :disabled="isDisabled"
      clearable
      style="width: 100%"
      @update:model-value="update"
    >
      <el-option
        v-for="option in optionsList"
        :key="option.value"
        :label="option.label"
        :value="option.value"
      />
    </el-select>
    <el-cascader
      v-else-if="type === 'CASCADER'"
      :model-value="cascaderValue"
      :options="cascaderOptions"
      :placeholder="placeholder"
      :disabled="isDisabled"
      clearable
      style="width: 100%"
      @update:model-value="update"
    />
    <el-switch
      v-else-if="type === 'SWITCH'"
      :model-value="switchValue"
      :disabled="isDisabled"
      @update:model-value="update"
    />
    <div v-else-if="type === 'ATTACHMENT'" class="form-control__attachments">
      <div
        v-for="(file, index) in files"
        :key="file.fileId + '-' + index"
        class="form-control__file"
      >
        <span>{{ file.name || file.fileId }}</span>
        <el-button
          v-if="!isDisabled"
          link
          type="danger"
          :data-testid="`form-attachment-remove-${field.key}-${index}`"
          @click="removeAttachment(index)"
        >
          移除
        </el-button>
      </div>
      <FileUpload
        v-if="!isDisabled && !maxReached"
        :accept="field.props?.accept ?? ''"
        :disabled="isDisabled || maxReached"
        :hint="`最多 ${maxFiles} 个附件`"
        :data-testid="`form-attachment-upload-${field.key}`"
        @uploaded="onAttachmentUploaded"
      />
      <span v-else-if="isDisabled" class="form-control__muted"> 附件 {{ files.length }} 个 </span>
    </div>
    <span v-else class="form-control__muted">不支持的字段类型：{{ type }}</span>
  </div>
</template>

<style scoped>
.form-control {
  width: 100%;
}

.form-control__attachments {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}

.form-control__file {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 2px 8px;
  border: 1px solid var(--el-border-color-lighter, #e5e7eb);
  border-radius: 4px;
  font-size: 13px;
}

.form-control__muted {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}
</style>
