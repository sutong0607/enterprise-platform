<script setup lang="ts" generic="T extends object">
import { computed, onMounted, ref, type Ref } from 'vue'
import { CircleClose, Loading } from '@element-plus/icons-vue'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../types/table'

defineOptions({ name: 'ProTable' })

const props = withDefaults(
  defineProps<{
    columns: ProTableColumn[]
    load: (query: ProTableQuery) => Promise<ProTableResult<T>>
    rowKey?: string
    selectable?: boolean
    pageSizes?: number[]
    defaultPageSize?: number
    immediate?: boolean
    emptyText?: string
  }>(),
  {
    rowKey: 'id',
    selectable: false,
    pageSizes: () => [10, 20, 50, 100],
    defaultPageSize: 10,
    immediate: true,
    emptyText: '暂无数据',
  },
)

const selection = defineModel<T[]>('selection', { default: () => [] })

const tableRef = ref()
const page = ref(1)
const size = ref(props.defaultPageSize)
const sortBy = ref<string | undefined>(undefined)
const sortOrder = ref<'asc' | 'desc' | undefined>(undefined)
const rows = ref([]) as Ref<T[]>
const total = ref(0)
const loading = ref(false)
const errorMessage = ref<string | null>(null)
const loaded = ref(false)
const density = ref<'large' | 'default' | 'small'>('default')
const hiddenKeys = ref<Set<string>>(new Set())
const showColumnSettings = ref(false)

let requestSequence = 0

const visibleColumns = computed(() =>
  props.columns.filter((column) => !hiddenKeys.value.has(column.key)),
)
const hideableColumns = computed(() => props.columns.filter((column) => column.hideable !== false))

async function fetchPage(): Promise<void> {
  const sequence = ++requestSequence
  loading.value = true
  errorMessage.value = null
  try {
    const result = await props.load({
      page: page.value,
      size: size.value,
      sortBy: sortBy.value,
      sortOrder: sortOrder.value,
    })
    if (sequence !== requestSequence) return
    rows.value = result.list
    total.value = result.total
    loaded.value = true
    // Deleting the last row of a page may leave the current page past the end.
    if (result.list.length === 0 && result.total > 0 && page.value > 1) {
      page.value = Math.max(1, Math.ceil(result.total / size.value))
      await fetchPage()
    }
  } catch (cause) {
    if (sequence !== requestSequence) return
    rows.value = []
    total.value = 0
    errorMessage.value = cause instanceof Error ? cause.message : '加载失败，请稍后重试'
  } finally {
    if (sequence === requestSequence) loading.value = false
  }
}

function search(): Promise<void> {
  page.value = 1
  return fetchPage()
}

function reload(resetToFirst = false): Promise<void> {
  if (resetToFirst) page.value = 1
  return fetchPage()
}

function clearSelection(): void {
  tableRef.value?.clearSelection()
  selection.value = []
}

function getSelection(): T[] {
  return selection.value
}

function handlePageChange(value: number): void {
  page.value = value
  void fetchPage()
}

function handleSizeChange(value: number): void {
  size.value = value
  page.value = 1
  void fetchPage()
}

function handleSortChange(payload: { prop?: string | null; order?: string | null }): void {
  if (!payload.order || !payload.prop) {
    sortBy.value = undefined
    sortOrder.value = undefined
  } else {
    sortBy.value = payload.prop
    sortOrder.value = payload.order === 'descending' ? 'desc' : 'asc'
  }
  page.value = 1
  void fetchPage()
}

function handleSelectionChange(selected: T[]): void {
  selection.value = selected
}

function toggleColumn(key: string, visible: boolean): void {
  const next = new Set(hiddenKeys.value)
  if (visible) next.delete(key)
  else next.add(key)
  hiddenKeys.value = next
}

function onColumnCheck(key: string, value: unknown): void {
  toggleColumn(key, Boolean(value))
}

function setDensity(value: string | number | boolean | undefined): void {
  if (value === 'small' || value === 'default' || value === 'large') density.value = value
}

onMounted(() => {
  if (props.immediate) void fetchPage()
})

defineExpose({ search, reload, clearSelection, getSelection, loaded, columns: props.columns })
</script>

