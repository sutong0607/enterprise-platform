<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import { getOpportunityBoard, moveOpportunityStage } from '../../../api/crm'
import { notifySuccess } from '../../../utils/notify'
import { formatDateTime } from '../../../utils/format'
import { useAuthStore } from '../../../stores/auth'
import type { BoardView, OpportunityView } from '../../../types/crm'
import { useCrmOptions } from '../useCrmOptions'

defineOptions({ name: 'CrmOpportunityBoardView' })

const router = useRouter()
const auth = useAuthStore()
const { users, load: loadOptions } = useCrmOptions()
const board = ref<BoardView | null>(null)
const loading = ref(false)
const movingId = ref('')
const draggingId = ref('')
const dragOverStage = ref('')
const canMove = ref(auth.hasPerm('crm:opportunity:stage'))

const filters = reactive({ keyword: '', ownerId: '', status: '' })

async function loadBoard(): Promise<void> {
  loading.value = true
  try {
    board.value = await getOpportunityBoard({
      keyword: filters.keyword.trim() || undefined,
      ownerId: filters.ownerId || undefined,
      status: filters.status || undefined,
    })
  } catch {
    board.value = null
  } finally {
    loading.value = false
  }
}

async function resetFilters(): Promise<void> {
  filters.keyword = ''
  filters.ownerId = ''
  filters.status = ''
  await loadBoard()
}

function displayAmount(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '0'
  const numberValue = Number(value)
  if (!Number.isFinite(numberValue)) return String(value)
  return numberValue.toLocaleString('zh-CN', { minimumFractionDigits: 0, maximumFractionDigits: 0 })
}

function findOpportunity(id: string): OpportunityView | undefined {
  for (const stage of board.value?.stages ?? []) {
    const found = stage.items.find((item) => item.id === id)
    if (found) return found
  }
  return undefined
}

function onDragStart(event: DragEvent, row: OpportunityView): void {
  draggingId.value = row.id
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    event.dataTransfer.setData('text/plain', row.id)
  }
}

function onDragEnd(): void {
  draggingId.value = ''
  dragOverStage.value = ''
}

function onDragOver(event: DragEvent, stage: string): void {
  event.preventDefault()
  dragOverStage.value = stage
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
}

function onDragLeave(stage: string): void {
  if (dragOverStage.value === stage) dragOverStage.value = ''
}

async function onDrop(event: DragEvent, targetStage: string): Promise<void> {
  event.preventDefault()
  const id = draggingId.value || event.dataTransfer?.getData('text/plain') || ''
  dragOverStage.value = ''
  draggingId.value = ''
  if (!id) return
  const item = findOpportunity(id)
  if (!item || item.stage === targetStage) return
  if (!canMove.value) {
    ElMessage.warning('缺少 crm:opportunity:stage 权限，无法流转阶段')
    return
  }
  if (item.status !== 'OPEN') {
    ElMessage.warning('已结束的商机不可再变更阶段')
    return
  }
  movingId.value = id
  try {
    await moveOpportunityStage(id, { stage: targetStage, remark: '看板拖拽流转' })
    notifySuccess(`已流转到「${targetStage}」`)
    await loadBoard()
  } catch {
    // error toast handled by the http layer
  } finally {
    movingId.value = ''
  }
}

onMounted(() => {
  void loadOptions()
  void loadBoard()
})
</script>

