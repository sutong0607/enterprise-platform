<script setup lang="ts">
import { computed } from 'vue'
import DictTag from '../../../components/DictTag.vue'
import FormRenderer from '../../../components/FormRenderer.vue'
import { formatDateTime } from '../../../utils/format'
import type { WorkflowInstanceDetailView } from '../../../types/workflow'

defineOptions({ name: 'WorkflowInstanceDetail' })

const props = withDefaults(
  defineProps<{ detail: WorkflowInstanceDetailView | null; hideForm?: boolean }>(),
  { hideForm: false },
)

const instance = computed(() => props.detail?.instance ?? null)
const formText = computed(() =>
  props.detail ? JSON.stringify(props.detail.instance.formData ?? {}, null, 2) : '',
)
const variablesText = computed(() =>
  props.detail ? JSON.stringify(props.detail.instance.variables ?? {}, null, 2) : '',
)

const actionLabels: Record<string, string> = {
  APPROVE: '通过',
  REJECT: '驳回',
  TRANSFER: '转交',
  ADD_SIGN: '加签',
  WITHDRAW: '撤回',
  TIMEOUT_REMIND: '超时提醒',
  TIMEOUT_APPROVE: '超时自动通过',
}

const assigneeTypeLabels: Record<string, string> = {
  USER: '指定人',
  ROLE: '角色',
  DEPT_LEADER: '部门负责人',
  STARTER_MANAGER: '发起人上级',
  FORM_FIELD: '表单字段',
  ADD_SIGN: '加签',
  TRANSFER: '转交',
}

const typeLabels: Record<string, string> = {
  START: '开始',
  APPROVAL: '审批',
  CONDITION: '条件网关',
  END: '结束',
}

function actionLabel(action: string): string {
  return actionLabels[action] ?? action
}

function assigneeTypeLabel(type: string): string {
  return assigneeTypeLabels[type] ?? type
}

function typeLabel(type: string): string {
  return typeLabels[type] ?? type
}

function timelineType(status: string): 'primary' | 'success' | 'danger' | 'info' {
  if (status === 'APPROVED') return 'success'
  if (status === 'REJECTED') return 'danger'
  if (status === 'RUNNING') return 'primary'
  return 'info'
}
</script>