<template>
  <div class="pro-table">
    <div class="pro-table__toolbar">
      <div class="pro-table__toolbar-left">
        <slot name="toolbar" />
      </div>
      <div class="pro-table__tools">
        <div class="pro-table__column-wrap">
          <el-button
            size="small"
            data-testid="pro-table-column-settings"
            @click="showColumnSettings = !showColumnSettings"
          >
            列设置
          </el-button>
          <div
            v-if="showColumnSettings"
            class="pro-table__column-panel"
            data-testid="pro-table-column-panel"
          >
            <el-checkbox
              v-for="column in hideableColumns"
              :key="column.key"
              :model-value="!hiddenKeys.has(column.key)"
              :data-testid="`pro-table-col-${column.key}`"
              @change="onColumnCheck(column.key, $event)"
            >
              {{ column.label }}
            </el-checkbox>
          </div>
        </div>
        <el-select
          :model-value="density"
          size="small"
          class="pro-table__density"
          data-testid="pro-table-density"
          aria-label="表格密度"
          style="width: 92px"
          @change="setDensity"
        >
          <el-option label="紧凑" value="small" />
          <el-option label="默认" value="default" />
          <el-option label="宽松" value="large" />
        </el-select>
      </div>
    </div>

    <div v-if="errorMessage" class="pro-table__state" data-testid="pro-table-error">
      <el-icon :size="30" class="pro-table__state-icon"><CircleClose /></el-icon>
      <p class="pro-table__state-title">加载失败</p>
      <p class="pro-table__state-desc">{{ errorMessage }}</p>
      <el-button type="primary" data-testid="pro-table-retry" @click="fetchPage">重试</el-button>
    </div>
    <template v-else>
      <div
        v-if="loading && rows.length === 0"
        class="pro-table__skeleton"
        data-testid="pro-table-skeleton"
      >
        <el-skeleton :rows="6" animated />
      </div>
      <div v-else class="pro-table__table-wrap">
        <el-table
          ref="tableRef"
          :data="rows"
          :row-key="rowKey"
          :size="density"
          border
          stripe
          class="pro-table__table"
          @sort-change="handleSortChange"
          @selection-change="handleSelectionChange"
        >
          <el-table-column v-if="selectable" type="selection" width="46" />
          <template v-for="column in visibleColumns" :key="column.key">
            <el-table-column
              v-if="column.slotName"
              :prop="column.prop ?? column.key"
              :label="column.label"
              :width="column.width"
              :min-width="column.minWidth"
              :sortable="column.sortable ? 'custom' : false"
              :align="column.align ?? 'left'"
            >
              <template #default="scope">
                <slot :name="column.slotName" :row="scope.row as T" :index="scope.$index" />
              </template>
            </el-table-column>
            <el-table-column
              v-else
              :prop="column.prop ?? column.key"
              :label="column.label"
              :width="column.width"
              :min-width="column.minWidth"
              :sortable="column.sortable ? 'custom' : false"
              :align="column.align ?? 'left'"
              :show-overflow-tooltip="column.showOverflowTooltip !== false"
            />
          </template>
          <template #empty>
            <el-empty :description="emptyText" :image-size="72" />
          </template>
        </el-table>
        <div v-if="loading" class="pro-table__mask" data-testid="pro-table-loading">
          <el-icon class="is-loading" :size="26"><Loading /></el-icon>
        </div>
      </div>
    </template>

    <div v-if="!errorMessage && total > 0" class="pro-table__pager">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next, jumper"
        :total="total"
        :page-sizes="pageSizes"
        :current-page="page"
        :page-size="size"
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </div>
  </div>
</template>

<style scoped>
.pro-table {
  position: relative;
  padding: 14px 16px 16px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.pro-table__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 12px;
}

.pro-table__toolbar-left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.pro-table__tools {
  display: flex;
  align-items: center;
  gap: 8px;
}

.pro-table__column-wrap {
  position: relative;
}

.pro-table__column-panel {
  position: absolute;
  top: calc(100% + 6px);
  right: 0;
  z-index: 20;
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 168px;
  max-height: 300px;
  padding: 8px 12px;
  overflow: auto;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 10px;
  background: var(--app-card, #fff);
  box-shadow: 0 12px 32px rgba(15, 23, 42, 0.16);
}

.pro-table__column-panel :deep(.el-checkbox) {
  height: 28px;
}

.pro-table__table-wrap {
  position: relative;
  min-height: 160px;
}

.pro-table__skeleton {
  padding: 12px;
  border: 1px solid var(--app-border, #eef1f6);
  border-radius: 10px;
}

.pro-table__mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-color-primary);
  background: rgba(255, 255, 255, 0.62);
}

html.dark .pro-table__mask {
  background: rgba(15, 23, 42, 0.55);
}

.pro-table__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 42px 16px;
  border: 1px dashed var(--app-border, #e2e8f0);
  border-radius: 10px;
  text-align: center;
}

.pro-table__state-icon {
  color: var(--el-color-danger);
}

.pro-table__state-title {
  margin: 4px 0 0;
  color: var(--app-text, #0f172a);
  font-size: 15px;
  font-weight: 600;
}

.pro-table__state-desc {
  margin: 0 0 8px;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.6;
}

.pro-table__pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