<template>
  <div class="admin-page crm-board-page">
    <header class="admin-page__head">
      <div>
        <h1>商机看板</h1>
        <p>按阶段分组展示商机数量与金额；拖拽卡片到其它阶段即调用阶段流转接口并记录日志。</p>
      </div>
      <div class="crm-board-head__actions">
        <el-button data-testid="crm-board-list-link" @click="router.push('/crm/opportunity')"
          >商机列表</el-button
        >
        <el-button type="primary" @click="loadBoard">刷新</el-button>
      </div>
    </header>

    <div class="crm-board-filters">
      <el-input
        v-model="filters.keyword"
        placeholder="商机名称 / 编号"
        clearable
        style="width: 220px"
        data-testid="crm-board-keyword"
        @keyup.enter="loadBoard"
      />
      <el-select
        v-model="filters.ownerId"
        placeholder="全部负责人"
        clearable
        filterable
        style="width: 160px"
      >
        <el-option v-for="user in users" :key="user.id" :label="user.name" :value="user.id" />
      </el-select>
      <DictSelect
        v-model="filters.status"
        dict-type="crm_opportunity_status"
        placeholder="全部状态"
      />
      <el-button type="primary" data-testid="crm-board-search" @click="loadBoard">查询</el-button>
      <el-button data-testid="crm-board-reset" @click="resetFilters">重置</el-button>
    </div>

    <div v-loading="loading" class="crm-board" data-testid="crm-board">
      <div
        v-for="column in board?.stages ?? []"
        :key="column.stage"
        class="crm-board__column"
        :class="{ 'is-drag-over': dragOverStage === column.stage }"
        :data-testid="`crm-board-column-${column.stage}`"
        @dragover="onDragOver($event, column.stage)"
        @dragleave="onDragLeave(column.stage)"
        @drop="onDrop($event, column.stage)"
      >
        <div class="crm-board__column-head">
          <DictTag dict-type="crm_opportunity_stage" :value="column.stage" />
          <span class="crm-board__count" :data-testid="`crm-board-count-${column.stage}`">
            {{ column.count }}
          </span>
          <span class="crm-board__sum">¥{{ displayAmount(column.amountSum) }}</span>
        </div>
        <div class="crm-board__cards">
          <div
            v-for="item in column.items"
            :key="item.id"
            class="crm-board__card"
            :class="{ 'is-dragging': draggingId === item.id, 'is-moving': movingId === item.id }"
            :draggable="canMove && item.status === 'OPEN'"
            :data-testid="`crm-board-card-${item.id}`"
            :data-stage="item.stage"
            @dragstart="onDragStart($event, item)"
            @dragend="onDragEnd"
          >
            <div class="crm-board__card-title">{{ item.opportunityName }}</div>
            <div class="crm-board__card-meta">{{ item.customerName ?? '—' }}</div>
            <div class="crm-board__card-row">
              <span class="crm-board__amount">¥{{ displayAmount(item.amount) }}</span>
              <span>{{ item.winRate }}%</span>
            </div>
            <div class="crm-board__card-row crm-board__card-row--muted">
              <span>{{ item.ownerName ?? '—' }}</span>
              <span>{{ formatDateTime(item.expectedCloseAt) }}</span>
            </div>
            <div v-if="item.approvalStatus" class="crm-board__card-row crm-board__card-row--muted">
              <span>审批</span>
              <DictTag dict-type="workflow_status" :value="item.approvalStatus" />
            </div>
          </div>
          <el-empty v-if="column.items.length === 0" description="暂无商机" :image-size="42" />
        </div>
      </div>
      <el-empty v-if="!board && !loading" description="暂无看板数据" />
    </div>

    <p v-if="board" class="crm-board__totals" data-testid="crm-board-totals">
      共 {{ board.totalCount }} 个商机 · 预计金额合计 ¥{{ displayAmount(board.totalAmount) }}
    </p>
  </div>
</template>

<style scoped>
.admin-page__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.admin-page__head h1 {
  margin: 0;
  color: var(--app-text, #0f172a);
  font-size: 24px;
  letter-spacing: -0.02em;
}

.admin-page__head p {
  margin: 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.crm-board-head__actions {
  display: flex;
  gap: 8px;
}

.crm-board-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 12px 14px;
  margin-bottom: 14px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.crm-board {
  display: grid;
  grid-template-columns: repeat(6, minmax(210px, 1fr));
  gap: 12px;
  overflow-x: auto;
  padding-bottom: 4px;
  min-height: 220px;
}

.crm-board__column {
  display: flex;
  flex-direction: column;
  min-width: 210px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 12px;
  background: var(--app-card, #f8fafc);
  transition:
    border-color 0.15s,
    background 0.15s;
}

.crm-board__column.is-drag-over {
  border-color: var(--el-color-primary, #409eff);
  background: var(--el-color-primary-light-9, #edf5ff);
}

.crm-board__column-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--app-border, #e5e9f1);
  font-size: 13px;
}

.crm-board__count {
  font-weight: 600;
}

.crm-board__sum {
  margin-left: auto;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.crm-board__cards {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  min-height: 110px;
}

.crm-board__card {
  padding: 10px 12px;
  border: 1px solid var(--app-border, #dbe3ef);
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
  cursor: grab;
  user-select: none;
}

.crm-board__card[draggable='true']:hover {
  border-color: var(--el-color-primary, #409eff);
}

.crm-board__card.is-dragging {
  opacity: 0.5;
}

.crm-board__card.is-moving {
  pointer-events: none;
  opacity: 0.7;
}

.crm-board__card-title {
  font-weight: 600;
  font-size: 13px;
  line-height: 1.45;
}

.crm-board__card-meta {
  margin: 4px 0 8px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.crm-board__card-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  margin-top: 4px;
}

.crm-board__card-row--muted {
  color: var(--app-text-muted, #64748b);
}

.crm-board__amount {
  color: var(--el-color-primary, #2563eb);
  font-weight: 600;
}

.crm-board__totals {
  margin: 10px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
}
</style>
