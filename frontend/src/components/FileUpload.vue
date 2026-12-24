<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Upload } from '@element-plus/icons-vue'
import { completeUpload, getUploadProgress, initMultipartUpload, uploadPartRaw } from '../api/files'
import type { FileView } from '../types/ops'

defineOptions({ name: 'FileUpload' })

const SESSION_KEY = 'ep.file.upload.session'

interface StoredSession {
  uploadId: string
  fileName: string
  fileSize: number
  lastModified: number
  chunkSize: number
}

const props = withDefaults(
  defineProps<{
    modelValue?: string | null
    accept?: string
    maxSize?: number
    chunkSize?: number
    disabled?: boolean
    hint?: string
  }>(),
  {
    modelValue: '',
    accept: '',
    maxSize: 1024 * 1024 * 1024,
    chunkSize: 5 * 1024 * 1024,
    disabled: false,
    hint: '',
  },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'uploaded', file: FileView): void
}>()

const inputRef = ref<HTMLInputElement>()
const selected = ref<File | null>(null)
const uploading = ref(false)
const failed = ref(false)
const progress = ref(0)
const statusText = ref('')
const uploadId = ref<string | null>(null)
const totalChunks = ref(0)
const chunkBytes = ref(props.chunkSize)
const uploaded = new Set<number>()

const canRetry = computed(() => failed.value && !uploading.value && selected.value !== null)

function isAccepted(file: File): boolean {
  if (!props.accept) return true
  const lowerName = file.name.toLowerCase()
  const type = file.type.toLowerCase()
  return props.accept
    .split(',')
    .map((token) => token.trim().toLowerCase())
    .filter(Boolean)
    .some((token) => {
      if (token.startsWith('.')) return lowerName.endsWith(token)
      if (token.endsWith('/*')) return type.startsWith(token.slice(0, -1))
      return type === token
    })
}

async function sha256Hex(file: File): Promise<string | undefined> {
  try {
    const subtle = globalThis.crypto?.subtle
    if (!subtle) return undefined
    const buffer = await file.arrayBuffer()
    const digest = await subtle.digest('SHA-256', buffer)
    return Array.from(new Uint8Array(digest))
      .map((byte) => byte.toString(16).padStart(2, '0'))
      .join('')
  } catch {
    return undefined
  }
}

function readSession(): StoredSession | null {
  try {
    const raw = localStorage.getItem(SESSION_KEY)
    return raw ? (JSON.parse(raw) as StoredSession) : null
  } catch {
    return null
  }
}

function writeSession(session: StoredSession): void {
  try {
    localStorage.setItem(SESSION_KEY, JSON.stringify(session))
  } catch {
    // Storage may be unavailable (private mode); the upload still works in memory.
  }
}

function clearSession(): void {
  try {
    localStorage.removeItem(SESSION_KEY)
  } catch {
    // ignore
  }
}

function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : '上传失败，请稍后重试'
}

