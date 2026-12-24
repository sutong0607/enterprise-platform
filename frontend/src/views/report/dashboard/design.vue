<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import ReportWidgetResult from '../components/ReportWidgetResult.vue'
import {
  createDashboard,
  getDashboard,
  getReportOptions,
  previewAdhoc,
  publishDashboard,
  shareDashboard,
  updateDashboard,
} from '../../../api/report'
import type {
  DashboardPreviewView,
  DashboardSavePayload,
  DashboardView,
  ReportOptions,
  ReportWidgetType,
  ShareResult,
  WidgetSavePayload,
  WidgetView,
} from '../../../types/report'

defineOptions({ name: 'ReportDashboardDesignView' })

const route = useRoute()

interface DraftWidget {
  title: string
  widgetType: ReportWidgetType
  datasetId: string
  paramsText: string
  fieldX: string
  fieldY: string
  fieldSeries: string
  fieldName: string
  fieldValue: string
  showLegend: boolean
  smooth: boolean
  x: number
  y: number
  w: number
  h: number
}

interface PaletteItem {
  type: ReportWidgetType
  label: string
  desc: string
  w: number
  h: number
}

const palette: PaletteItem[] = [
  { type: 'METRIC', label: '指标卡', desc: '核心指标数字', w: 3, h: 2 },
  { type: 'LINE', label: '折线图', desc: '趋势', w: 6, h: 4 },
  { type: 'BAR', label: '柱状图', desc: '对比', w: 6, h: 4 },
  { type: 'PIE', label: '饼图', desc: '占比', w: 4, h: 4 },
  { type: 'TABLE', label: '表格', desc: '明细', w: 12, h: 4 },
]

const dashboardId = ref(String(route.query.id ?? ''))
const loading = ref(false)
const saving = ref(false)
const previewing = ref(false)
const publishing = ref(false)
const sharing = ref(false)

const options = ref<ReportOptions>({
  roles: [],
  users: [],
  datasets: [],
  dashboards: [],
  dataSource: { active: 'primary', configured: false, url: null, username: null },
})

const meta = reactive({
  dashboardName: '',
  description: '',
  gridCols: 12,
  visibleRoleIds: [] as string[],
  refreshSeconds: 0,
  cacheSeconds: 60,
})

const widgets = ref<DraftWidget[]>([])
const selectedIndex = ref<number | null>(null)
const canvasRef = ref<HTMLDivElement | null>(null)

const selectedWidget = computed<DraftWidget | null>(() => {
  if (selectedIndex.value === null) return null
  return widgets.value[selectedIndex.value] ?? null
})

function str(value: unknown): string {
  return typeof value === 'string' ? value : ''
}

function pluralize(value: unknown): string {
  if (Array.isArray(value)) return value.map((item) => String(item)).join(', ')
  return str(value)
}

function draftFromView(view: WidgetView): DraftWidget {
  const fieldMap = view.fieldMap ?? {}
  const opts = view.options ?? {}
  return {
    title: view.title,
    widgetType: view.widgetType,
    datasetId: view.datasetId,
    paramsText: JSON.stringify(view.params ?? {}, null, 2),
    fieldX: str(fieldMap.xField),
    fieldY: pluralize(fieldMap.yFields),
    fieldSeries: str(fieldMap.seriesField),
    fieldName: str(fieldMap.nameField),
    fieldValue: str(fieldMap.valueField ?? fieldMap.metricField),
    showLegend: opts.showLegend !== false,
    smooth: opts.smooth !== false,
    x: view.x,
    y: view.y,
    w: view.w,
    h: view.h,
  }
}

function applyDashboard(view: DashboardView): void {
  meta.dashboardName = view.dashboardName
  meta.description = view.description ?? ''
  meta.gridCols = view.gridCols
  meta.visibleRoleIds = [...view.visibleRoleIds]
  meta.refreshSeconds = view.refreshSeconds
  meta.cacheSeconds = view.cacheSeconds
  widgets.value = view.widgets.map(draftFromView)
  selectedIndex.value = widgets.value.length > 0 ? 0 : null
}

