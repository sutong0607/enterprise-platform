<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import ReportWidgetResult from '../components/ReportWidgetResult.vue'
import {
  deleteDashboard,
  getDashboard,
  listAvailableDashboards,
  listDashboards,
  previewDashboard,
  publishDashboard,
  shareDashboard,
  unpublishDashboard,
} from '../../../api/report'
import { formatDateTime } from '../../../utils/format'
import type {
  DashboardPreviewView,
  DashboardSummary,
  ShareResult,
  WidgetResult,
} from '../../../types/report'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'ReportDashboardView' })

const router = useRouter()
const tableRef = ref()
const keyword = ref('')
const available = ref<DashboardSummary[]>([])
const availableLoading = ref(false)

async function loadAvailable(): Promise<void> {
  availableLoading.value = true
  try {
    available.value = await listAvailableDashboards()
  } catch {
    available.value = []
  } finally {
    availableLoading.value = false
  }
}

const columns: ProTableColumn[] = [
  { key: 'dashboardName', prop: 'dashboardName', label: '看板', minWidth: 180 },
  { key: 'status', label: '状态', width: 100, slotName: 'status' },
  { key: 'widgetCount', prop: 'widgetCount', label: '组件', width: 80 },
  { key: 'cache', label: '缓存 / 自动刷新', width: 160, slotName: 'cache' },
  { key: 'share', label: '分享', width: 100, slotName: 'share' },
  { key: 'updatedAt', label: '更新时间', width: 170, slotName: 'updatedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 380,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadDashboards(query: ProTableQuery): Promise<ProTableResult<DashboardSummary>> {
  return listDashboards({
    page: query.page,
    size: query.size,
    keyword: keyword.value.trim() || undefined,
  })
}

async function refresh(): Promise<void> {
  await Promise.all([tableRef.value?.search(), loadAvailable()])
}

function openDesigner(id?: string): void {
  void router.push({ path: '/report/dashboard/design', query: id ? { id } : {} })
}

function openViewer(id: string): void {
  void router.push({ path: '/report/dashboard/view', query: { id } })
}

// ------------------------------------------------------------------ preview

const previewVisible = ref(false)
const previewLoading = ref(false)
const previewData = ref<DashboardPreviewView | null>(null)

async function openPreview(row: DashboardSummary): Promise<void> {
  previewVisible.value = true
  previewLoading.value = true
  previewData.value = null
  try {
    previewData.value = await previewDashboard(row.id)
  } catch {
    previewVisible.value = false
  } finally {
    previewLoading.value = false
  }
}

function previewStyle(index: number): Record<string, string> {
  const widget = previewData.value?.widgets?.[index]
  if (!widget) return {}
  const cols = previewData.value?.gridCols || 12
  return {
    gridColumn: `${widget.x + 1} / span ${Math.min(widget.w, cols)}`,
    gridRow: `${widget.y + 1} / span ${widget.h}`,
  }
}

// ------------------------------------------------------------------ publish / share / delete

async function togglePublish(row: DashboardSummary): Promise<void> {
  try {
    if (row.status === 'PUBLISHED') {
      await unpublishDashboard(row.id)
      ElMessage.success('已下线为草稿')
    } else {
      await publishDashboard(row.id)
      ElMessage.success('已发布')
    }
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  }
}

const shareVisible = ref(false)
const shareRow = ref<DashboardSummary | null>(null)
const shareData = ref<ShareResult | null>(null)
const sharing = ref(false)

async function openShare(row: DashboardSummary): Promise<void> {
  shareRow.value = row
  shareData.value = null
  shareVisible.value = true
  try {
    const detail = await getDashboard(row.id)
    if (detail.shareEnabled && detail.shareToken) {
      shareData.value = {
        enabled: true,
        shareToken: detail.shareToken,
        sharePath: `/report/dashboard/view?share=${detail.shareToken}`,
      }
    }
  } catch {
    /* error toast handled by the request layer */
  }
}

async function updateShare(enabled: boolean, regenerate = false): Promise<void> {
  if (!shareRow.value) return
  sharing.value = true
  try {
    shareData.value = await shareDashboard(shareRow.value.id, { enabled, regenerate })
    if (!enabled) {
      ElMessage.success('分享链接已关闭')
    } else {
      ElMessage.success('分享链接已生成')
    }
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  } finally {
    sharing.value = false
  }
}

async function copyShare(): Promise<void> {
  const path = shareData.value?.sharePath
  if (!path) return
  const url = `${window.location.origin}${path}`
  try {
    await navigator.clipboard.writeText(url)
    ElMessage.success('分享链接已复制')
  } catch {
    ElMessage.info(url)
  }
}

async function removeDashboard(row: DashboardSummary): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除看板「${row.dashboardName}」及其全部组件？`, '删除确认', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteDashboard(row.id)
    ElMessage.success('已删除')
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  }
}

function previewCount(results: WidgetResult[]): number {
  return results.length
}

onMounted(() => {
  void refresh()
})
</script>

<template>
  <div class="report-dashboard-page" data-testid="report-dashboard-page">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>可浏览看板</span>
          <span class="hint">已发布且当前角色可见的看板（角色可见性由看板配置决定）</span>
        </div>
      </template>
      <div v-loading="availableLoading">
        <div v-if="available.length === 0" class="empty-tip" data-testid="available-empty">
          暂无可浏览的看板
        </div>
        <div v-else class="available-grid">
          <div
            v-for="item in available"
            :key="item.id"
            class="available-card"
            data-testid="available-dashboard"
          >
            <div class="available-title">{{ item.dashboardName }}</div>
            <div class="available-desc">{{ item.description || '—' }}</div>
            <div class="available-meta">
              组件 {{ item.widgetCount }} · {{ formatDateTime(item.publishedAt ?? item.updatedAt) }}
            </div>
            <el-button
              type="primary"
              size="small"
              data-testid="available-view"
              @click="openViewer(item.id)"
              >查看</el-button
            >
          </div>
        </div>
      </div>
    </el-card>

    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span>看板管理</span>
          <div class="toolbar">
            <el-input
              v-model="keyword"
              placeholder="搜索看板名称 / 说明"
              clearable
              style="width: 220px"
              data-testid="dashboard-keyword"
              @keyup.enter="refresh"
            />
            <el-button data-testid="dashboard-search" @click="refresh">查询</el-button>
            <el-button
              v-auth="'rpt:dashboard:create'"
              type="primary"
              data-testid="dashboard-create"
              @click="openDesigner()"
              >新建看板</el-button
            >
          </div>
        </div>
      </template>
      <ProTable
        ref="tableRef"
        :columns="columns"
        :load="loadDashboards"
        row-key="id"
        :page-sizes="[10, 20, 50]"
        data-testid="report-dashboard-table"
      >
        <template #status="{ row }">
          <el-tag :type="row.status === 'PUBLISHED' ? 'success' : 'info'" size="small">
            {{ row.status === 'PUBLISHED' ? '已发布' : '草稿' }}
          </el-tag>
        </template>
        <template #cache="{ row }">{{ row.cacheSeconds }}s / {{ row.refreshSeconds }}s</template>
        <template #share="{ row }">
          <el-tag :type="row.shareEnabled ? 'success' : 'info'" size="small">{{
            row.shareEnabled ? '已开启' : '未开启'
          }}</el-tag>
        </template>
        <template #updatedAt="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
        <template #actions="{ row }">
          <el-button
            v-auth="'rpt:dashboard:update'"
            link
            type="primary"
            data-testid="dashboard-design"
            @click="openDesigner(row.id)"
            >设计</el-button
          >
          <el-button
            v-auth="'rpt:dashboard:update'"
            link
            type="primary"
            data-testid="dashboard-preview"
            @click="openPreview(row)"
            >预览</el-button
          >
          <el-button
            v-auth="'rpt:dashboard:publish'"
            link
            type="primary"
            data-testid="dashboard-publish"
            @click="togglePublish(row)"
          >
            {{ row.status === 'PUBLISHED' ? '下线' : '发布' }}
          </el-button>
          <el-button
            v-auth="'rpt:dashboard:share'"
            link
            type="primary"
            data-testid="dashboard-share"
            @click="openShare(row)"
            >分享</el-button
          >
          <el-button
            v-auth="'rpt:dashboard:delete'"
            link
            type="danger"
            data-testid="dashboard-delete"
            @click="removeDashboard(row)"
            >删除</el-button
          >
        </template>
      </ProTable>
    </el-card>

    <!-- preview dialog (design preview; layout grid) -->
    <el-dialog
      v-model="previewVisible"
      :title="`预览 · ${previewData?.dashboardName ?? ''}`"
      width="92%"
      top="4vh"
      data-testid="dashboard-preview-dialog"
    >
      <div v-loading="previewLoading" class="preview-body">
        <div
          v-if="previewData"
          class="preview-grid"
          :style="{ gridTemplateColumns: `repeat(${previewData.gridCols || 12}, minmax(0, 1fr))` }"
        >
          <div
            v-for="(result, index) in previewData.results"
            :key="index"
            class="preview-card"
            :style="previewStyle(index)"
          >
            <h4 class="preview-title">{{ result.title }}</h4>
            <ReportWidgetResult :result="result" />
          </div>
        </div>
        <div v-if="previewData" class="hint preview-foot">
          共 {{ previewCount(previewData.results) }} 个组件 · 缓存 {{ previewData.cacheSeconds }}s ·
          自动刷新 {{ previewData.refreshSeconds }}s
        </div>
      </div>
    </el-dialog>

    <!-- share dialog -->
    <el-dialog
      v-model="shareVisible"
      :title="`分享 · ${shareRow?.dashboardName ?? ''}`"
      width="560px"
      data-testid="dashboard-share-dialog"
    >
      <div v-if="shareRow">
        <p class="hint">
          分享链接需要登录且具备看板浏览权限；通过链接访问时不受"可见角色"限制（但必须是已发布且分享开启）。
        </p>
        <div v-if="shareData?.enabled && shareData.sharePath" class="share-box">
          <el-input
            :model-value="shareData.sharePath"
            readonly
            data-testid="dashboard-share-path"
          />
          <el-button type="primary" data-testid="dashboard-share-copy" @click="copyShare"
            >复制链接</el-button
          >
        </div>
        <div class="share-actions">
          <el-button
            v-if="!shareData?.enabled"
            type="primary"
            :loading="sharing"
            data-testid="dashboard-share-enable"
            @click="updateShare(true, true)"
            >生成分享链接</el-button
          >
          <template v-else>
            <el-button
              :loading="sharing"
              data-testid="dashboard-share-regenerate"
              @click="updateShare(true, true)"
              >重新生成</el-button
            >
            <el-button
              type="danger"
              :loading="sharing"
              data-testid="dashboard-share-disable"
              @click="updateShare(false)"
              >关闭分享</el-button
            >
          </template>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.report-dashboard-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.empty-tip {
  color: var(--el-text-color-secondary);
  padding: 12px 0;
}
.available-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 12px;
}
.available-card {
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.available-title {
  font-weight: 600;
}
.available-desc {
  color: var(--el-text-color-regular);
  font-size: 13px;
  min-height: 20px;
}
.available-meta {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.preview-body {
  min-height: 240px;
}
.preview-grid {
  display: grid;
  grid-auto-rows: 78px;
  gap: 10px;
}
.preview-card {
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  padding: 10px;
  overflow: hidden;
  background: var(--el-bg-color);
}
.preview-title {
  margin: 0 0 6px;
  font-size: 14px;
  font-weight: 600;
}
.preview-foot {
  margin-top: 12px;
}
.share-box {
  display: flex;
  gap: 8px;
  margin: 12px 0;
}
.share-actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}
</style>
