<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Refresh, Upload } from '@element-plus/icons-vue'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import FileUpload from '../../../components/FileUpload.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  deleteFile,
  getDownloadUrl,
  getFileStats,
  getThumbnailUrl,
  listFiles,
  listTrashFiles,
  purgeFile,
  restoreFile,
} from '../../../api/files'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime, formatFileSize } from '../../../utils/format'
import type { FileStatsView, FileView } from '../../../types/ops'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'OpsFileView' })

const tableRef = ref()
const searching = ref(false)
const tab = ref<'active' | 'trash'>('active')
const filters = reactive({ keyword: '', extension: '' })
const stats = ref<FileStatsView>({ activeCount: 0, activeSize: 0, trashCount: 0, trashSize: 0 })
const uploadVisible = ref(false)
const previewVisible = ref(false)
const previewUrl = ref('')
const previewLoading = ref(false)

const IMAGE_EXTENSIONS = ['jpg', 'jpeg', 'png', 'gif', 'bmp']

const columns: ProTableColumn[] = [
  { key: 'originalName', prop: 'originalName', label: '文件名', minWidth: 220, sortable: true },
  { key: 'extension', prop: 'extension', label: '类型', width: 84 },
  { key: 'contentType', prop: 'contentType', label: 'MIME', width: 180 },
  {
    key: 'fileSize',
    prop: 'fileSize',
    label: '大小',
    width: 110,
    sortable: true,
    slotName: 'size',
  },
  { key: 'uploadStatus', prop: 'uploadStatus', label: '状态', width: 100 },
  {
    key: 'createdAt',
    prop: 'createdAt',
    label: '上传时间',
    width: 170,
    sortable: true,
    slotName: 'createdAt',
  },
  {
    key: 'actions',
    label: '操作',
    width: 240,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

const isTrash = computed(() => tab.value === 'trash')
const isImage = (row: FileView): boolean =>
  IMAGE_EXTENSIONS.includes((row.extension ?? '').toLowerCase())

function loadFiles(query: ProTableQuery): Promise<ProTableResult<FileView>> {
  if (tab.value === 'trash') {
    return listTrashFiles({ ...query, keyword: filters.keyword.trim() || undefined })
  }
  return listFiles({
    ...query,
    keyword: filters.keyword.trim() || undefined,
    extension: filters.extension.trim() || undefined,
  })
}

async function handleSearch(): Promise<void> {
  searching.value = true
  try {
    await tableRef.value?.search()
  } finally {
    searching.value = false
  }
}

async function handleReset(): Promise<void> {
  filters.keyword = ''
  filters.extension = ''
  await handleSearch()
}

async function loadStats(): Promise<void> {
  try {
    stats.value = await getFileStats()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function switchTab(next: 'active' | 'trash'): Promise<void> {
  if (tab.value === next) return
  tab.value = next
  filters.extension = ''
  await tableRef.value?.search()
  void loadStats()
}

async function download(row: FileView): Promise<void> {
  try {
    const result = await getDownloadUrl(row.id)
    const link = document.createElement('a')
    link.href = result.url
    link.target = '_blank'
    link.rel = 'noopener'
    link.style.display = 'none'
    document.body.appendChild(link)
    link.click()
    link.remove()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function preview(row: FileView): Promise<void> {
  previewLoading.value = true
  previewVisible.value = true
  try {
    const result = await getThumbnailUrl(row.id, 320, 320)
    previewUrl.value = result.url
  } catch {
    previewVisible.value = false
  } finally {
    previewLoading.value = false
  }
}

async function remove(row: FileView): Promise<void> {
  try {
    await deleteFile(row.id)
    notifySuccess('文件已移入回收站')
    await tableRef.value?.reload()
    void loadStats()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function restore(row: FileView): Promise<void> {
  try {
    await restoreFile(row.id)
    notifySuccess('文件已恢复')
    await tableRef.value?.reload()
    void loadStats()
  } catch {
    // The http layer already shows the backend message.
  }
}

async function purge(row: FileView): Promise<void> {
  try {
    await purgeFile(row.id)
    notifySuccess('文件已彻底删除')
    await tableRef.value?.reload()
    void loadStats()
  } catch {
    // The http layer already shows the backend message.
  }
}

function onUploaded(): void {
  uploadVisible.value = false
  ElMessage.success('文件已上传')
  void tableRef.value?.reload(true)
  void loadStats()
}

onMounted(() => {
  void loadStats()
})
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>文件管理</h1>
        <p>对象存储文件中心：分片上传、秒传、短时签名下载、图片缩略图与回收站。</p>
      </div>
      <div class="file-stats" data-testid="file-stats">
        <span
          >有效文件 {{ Number(stats.activeCount) }} 个 ·
          {{ formatFileSize(stats.activeSize) }}</span
        >
        <span
          >回收站 {{ Number(stats.trashCount) }} 个 · {{ formatFileSize(stats.trashSize) }}</span
        >
      </div>
    </header>

    <div class="file-tabs">
      <el-radio-group v-model="tab" data-testid="file-tabs" @change="switchTab(tab)">
        <el-radio-button value="active" data-testid="file-tab-active">文件列表</el-radio-button>
        <el-radio-button value="trash" data-testid="file-tab-trash">回收站</el-radio-button>
      </el-radio-group>
    </div>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="文件名">
        <el-input
          v-model="filters.keyword"
          placeholder="原始文件名 / 存储文件名"
          clearable
          maxlength="128"
          data-testid="file-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item v-if="!isTrash" label="扩展名">
        <el-input v-model="filters.extension" placeholder="例如 png" clearable maxlength="16" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadFiles"
      row-key="id"
      data-testid="file-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'ops:file:upload'"
          type="primary"
          :icon="Upload"
          data-testid="file-upload-open"
          @click="uploadVisible = true"
        >
          上传文件
        </el-button>
        <el-button :icon="Refresh" data-testid="file-refresh" @click="tableRef?.reload()"
          >刷新</el-button
        >
      </template>
      <template #size="{ row }">{{ formatFileSize(row.fileSize) }}</template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <template v-if="!isTrash">
          <el-button
            v-auth="'ops:file:download'"
            link
            type="primary"
            :icon="Download"
            :data-testid="`file-download-${row.id}`"
            @click="download(row)"
          >
            下载
          </el-button>
          <el-button
            v-if="isImage(row)"
            v-auth="'ops:file:download'"
            link
            type="primary"
            :data-testid="`file-preview-${row.id}`"
            @click="preview(row)"
          >
            缩略图
          </el-button>
          <ConfirmDelete
            v-auth="'ops:file:delete'"
            link
            :data-testid="`file-delete-${row.id}`"
            :message="`确定将文件「${row.originalName}」移入回收站吗？`"
            @confirm="remove(row)"
          />
        </template>
        <template v-else>
          <el-button
            v-auth="'ops:file:restore'"
            link
            type="primary"
            :data-testid="`file-restore-${row.id}`"
            @click="restore(row)"
          >
            恢复
          </el-button>
          <ConfirmDelete
            v-auth="'ops:file:purge'"
            link
            :data-testid="`file-purge-${row.id}`"
            :message="`确定彻底删除文件「${row.originalName}」吗？对象存储中的文件也会被删除，无法恢复。`"
            @confirm="purge(row)"
          >
            彻底删除
          </ConfirmDelete>
        </template>
      </template>
    </ProTable>

    <el-dialog v-model="uploadVisible" title="上传文件" width="560px" :close-on-click-modal="false">
      <FileUpload
        accept=".jpg,.jpeg,.png,.gif,.webp,.bmp,.pdf,.txt,.md,.csv,.xlsx,.xls,.docx,.doc,.pptx,.ppt,.zip,.mp4,.mp3,.json,.xml"
        hint="默认 5MB 分片：支持进度、sha256 秒传与断点续传；上传中请勿关闭弹窗。"
        @uploaded="onUploaded"
      />
      <template #footer>
        <el-button @click="uploadVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="previewVisible" title="缩略图" width="420px" @closed="previewUrl = ''">
      <div class="file-preview" data-testid="file-preview">
        <el-image v-if="previewUrl && !previewLoading" :src="previewUrl" fit="contain" />
        <el-skeleton v-else :rows="3" animated />
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-page__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.admin-page__head h1 {
  margin: 0;
  font-size: 24px;
  letter-spacing: -0.02em;
}

.admin-page__head p {
  margin: 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.file-stats {
  display: flex;
  flex-direction: column;
  gap: 4px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  text-align: right;
}

.file-tabs {
  margin-bottom: 10px;
}

.file-preview {
  display: flex;
  justify-content: center;
  min-height: 220px;
}
</style>