async function uploadFile(file: File): Promise<void> {
  if (uploading.value || props.disabled) return
  if (!isAccepted(file)) {
    ElMessage.error(`不支持的文件类型：${file.name}`)
    return
  }
  if (file.size <= 0) {
    ElMessage.error('不能上传空文件')
    return
  }
  if (file.size > props.maxSize) {
    ElMessage.error(`文件大小超过上限（最大 ${Math.round(props.maxSize / 1024 / 1024)} MB）`)
    return
  }

  selected.value = file
  uploading.value = true
  failed.value = false
  progress.value = 0
  uploadId.value = null
  uploaded.clear()
  statusText.value = '正在计算 sha256 并初始化上传…'

  try {
    let sha: string | undefined
    let resumed = false
    const session = readSession()
    if (
      session &&
      session.fileName === file.name &&
      session.fileSize === file.size &&
      session.lastModified === file.lastModified
    ) {
      try {
        const state = await getUploadProgress(session.uploadId)
        if (state.status === 'UPLOADING' && state.mode === 'MULTIPART') {
          uploadId.value = state.uploadId
          totalChunks.value = state.totalChunks
          chunkBytes.value = Number(state.chunkSize) || props.chunkSize
          for (const part of state.uploadedParts ?? []) uploaded.add(part.partNumber)
          progress.value = Math.min(
            99,
            Math.round((Array.from(uploaded).length / Math.max(1, state.totalChunks)) * 100),
          )
          statusText.value = `检测到未完成的上传，从断点继续（已完成 ${uploaded.size}/${state.totalChunks} 片）`
          resumed = true
        } else {
          clearSession()
        }
      } catch {
        clearSession()
      }
    }

    if (!resumed) {
      sha = await sha256Hex(file)
      const init = await initMultipartUpload({
        fileName: file.name,
        fileSize: file.size,
        contentType: file.type || 'application/octet-stream',
        sha256: sha,
        chunkSize: props.chunkSize,
      })
      if (init.instant && init.file) {
        progress.value = 100
        statusText.value = '秒传成功（sha256 已存在，直接复用）'
        emit('update:modelValue', init.file.id)
        emit('uploaded', init.file)
        ElMessage.success('秒传成功')
        clearSession()
        return
      }
      if (!init.uploadId) throw new Error('初始化上传失败：缺少 uploadId')
      uploadId.value = init.uploadId
      totalChunks.value = init.totalChunks ?? Math.ceil(file.size / props.chunkSize)
      chunkBytes.value = Number(init.chunkSize ?? props.chunkSize)
      for (const part of init.uploadedParts ?? []) uploaded.add(part.partNumber)
      writeSession({
        uploadId: init.uploadId,
        fileName: file.name,
        fileSize: file.size,
        lastModified: file.lastModified,
        chunkSize: chunkBytes.value,
      })
    }

    const chunkSize = chunkBytes.value
    const total = totalChunks.value
    for (let part = 1; part <= total; part++) {
      if (uploaded.has(part)) continue
      const start = (part - 1) * chunkSize
      const end = Math.min(file.size, part * chunkSize)
      statusText.value = `正在上传分片 ${part}/${total}…`
      await uploadPartRaw(uploadId.value as string, part, file.slice(start, end), (loaded) => {
        progress.value = Math.min(99, Math.round(((start + loaded) / file.size) * 100))
      })
      uploaded.add(part)
      progress.value = Math.min(99, Math.round((end / file.size) * 100))
    }

    statusText.value = '正在合并分片并校验 sha256…'
    const result = await completeUpload(uploadId.value as string, sha)
    progress.value = 100
    statusText.value = '上传成功'
    emit('update:modelValue', result.file.id)
    emit('uploaded', result.file)
    ElMessage.success('上传成功')
    clearSession()
    uploadId.value = null
  } catch (error) {
    failed.value = true
    statusText.value = '上传中断，可点击「继续上传」从已上传分片续传'
    ElMessage.error(messageOf(error))
  } finally {
    uploading.value = false
  }
}

function onInputChange(event: Event): void {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (file) void uploadFile(file)
  input.value = ''
}

function retry(): void {
  if (selected.value) void uploadFile(selected.value)
}

function clearValue(): void {
  emit('update:modelValue', '')
}

defineExpose({ uploadFile })
</script>

<template>
  <div class="file-upload" data-testid="file-upload">
    <input
      ref="inputRef"
      type="file"
      class="file-upload__input"
      :accept="accept || undefined"
      data-testid="file-upload-input"
      @change="onInputChange"
    />
    <div class="file-upload__row">
      <el-button
        :icon="Upload"
        :disabled="disabled || uploading"
        :loading="uploading"
        data-testid="file-upload-button"
        @click="inputRef?.click()"
      >
        {{ uploading ? '上传中…' : '上传文件' }}
      </el-button>
      <el-button
        v-if="canRetry"
        type="warning"
        plain
        data-testid="file-upload-resume"
        @click="retry"
      >
        继续上传
      </el-button>
      <el-tag
        v-if="modelValue"
        closable
        type="success"
        data-testid="file-upload-current"
        @close="clearValue"
      >
        已关联文件：{{ modelValue }}
      </el-tag>
    </div>
    <div v-if="uploading || statusText" class="file-upload__progress">
      <el-progress
        :percentage="progress"
        :status="progress === 100 ? 'success' : undefined"
        data-testid="file-upload-progress"
      />
      <span class="file-upload__status" data-testid="file-upload-status">{{ statusText }}</span>
    </div>
    <span v-if="hint" class="file-upload__hint">{{ hint }}</span>
  </div>
</template>

<style scoped>
.file-upload {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.file-upload__input {
  display: none;
}

.file-upload__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.file-upload__progress {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.file-upload__status,
.file-upload__hint {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}
</style>
