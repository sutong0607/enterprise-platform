<script setup lang="ts">
defineOptions({ name: 'EditDialog' })

const props = withDefaults(
  defineProps<{
    title?: string
    width?: string | number
    submitting?: boolean
    confirmText?: string
    cancelText?: string
    destroyOnClose?: boolean
    top?: string
  }>(),
  {
    title: '',
    width: '640px',
    submitting: false,
    confirmText: '确定',
    cancelText: '取消',
    destroyOnClose: true,
    top: '8vh',
  },
)

const visible = defineModel<boolean>({ default: false })
const emit = defineEmits<{ confirm: [] }>()

function beforeClose(done: () => void): void {
  if (props.submitting) return
  done()
}
</script>

<template>
  <el-dialog
    v-model="visible"
    :title="title"
    :width="width"
    :top="top"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :before-close="beforeClose"
    :destroy-on-close="destroyOnClose"
    append-to-body
  >
    <slot />
    <template #footer>
      <div class="edit-dialog__footer">
        <el-button :disabled="submitting" @click="visible = false">{{ cancelText }}</el-button>
        <el-button
          type="primary"
          :loading="submitting"
          data-testid="edit-dialog-confirm"
          @click="emit('confirm')"
        >
          {{ confirmText }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.edit-dialog__footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
