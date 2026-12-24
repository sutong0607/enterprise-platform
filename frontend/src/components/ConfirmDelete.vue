<script setup lang="ts">
import { confirmAction } from '../utils/confirm'

defineOptions({ name: 'ConfirmDelete' })

const props = withDefaults(
  defineProps<{
    title?: string
    message?: string
    confirmText?: string
    buttonType?: 'primary' | 'success' | 'warning' | 'danger' | 'info'
    link?: boolean
    disabled?: boolean
    loading?: boolean
  }>(),
  {
    title: '确认删除',
    message: '确定删除这条数据吗？删除后不可恢复。',
    confirmText: '删除',
    buttonType: 'danger',
    link: false,
    disabled: false,
    loading: false,
  },
)

const emit = defineEmits<{ confirm: [] }>()

async function handleClick(): Promise<void> {
  if (props.disabled || props.loading) return
  const confirmed = await confirmAction(props.message, props.title)
  if (confirmed) emit('confirm')
}
</script>

<template>
  <el-button
    :type="buttonType"
    :link="link"
    :disabled="disabled"
    :loading="loading"
    @click="handleClick"
  >
    <slot>删除</slot>
  </el-button>
</template>