onMounted(async () => {
  loading.value = true
  try {
    const optsPromise = getReportOptions()
    const dashPromise = dashboardId.value ? getDashboard(dashboardId.value) : Promise.resolve(null)
    const [opts, dash] = await Promise.all([optsPromise, dashPromise])
    options.value = opts
    if (dash) applyDashboard(dash)
  } catch {
    /* error toast handled by the request layer */
  } finally {
    loading.value = false
  }
})

// ------------------------------------------------------------------ canvas editing

function datasetName(id: string): string {
  return (
    options.value.datasets.find((item) => item.id === id)?.name ??
    (id ? `数据集 ${id}` : '未绑定数据集')
  )
}

function widgetStyle(widget: DraftWidget): Record<string, string> {
  return {
    gridColumn: `${widget.x + 1} / span ${Math.max(1, Math.min(widget.w, meta.gridCols))}`,
    gridRow: `${widget.y + 1} / span ${Math.max(1, widget.h)}`,
  }
}

function addWidget(type: ReportWidgetType, atX?: number, atY?: number): void {
  const item = palette.find((p) => p.type === type)
  if (!item) return
  const w = Math.min(item.w, meta.gridCols)
  let y = atY
  if (y === undefined) {
    y = widgets.value.reduce((max, widget) => Math.max(max, widget.y + widget.h), 0)
  }
  const x = atX === undefined ? 0 : Math.max(0, Math.min(atX, meta.gridCols - w))
  widgets.value.push({
    title: item.label,
    widgetType: type,
    datasetId: options.value.datasets[0]?.id ?? '',
    paramsText: '{}',
    fieldX: '',
    fieldY: '',
    fieldSeries: '',
    fieldName: '',
    fieldValue: '',
    showLegend: true,
    smooth: true,
    x,
    y,
    w,
    h: item.h,
  })
  selectedIndex.value = widgets.value.length - 1
}

function selectWidget(index: number): void {
  selectedIndex.value = index
}

function removeWidget(index: number): void {
  widgets.value.splice(index, 1)
  selectedIndex.value =
    widgets.value.length === 0 ? null : Math.min(index, widgets.value.length - 1)
}

function onPaletteDrag(event: DragEvent, type: ReportWidgetType): void {
  event.dataTransfer?.setData('text/plain', `new:${type}`)
  if (event.dataTransfer) event.dataTransfer.effectAllowed = 'copy'
}

function onWidgetDrag(event: DragEvent, index: number): void {
  event.dataTransfer?.setData('text/plain', `move:${index}`)
  if (event.dataTransfer) event.dataTransfer.effectAllowed = 'move'
}

function onCanvasDrop(event: DragEvent): void {
  const payload = event.dataTransfer?.getData('text/plain') ?? ''
  const rect = canvasRef.value?.getBoundingClientRect()
  if (!rect || rect.width <= 0) return
  const x = Math.max(
    0,
    Math.min(
      meta.gridCols - 1,
      Math.floor((event.clientX - rect.left) / (rect.width / meta.gridCols)),
    ),
  )
  const y = Math.max(0, Math.floor((event.clientY - rect.top) / 86))
  if (payload.startsWith('new:')) {
    addWidget(payload.slice(4) as ReportWidgetType, x, y)
  } else if (payload.startsWith('move:')) {
    const index = Number(payload.slice(5))
    const widget = widgets.value[index]
    if (widget) {
      widget.x = Math.max(0, Math.min(x, meta.gridCols - widget.w))
      widget.y = y
      selectedIndex.value = index
    }
  }
}

// resize via the bottom-right handle (grid cell snapping)
interface ResizeState {
  index: number
  startX: number
  startY: number
  w: number
  h: number
}
let resizeState: ResizeState | null = null

function startResize(event: MouseEvent, index: number): void {
  const widget = widgets.value[index]
  if (!widget) return
  resizeState = { index, startX: event.clientX, startY: event.clientY, w: widget.w, h: widget.h }
  window.addEventListener('mousemove', onResizeMove)
  window.addEventListener('mouseup', stopResize)
}

