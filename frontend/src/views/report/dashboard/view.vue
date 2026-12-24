<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import ReportWidgetResult from '../components/ReportWidgetResult.vue'
import {
  exportReportExcel,
  exportReportPdf,
  viewDashboard,
  viewSharedDashboard,
} from '../../../api/report'
import { saveBlob } from '../../../utils/download'
import type { DashboardPreviewView, WidgetResult } from '../../../types/report'

defineOptions({ name: 'ReportDashboardViewerView' })

const route = useRoute()
const router = useRouter()

const shareToken = computed(() => String(route.query.share ?? route.params.token ?? ''))
const dashboardId = computed(() => String(route.query.id ?? ''))
const preview = ref<DashboardPreviewView | null>(null)
const loading = ref(false)
const error = ref('')
const loadedAt = ref('')

let refreshTimer: ReturnType<typeof setInterval> | null = null
let loadingNow = false

async function load(showSpinner = true): Promise<void> {
  if (loadingNow) return
  if (!shareToken.value && !dashboardId.value) {
    error.value = '缺少看板 ID 或分享令牌'
    return
  }
  loadingNow = true
  if (showSpinner) loading.value = true
  error.value = ''
  try {
    preview.value = shareToken.value
      ? await viewSharedDashboard(shareToken.value)
      : await viewDashboard(dashboardId.value)
    loadedAt.value = new Date().toLocaleString('zh-CN', { hour12: false })
    setupAutoRefresh()
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '看板加载失败'
    preview.value = null
    stopAutoRefresh()
  } finally {
    loadingNow = false
    loading.value = false
  }
}

function stopAutoRefresh(): void {
  if (refreshTimer !== null) {
    clearInterval(refreshTimer)
    refreshTimer = null
  }
}

function setupAutoRefresh(): void {
  stopAutoRefresh()
  const seconds = preview.value?.refreshSeconds ?? 0
  if (seconds > 0) {
    refreshTimer = setInterval(() => {
      if (typeof document !== 'undefined' && !document.hidden) {
        void load(false)
      }
    }, seconds * 1000)
  }
}

function widgetStyle(index: number): Record<string, string> {
  const widget = preview.value?.widgets?.[index]
  if (!widget) return {}
  const cols = preview.value?.gridCols || 12
  return {
    gridColumn: `${widget.x + 1} / span ${Math.max(1, Math.min(widget.w, cols))}`,
    gridRow: `${widget.y + 1} / span ${Math.max(1, widget.h)}`,
  }
}

const exporting = ref('')

async function download(format: 'excel' | 'pdf'): Promise<void> {
  const id = preview.value?.dashboardId
  if (!id || exporting.value) return
  exporting.value = format
  try {
    const payload = { targetType: 'DASHBOARD' as const, targetId: id }
    const blob =
      format === 'excel' ? await exportReportExcel(payload) : await exportReportPdf(payload)
    saveBlob(blob, `dashboard-${id}.${format === 'excel' ? 'xlsx' : 'pdf'}`)
    ElMessage.success('导出文件已开始下载')
  } catch {
    /* error toast handled by the request layer */
  } finally {
    exporting.value = ''
  }
}

function backToList(): void {
  void router.push('/report/dashboard')
}

function resultOf(index: number): WidgetResult | null {
  return preview.value?.results?.[index] ?? null
}

onMounted(() => {
  void load()
})

onBeforeUnmount(stopAutoRefresh)
</script>

<template>
  <div v-loading="loading" class="report-viewer" data-testid="report-viewer">
    <div class="viewer-toolbar">
      <el-button data-testid="viewer-back" @click="backToList">返回看板</el-button>
      <div class="viewer-title" data-testid="viewer-title">
        {{ preview?.dashboardName ?? '看板浏览' }}
      </div>
      <template v-if="preview">
        <el-tag v-if="shareToken" type="warning">分享链接</el-tag>
        <el-tag v-if="preview.refreshSeconds > 0" type="info"
          >每 {{ preview.refreshSeconds }} 秒刷新</el-tag
        >
        <el-tag type="info">缓存 {{ preview.cacheSeconds }} 秒</el-tag>
      </template>
      <div class="spacer" />
      <el-button data-testid="viewer-refresh" @click="load()">刷新</el-button>
      <template v-if="preview?.dashboardId">
        <el-button
          v-auth="'rpt:export:excel'"
          :loading="exporting === 'excel'"
          data-testid="viewer-export-excel"
          @click="download('excel')"
          >导出 Excel</el-button
        >
        <el-button
          v-auth="'rpt:export:pdf'"
          :loading="exporting === 'pdf'"
          data-testid="viewer-export-pdf"
          @click="download('pdf')"
          >导出 PDF</el-button
        >
      </template>
    </div>

    <el-alert
      v-if="error"
      :title="error"
      type="error"
      :closable="false"
      show-icon
      data-testid="viewer-error"
    />

    <template v-if="preview">
      <div
        v-if="preview.results.length > 0"
        class="viewer-grid"
        :style="{ gridTemplateColumns: `repeat(${preview.gridCols || 12}, minmax(0, 1fr))` }"
        data-testid="viewer-grid"
      >
        <div
          v-for="(result, index) in preview.results"
          :key="index"
          class="viewer-widget"
          :style="widgetStyle(index)"
          data-testid="viewer-widget"
        >
          <div class="viewer-widget-head">
            <h4 class="viewer-widget-title">{{ result.title }}</h4>
            <span class="viewer-widget-type">{{ result.widgetType }}</span>
          </div>
          <ReportWidgetResult v-if="resultOf(index)" :result="result" />
        </div>
      </div>
      <el-empty v-else description="该看板暂无组件" data-testid="viewer-empty" />
      <div class="viewer-foot">
        数据源：{{ preview.results[0]?.data?.dataSource ?? '—' }} · 更新时间
        {{ loadedAt }}
      </div>
    </template>
  </div>
</template>

<style scoped>
.report-viewer {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 300px;
}
.viewer-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.viewer-title {
  font-size: 18px;
  font-weight: 700;
}
.spacer {
  flex: 1;
}
.viewer-grid {
  display: grid;
  grid-auto-rows: 78px;
  gap: 10px;
}
.viewer-widget {
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  padding: 10px;
  background: var(--el-bg-color);
  overflow: auto;
  min-width: 0;
}
.viewer-widget-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
}
.viewer-widget-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}
.viewer-widget-type {
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
.viewer-foot {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  text-align: right;
}
</style>
