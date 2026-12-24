<script setup lang="ts">
import { Upload } from '@element-plus/icons-vue'

defineOptions({ name: 'UploadPlaceholder' })
</script>

<template>
  <div class="upload-placeholder" data-testid="upload-placeholder">
    <el-button :icon="Upload" disabled>上传文件</el-button>
    <span class="upload-placeholder__hint"
      >上传能力将在 Stage 7 接入（当前为占位，不会上传文件）。</span
    >
  </div>
</template>

<style scoped>
.upload-placeholder {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.upload-placeholder__hint {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}
</style>