function onResizeMove(event: MouseEvent): void {
  if (!resizeState) return
  const widget = widgets.value[resizeState.index]
  const rect = canvasRef.value?.getBoundingClientRect()
  if (!widget || !rect || rect.width <= 0) return
  const cellWidth = rect.width / meta.gridCols
  const deltaCols = Math.round((event.clientX - resizeState.startX) / Math.max(cellWidth, 1))
  const deltaRows = Math.round((event.clientY - resizeState.startY) / 86)
  widget.w = Math.min(meta.gridCols - widget.x, Math.max(1, resizeState.w + deltaCols))
  widget.h = Math.min(60, Math.max(1, resizeState.h + deltaRows))
}

function stopResize(): void {
  resizeState = null
  window.removeEventListener('mousemove', onResizeMove)
  window.removeEventListener('mouseup', stopResize)
}

onBeforeUnmount(stopResize)

// ------------------------------------------------------------------ serialization

function parseParams(text: string): Record<string, unknown> {
  const trimmed = text.trim()
  if (!trimmed) return {}
  let parsed: unknown
  try {
    parsed = JSON.parse(trimmed)
  } catch {
    throw new Error('组件参数不是合法的 JSON')
  }
  if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new Error('组件参数必须是 JSON 对象')
  }
  return parsed as Record<string, unknown>
}

function widgetPayload(widget: DraftWidget): WidgetSavePayload {
  const fieldMap: Record<string, unknown> = {}
  if (widget.fieldX.trim()) fieldMap.xField = widget.fieldX.trim()
  if (widget.fieldY.trim()) {
    fieldMap.yFields = widget.fieldY
      .split(',')
      .map((item) => item.trim())
      .filter((item) => item !== '')
  }
  if (widget.fieldSeries.trim()) fieldMap.seriesField = widget.fieldSeries.trim()
  if (widget.fieldName.trim()) fieldMap.nameField = widget.fieldName.trim()
  if (widget.fieldValue.trim()) {
    if (widget.widgetType === 'METRIC') fieldMap.valueField = widget.fieldValue.trim()
    else fieldMap.valueField = widget.fieldValue.trim()
  }
  return {
    title: widget.title.trim() || widget.widgetType,
    widgetType: widget.widgetType,
    datasetId: widget.datasetId,
    params: parseParams(widget.paramsText),
    fieldMap,
    options: { showLegend: widget.showLegend, smooth: widget.smooth },
    x: widget.x,
    y: widget.y,
    w: widget.w,
    h: widget.h,
  }
}

function buildWidgets(): WidgetSavePayload[] | null {
  try {
    return widgets.value.map(widgetPayload)
  } catch (cause) {
    ElMessage.error(cause instanceof Error ? cause.message : '组件参数不合法')
    return null
  }
}

// ------------------------------------------------------------------ actions

function basePayload(widgetPayloads: WidgetSavePayload[]): DashboardSavePayload {
  return {
    dashboardName: meta.dashboardName.trim(),
    description: meta.description.trim() || null,
    gridCols: meta.gridCols,
    visibleRoleIds: [...meta.visibleRoleIds],
    refreshSeconds: meta.refreshSeconds,
    cacheSeconds: meta.cacheSeconds,
    widgets: widgetPayloads,
  }
}

async function saveDesigner(): Promise<void> {
  if (saving.value) return
  if (!meta.dashboardName.trim()) {
    ElMessage.warning('请填写看板名称')
    return
  }
  const payloads = buildWidgets()
  if (!payloads) return
  saving.value = true
  try {
    if (dashboardId.value) {
      const saved = await updateDashboard(dashboardId.value, basePayload(payloads))
      if (Array.isArray(saved.widgets)) applyDashboard(saved)
      ElMessage.success('看板已保存')
    } else {
      const saved = await createDashboard(basePayload(payloads))
      dashboardId.value = saved.id
      if (Array.isArray(saved.widgets)) applyDashboard(saved)
      ElMessage.success('看板已创建并保存')
    }
  } catch {
    /* error toast handled by the request layer */
  } finally {
    saving.value = false
  }
}

const previewVisible = ref(false)
const previewData = ref<DashboardPreviewView | null>(null)

function previewStyle(index: number): Record<string, string> {
  const widget = previewData.value?.widgets?.[index]
  if (!widget) return {}
  return {
    gridColumn: `${widget.x + 1} / span ${Math.max(1, Math.min(widget.w, previewData.value?.gridCols || 12))}`,
    gridRow: `${widget.y + 1} / span ${Math.max(1, widget.h)}`,
  }
}