<template>
  <div v-if="detail && instance" class="workflow-detail" data-testid="workflow-detail">
    <div class="workflow-detail__head">
      <div>
        <h3 data-testid="workflow-detail-title">{{ instance.title }}</h3>
        <div class="workflow-detail__meta">
          <span>流程：{{ instance.defKey }} v{{ instance.defVersion }}</span>
          <span>业务键：{{ instance.businessKey }}</span>
          <span>发起人：{{ instance.startedByName ?? instance.startedBy }}</span>
        </div>
      </div>
      <DictTag
        dict-type="workflow_status"
        :value="instance.status"
        data-testid="workflow-detail-status"
      />
    </div>

    <el-descriptions :column="2" border size="small" class="workflow-detail__desc">
      <el-descriptions-item label="当前节点">
        {{ instance.currentNodeName ?? '—' }}
        <span v-if="instance.currentNodeKey" class="workflow-detail__muted">
          ({{ instance.currentNodeKey }})
        </span>
      </el-descriptions-item>
      <el-descriptions-item label="发起时间">{{
        formatDateTime(instance.startedAt)
      }}</el-descriptions-item>
      <el-descriptions-item label="结束时间">{{
        formatDateTime(instance.endedAt)
      }}</el-descriptions-item>
      <el-descriptions-item label="业务类型">{{
        instance.businessType ?? '—'
      }}</el-descriptions-item>
    </el-descriptions>

    <div class="workflow-detail__grid">
      <div v-if="!hideForm">
        <h4>
          表单数据
          <span v-if="instance.formKey" class="workflow-detail__muted">
            {{ instance.formKey }} v{{ instance.formVersion }}
          </span>
        </h4>
        <div data-testid="workflow-detail-form">
          <FormRenderer
            v-if="detail.formSchema"
            :schema="detail.formSchema"
            :layout="detail.formLayout"
            :model-value="instance.formData ?? {}"
            readonly
          />
          <pre v-else class="workflow-detail__json">{{ formText }}</pre>
        </div>
      </div>
      <div>
        <h4>流程变量</h4>
        <pre class="workflow-detail__json" data-testid="workflow-detail-variables">{{
          variablesText
        }}</pre>
      </div>
    </div>

    <h4>节点时间线</h4>
    <el-timeline class="workflow-detail__timeline" data-testid="workflow-node-timeline">
      <el-timeline-item
        v-for="node in detail.nodes"
        :key="node.id"
        :type="timelineType(node.status)"
        :timestamp="formatDateTime(node.enteredAt)"
        data-testid="workflow-node-item"
      >
        <div class="workflow-node">
          <strong>{{ node.nodeName }}</strong>
          <el-tag size="small" effect="plain">{{ typeLabel(node.nodeType) }}</el-tag>
          <el-tag size="small" effect="plain" type="info">第 {{ node.visitNo }} 次</el-tag>
          <DictTag dict-type="workflow_status" :value="node.status" />
          <span v-if="node.approveMode" class="workflow-detail__muted">
            {{ node.approveMode === 'ALL' ? '会签' : '或签' }} · {{ node.approveCount }}/{{
              node.requiredCount
            }}
          </span>
          <span v-if="node.branchTarget" class="workflow-detail__muted">
            命中分支 → {{ node.branchTarget }}
          </span>
          <span v-if="node.dueAt" class="workflow-detail__muted"
            >超时时间 {{ formatDateTime(node.dueAt) }}</span
          >
          <span v-if="node.remindedAt" class="workflow-detail__muted"
            >已提醒 {{ formatDateTime(node.remindedAt) }}</span
          >
          <span v-if="node.timeoutAt" class="workflow-detail__muted"
            >自动通过 {{ formatDateTime(node.timeoutAt) }}</span
          >
        </div>
      </el-timeline-item>
    </el-timeline>

    <h4>审批任务</h4>
    <el-table :data="detail.tasks" size="small" row-key="id" data-testid="workflow-task-table">
      <el-table-column prop="nodeName" label="节点" min-width="120" />
      <el-table-column label="处理人" min-width="120">
        <template #default="{ row }">{{ row.assigneeName ?? row.assigneeId }}</template>
      </el-table-column>
      <el-table-column label="来源" width="96">
        <template #default="{ row }">{{ assigneeTypeLabel(row.assigneeType) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="92">
        <template #default="{ row }"
          ><DictTag dict-type="workflow_task_status" :value="row.status"
        /></template>
      </el-table-column>
      <el-table-column label="创建" width="160">
        <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="完成" width="160">
        <template #default="{ row }">{{ formatDateTime(row.finishedAt) }}</template>
      </el-table-column>
    </el-table>

    <h4>流转记录</h4>
    <el-table :data="detail.records" size="small" row-key="id" data-testid="workflow-record-table">
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column prop="nodeName" label="节点" min-width="110" />
      <el-table-column label="动作" width="110">
        <template #default="{ row }">{{ actionLabel(row.action) }}</template>
      </el-table-column>
      <el-table-column label="操作人" width="120">
        <template #default="{ row }">{{ row.operatorName ?? row.operatorId }}</template>
      </el-table-column>
      <el-table-column prop="comment" label="意见 / 说明" min-width="180" />
    </el-table>
    <div v-if="detail.records.length === 0" class="workflow-detail__empty">暂无流转记录</div>
  </div>
  <el-skeleton v-else :rows="6" animated />
</template>

<style scoped>
.workflow-detail {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.workflow-detail__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.workflow-detail__head h3 {
  margin: 0 0 6px;
  font-size: 18px;
}

.workflow-detail__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.workflow-detail__muted {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.workflow-detail__grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.workflow-detail__grid h4,
.workflow-detail h4 {
  margin: 10px 0 6px;
  font-size: 13px;
}

.workflow-detail__json {
  max-height: 150px;
  margin: 0;
  padding: 8px;
  overflow: auto;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-word;
}

.workflow-detail__timeline {
  padding-left: 4px;
}

.workflow-node {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}

.workflow-detail__empty {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
  text-align: center;
}
</style>