async function doPreview(): Promise<void> {
  const payloads = buildWidgets()
  if (!payloads) return
  previewing.value = true
  try {
    previewData.value = await previewAdhoc({
      widgets: payloads,
      gridCols: meta.gridCols,
      refreshSeconds: meta.refreshSeconds,
      cacheSeconds: meta.cacheSeconds,
    })
    previewVisible.value = true
  } catch {
    /* error toast handled by the request layer */
  } finally {
    previewing.value = false
  }
}

async function doPublish(): Promise<void> {
  if (!dashboardId.value) {
    ElMessage.warning('请先保存看板再发布')
    return
  }
  publishing.value = true
  try {
    const saved = await publishDashboard(dashboardId.value)
    if (Array.isArray(saved.widgets)) applyDashboard(saved)
    ElMessage.success('看板已发布')
  } catch {
    /* error toast handled by the request layer */
  } finally {
    publishing.value = false
  }
}

const shareVisible = ref(false)
const shareData = ref<ShareResult | null>(null)

async function doShare(): Promise<void> {
  if (!dashboardId.value) {
    ElMessage.warning('请先保存看板再分享')
    return
  }
  sharing.value = true
  try {
    shareData.value = await shareDashboard(dashboardId.value, { enabled: true, regenerate: true })
    shareVisible.value = true
  } catch {
    /* error toast handled by the request layer */
  } finally {
    sharing.value = false
  }
}
</script>

<template>
  <div v-loading="loading" class="report-designer" data-testid="report-designer">
    <div class="designer-toolbar">
      <el-input
        v-model="meta.dashboardName"
        placeholder="看板名称"
        maxlength="128"
        style="width: 200px"
        data-testid="designer-name"
      />
      <el-input
        v-model="meta.description"
        placeholder="说明"
        maxlength="500"
        style="width: 180px"
      />
      <span class="lbl">栅格列</span>
      <el-input-number
        v-model="meta.gridCols"
        :min="1"
        :max="24"
        size="small"
        data-testid="designer-grid-cols"
      />
      <span class="lbl">刷新s</span>
      <el-input-number v-model="meta.refreshSeconds" :min="0" :max="3600" size="small" />
      <span class="lbl">缓存s</span>
      <el-input-number v-model="meta.cacheSeconds" :min="0" :max="3600" size="small" />
      <el-select
        v-model="meta.visibleRoleIds"
        multiple
        collapse-tags
        placeholder="可见角色（留空=所有浏览权限用户）"
        style="width: 220px"
        data-testid="designer-visible-roles"
      >
        <el-option
          v-for="role in options.roles"
          :key="role.id"
          :label="role.name"
          :value="role.id"
        />
      </el-select>
      <div class="spacer" />
      <el-button type="primary" :loading="saving" data-testid="designer-save" @click="saveDesigner"
        >保存</el-button
      >
      <el-button :loading="previewing" data-testid="designer-preview" @click="doPreview"
        >预览</el-button
      >
      <el-button
        v-auth="'rpt:dashboard:publish'"
        :loading="publishing"
        :disabled="!dashboardId"
        data-testid="designer-publish"
        @click="doPublish"
        >发布</el-button
      >
      <el-button
        v-auth="'rpt:dashboard:share'"
        :loading="sharing"
        :disabled="!dashboardId"
        data-testid="designer-share"
        @click="doShare"
        >分享</el-button
      >
    </div>

    <div class="designer-body">
      <aside class="palette">
        <h4>组件库</h4>
        <div
          v-for="item in palette"
          :key="item.type"
          class="palette-item"
          draggable="true"
          :data-testid="`palette-${item.type}`"
          @dragstart="onPaletteDrag($event, item.type)"
          @click="addWidget(item.type)"
        >
          <strong>{{ item.label }}</strong>
          <span class="hint">{{ item.desc }}</span>
        </div>
        <p class="hint">拖拽到画布，或点击添加到末尾</p>
      </aside>

      <div class="canvas-wrap">
        <div
          ref="canvasRef"
          class="canvas"
          data-testid="report-designer-canvas"
          :style="{ '--cols': meta.gridCols }"
          @dragover.prevent
          @drop="onCanvasDrop"
        >
          <div
            v-for="(widget, index) in widgets"
            :key="index"
            class="widget-card"
            :class="{ selected: index === selectedIndex }"
            :style="widgetStyle(widget)"
            draggable="true"
            data-testid="designer-widget"
            @dragstart="onWidgetDrag($event, index)"
            @click.stop="selectWidget(index)"
          >
            <div class="widget-head">
              {{ widget.title || '未命名组件' }}
              <span class="type">{{ widget.widgetType }}</span>
            </div>
            <div class="widget-body">
              {{ datasetName(widget.datasetId) }} · {{ widget.w }}×{{ widget.h }}
            </div>
            <span
              class="resize-handle"
              data-testid="widget-resize"
              @mousedown.prevent.stop="startResize($event, index)"
            />
          </div>
          <div v-if="widgets.length === 0" class="canvas-empty">
            从左侧组件库拖入组件，或点击组件添加
          </div>
        </div>
      </div>

      <aside class="props" data-testid="designer-props">
        <h4>属性面板</h4>
        <template v-if="selectedWidget">
          <el-form label-position="top" size="small">
            <el-form-item label="标题">
              <el-input v-model="selectedWidget.title" maxlength="128" data-testid="prop-title" />
            </el-form-item>
            <el-form-item label="类型">
              <el-select v-model="selectedWidget.widgetType" data-testid="prop-type">
                <el-option
                  v-for="item in palette"
                  :key="item.type"
                  :label="item.label"
                  :value="item.type"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="数据集">
              <el-select v-model="selectedWidget.datasetId" filterable data-testid="prop-dataset">
                <el-option
                  v-for="item in options.datasets"
                  :key="item.id"
                  :label="item.name"
                  :value="item.id"
                />
              </el-select>
            </el-form-item>
            <template
              v-if="selectedWidget.widgetType === 'LINE' || selectedWidget.widgetType === 'BAR'"
            >
              <el-form-item label="X 轴字段">
                <el-input
                  v-model="selectedWidget.fieldX"
                  placeholder="如 customer_no"
                  data-testid="prop-x"
                />
              </el-form-item>
              <el-form-item label="数值字段（逗号分隔）">
                <el-input
                  v-model="selectedWidget.fieldY"
                  placeholder="如 owner_id"
                  data-testid="prop-y"
                />
              </el-form-item>
              <el-form-item label="系列字段（可选）">
                <el-input v-model="selectedWidget.fieldSeries" placeholder="如 dept_id" />
              </el-form-item>
            </template>
            <template v-else-if="selectedWidget.widgetType === 'PIE'">
              <el-form-item label="名称字段">
                <el-input
                  v-model="selectedWidget.fieldName"
                  placeholder="如 customer_name"
                  data-testid="prop-name"
                />
              </el-form-item>
              <el-form-item label="数值字段">
                <el-input
                  v-model="selectedWidget.fieldValue"
                  placeholder="如 owner_id"
                  data-testid="prop-value"
                />
              </el-form-item>
            </template>
            <template v-else-if="selectedWidget.widgetType === 'METRIC'">
              <el-form-item label="指标字段">
                <el-input
                  v-model="selectedWidget.fieldValue"
                  placeholder="如 total"
                  data-testid="prop-value"
                />
              </el-form-item>
            </template>
            <el-form-item label="参数 JSON（绑定数据集 :参数）">
              <el-input
                v-model="selectedWidget.paramsText"
                type="textarea"
                :rows="3"
                data-testid="prop-params"
              />
            </el-form-item>
            <el-form-item label="布局（x / y / w / h）">
              <div class="layout-inputs">
                <el-input-number
                  v-model="selectedWidget.x"
                  :min="0"
                  :max="meta.gridCols - 1"
                  size="small"
                />
                <el-input-number v-model="selectedWidget.y" :min="0" :max="500" size="small" />
                <el-input-number
                  v-model="selectedWidget.w"
                  :min="1"
                  :max="meta.gridCols"
                  size="small"
                  data-testid="prop-w"
                />
                <el-input-number v-model="selectedWidget.h" :min="1" :max="60" size="small" />
              </div>
            </el-form-item>
            <el-form-item label="图表选项">
              <el-checkbox v-model="selectedWidget.showLegend">显示图例</el-checkbox>
              <el-checkbox v-model="selectedWidget.smooth">折线平滑</el-checkbox>
            </el-form-item>
            <el-button
              type="danger"
              plain
              size="small"
              data-testid="prop-remove"
              @click="removeWidget(selectedIndex ?? 0)"
              >删除组件</el-button
            >
          </el-form>
        </template>
        <div v-else class="hint">选择画布中的组件后编辑属性（数据集、字段、参数、布局）</div>
      </aside>
    </div>

    <el-dialog
      v-model="previewVisible"
      :title="`预览 · ${previewData?.dashboardName ?? ''}`"
      width="92%"
      top="4vh"
      data-testid="designer-preview-dialog"
    >
      <div
        v-if="previewData"
        class="preview-grid"
        :style="{
          gridTemplateColumns: `repeat(${previewData.gridCols || meta.gridCols}, minmax(0, 1fr))`,
        }"
      >
        <div
          v-for="(result, index) in previewData.results"
          :key="index"
          class="preview-card"
          :style="previewStyle(index)"
          data-testid="designer-preview-widget"
        >
          <h4 class="preview-title">{{ result.title }}</h4>
          <ReportWidgetResult :result="result" />
        </div>
      </div>
      <template #footer>
        <span class="hint">预览按当前登录用户的行/列权限执行（草稿也可预览）。</span>
      </template>
    </el-dialog>

    <el-dialog
      v-model="shareVisible"
      title="分享看板"
      width="560px"
      data-testid="designer-share-dialog"
    >
      <div v-if="shareData">
        <p class="hint">
          分享链接需登录并具备看板浏览权限；访问时不受"可见角色"限制，要求看板已发布且分享开启。
        </p>
        <el-input
          :model-value="shareData.sharePath ?? ''"
          readonly
          data-testid="designer-share-path"
        />
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.report-designer {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.designer-toolbar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.designer-toolbar .lbl {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.spacer {
  flex: 1;
}
.designer-body {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}
.palette {
  width: 150px;
  flex: none;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.palette h4,
.props h4 {
  margin: 0 0 6px;
  font-size: 14px;
}
.palette-item {
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
  padding: 8px;
  cursor: grab;
  display: flex;
  flex-direction: column;
  gap: 2px;
  background: var(--el-fill-color-light);
}
.palette-item:hover {
  border-color: var(--el-color-primary);
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.canvas-wrap {
  flex: 1;
  min-width: 0;
}
.canvas {
  display: grid;
  grid-template-columns: repeat(var(--cols, 12), minmax(0, 1fr));
  grid-auto-rows: 78px;
  gap: 8px;
  min-height: 420px;
  position: relative;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
  padding: 8px;
  background: var(--el-fill-color-lighter);
  overflow: auto;
}
.canvas-empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  pointer-events: none;
}
.widget-card {
  position: relative;
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  background: var(--el-bg-color);
  padding: 6px 8px;
  overflow: hidden;
  cursor: pointer;
  min-width: 0;
  user-select: none;
}
.widget-card.selected {
  outline: 2px solid var(--el-color-primary);
}
.widget-head {
  font-size: 13px;
  font-weight: 600;
  display: flex;
  justify-content: space-between;
  gap: 4px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.widget-head .type {
  font-weight: 400;
  color: var(--el-text-color-secondary);
  font-size: 11px;
}
.widget-body {
  color: var(--el-text-color-secondary);
  font-size: 11px;
  margin-top: 4px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.resize-handle {
  position: absolute;
  right: 2px;
  bottom: 2px;
  width: 14px;
  height: 14px;
  cursor: nwse-resize;
  border-right: 2px solid var(--el-color-primary);
  border-bottom: 2px solid var(--el-color-primary);
}
.props {
  width: 280px;
  flex: none;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  padding: 10px;
  max-height: 720px;
  overflow: auto;
}
.layout-inputs {
  display: flex;
  gap: 4px;
  flex-wrap: wrap;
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
</style>
