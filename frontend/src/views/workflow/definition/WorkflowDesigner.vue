<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { Graph, Shape, type Edge, type Node } from '@antv/x6'
import { ElMessage } from 'element-plus'
import type {
  WorkflowApproverRule,
  WorkflowDefinitionModel,
  WorkflowEdgeModel,
  WorkflowNodeModel,
} from '../../../types/workflow'

defineOptions({ name: 'WorkflowDesigner' })

const props = withDefaults(defineProps<{ initial?: WorkflowDefinitionModel | null }>(), {
  initial: null,
})

const containerRef = ref<HTMLDivElement>()
let graph: Graph | null = null

const selectedKind = ref<'node' | 'edge' | null>(null)
const selectedId = ref<string | null>(null)
const jsonText = ref('')
const settingsState = ref<WorkflowDefinitionModel['settings'] | undefined>(undefined)
let fillingSelection = false

interface NodeFormState {
  key: string
  name: string
  type: string
  approvalMode: string
  approverType: string
  userIdsText: string
  roleCode: string
  deptId: string
  field: string
  timeoutSeconds: number | undefined
  timeoutAction: string
  rejectPolicy: string
}

const nodeForm = reactive<NodeFormState>({
  key: '',
  name: '',
  type: 'APPROVAL',
  approvalMode: 'ALL',
  approverType: 'USER',
  userIdsText: '',
  roleCode: '',
  deptId: '',
  field: '',
  timeoutSeconds: undefined,
  timeoutAction: 'REMIND',
  rejectPolicy: '',
})

const edgeForm = reactive({ from: '', to: '', condition: '' })

const selectedLabel = computed(() => (selectedKind.value === 'node' ? '节点属性' : '连线属性'))

const nodeTypeLabels: Record<string, string> = {
  START: '开始',
  APPROVAL: '审批',
  CONDITION: '条件网关',
  END: '结束',
}

const typeColors: Record<string, { fill: string; stroke: string }> = {
  START: { fill: '#ecfdf5', stroke: '#10b981' },
  APPROVAL: { fill: '#eff6ff', stroke: '#3b82f6' },
  CONDITION: { fill: '#fff7ed', stroke: '#f59e0b' },
  END: { fill: '#f1f5f9', stroke: '#64748b' },
}

function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T
}

function emptyDefinition(): WorkflowDefinitionModel {
  return {
    nodes: [
      { key: 'start', name: '发起', type: 'START' },
      { key: 'end', name: '结束', type: 'END' },
    ],
    edges: [{ from: 'start', to: 'end' }],
    settings: { rejectPolicy: 'TO_STARTER' },
  }
}

function nodePorts(type: string) {
  const circle = { r: 4, magnet: true, stroke: '#3b82f6', fill: '#fff', strokeWidth: 1 }
  const items: Array<{ id: string; group: string }> = []
  if (type !== 'START') items.push({ id: 'in', group: 'in' })
  if (type !== 'END') items.push({ id: 'out', group: 'out' })
  return {
    groups: {
      in: { position: 'left', attrs: { circle } },
      out: { position: 'right', attrs: { circle } },
    },
    items,
  }
}

function nodeAttrs(type: string) {
  const color = typeColors[type] ?? typeColors.APPROVAL
  return {
    body: {
      rx: 10,
      ry: 10,
      fill: color.fill,
      stroke: color.stroke,
      strokeWidth: 1.5,
    },
    label: { fill: '#0f172a', fontSize: 12, fontWeight: 600 },
  }
}

function addNodeToGraph(node: WorkflowNodeModel, x: number, y: number): Node | null {
  if (!graph) return null
  const name = node.name?.trim() || node.key
  try {
    return graph.addNode({
      id: node.key,
      x,
      y,
      width: 160,
      height: 54,
      zIndex: 2,
      label: name,
      data: { node: clone(node) },
      attrs: nodeAttrs(node.type),
      ports: nodePorts(node.type),
    })
  } catch (error) {
    ElMessage.error(`添加节点失败：${error instanceof Error ? error.message : '未知错误'}`)
    return null
  }
}

function addEdgeToGraph(edge: WorkflowEdgeModel) {
  if (!graph) return
  try {
    graph.addEdge({
      zIndex: 1,
      source: { cell: edge.from, port: 'out' },
      target: { cell: edge.to, port: 'in' },
      attrs: {
        line: {
          stroke: '#64748b',
          strokeWidth: 1.5,
          targetMarker: { name: 'block', width: 10, height: 8 },
        },
      },
      data: { condition: edge.condition ?? '' },
      labels: edge.condition
        ? [{ attrs: { label: { text: edge.condition, fontSize: 11, fill: '#334155' } } }]
        : [],
    })
  } catch {
    // Invalid endpoint/port from a hand-edited JSON: leave it to the server-side validator.
  }
}

function computeLayers(nodes: WorkflowNodeModel[], edges: WorkflowEdgeModel[]) {
  const depth = new Map<string, number>()
  for (const node of nodes) depth.set(node.key, 0)
  for (let i = 0; i < nodes.length; i++) {
    let changed = false
    for (const edge of edges) {
      if (!depth.has(edge.from) || !depth.has(edge.to)) continue
      const next = (depth.get(edge.from) ?? 0) + 1
      if (next > (depth.get(edge.to) ?? 0)) {
        depth.set(edge.to, next)
        changed = true
      }
    }
    if (!changed) break
  }
  return depth
}

function renderGraph(model: WorkflowDefinitionModel): void {
  if (!graph) return
  fillingSelection = true
  selectedKind.value = null
  selectedId.value = null
  fillingSelection = false
  graph.clearCells()
  settingsState.value = model.settings ? clone(model.settings) : undefined
  const nodes = model.nodes ?? []
  const edges = model.edges ?? []
  const depth = computeLayers(nodes, edges)
  const layerIndex = new Map<number, number>()
  for (const node of nodes) {
    const layer = depth.get(node.key) ?? 0
    const index = layerIndex.get(layer) ?? 0
    layerIndex.set(layer, index + 1)
    addNodeToGraph(node, 40 + layer * 230, 30 + index * 100)
  }
  for (const edge of edges) addEdgeToGraph(edge)
  syncJson()
}

function syncJson(): void {
  jsonText.value = JSON.stringify(collectDefinition(), null, 2)
}

function collectDefinition(): WorkflowDefinitionModel {
  if (!graph) return { nodes: [], edges: [] }
  const nodes: WorkflowNodeModel[] = graph.getNodes().map((cell) => {
    const data = cell.getData() as { node?: WorkflowNodeModel } | undefined
    const model = data?.node
    if (model) return clone(model)
    return { key: cell.id, name: cell.id, type: 'APPROVAL' }
  })
  const edges: WorkflowEdgeModel[] = []
  for (const cell of graph.getEdges()) {
    const from = cell.getSourceCellId()
    const to = cell.getTargetCellId()
    if (!from || !to) continue
    const data = cell.getData() as { condition?: string } | undefined
    const edge: WorkflowEdgeModel = { from, to }
    const condition = data?.condition?.trim()
    if (condition) edge.condition = condition
    edges.push(edge)
  }
  const result: WorkflowDefinitionModel = { nodes, edges }
  if (settingsState.value) result.settings = clone(settingsState.value)
  return result
}

function nodeFromForm(): WorkflowNodeModel {
  const node: WorkflowNodeModel = {
    key: nodeForm.key,
    name: nodeForm.name.trim() || nodeForm.key,
    type: nodeForm.type,
  }
  if (nodeForm.type === 'APPROVAL') {
    node.approvalMode = nodeForm.approvalMode || 'ALL'
    const rule: WorkflowApproverRule = { type: nodeForm.approverType || 'USER' }
    if (rule.type === 'USER') {
      rule.userIds = nodeForm.userIdsText
        .split(/[,，\s]+/)
        .map((value) => value.trim())
        .filter(Boolean)
    } else if (rule.type === 'ROLE') {
      rule.roleCode = nodeForm.roleCode.trim()
    } else if (rule.type === 'DEPT_LEADER') {
      if (nodeForm.deptId.trim()) rule.deptId = nodeForm.deptId.trim()
    } else if (rule.type === 'FORM_FIELD') {
      rule.field = nodeForm.field.trim()
    }
    node.approver = rule
    if (nodeForm.timeoutSeconds !== undefined && nodeForm.timeoutSeconds !== null) {
      node.timeoutSeconds = Number(nodeForm.timeoutSeconds)
      node.timeoutAction = nodeForm.timeoutAction || 'REMIND'
    }
    if (nodeForm.rejectPolicy) node.rejectPolicy = nodeForm.rejectPolicy
  }
  return node
}

function applyNodeForm(): void {
  if (!graph || selectedKind.value !== 'node' || !selectedId.value) return
  const cell = graph.getCellById(selectedId.value)
  if (!cell || !cell.isNode()) return
  const model = nodeFromForm()
  cell.setData({ node: model }, { overwrite: true })
  cell.setAttrByPath('label/text', model.name || model.key)
  syncJson()
}

function applyEdgeForm(): void {
  if (!graph || selectedKind.value !== 'edge' || !selectedId.value) return
  const cell = graph.getCellById(selectedId.value)
  if (!cell || !cell.isEdge()) return
  const condition = edgeForm.condition.trim()
  cell.setData({ condition }, { overwrite: true })
  setEdgeLabel(cell, condition)
  syncJson()
}

function setEdgeLabel(edge: Edge, condition: string): void {
  edge.setLabels(
    condition ? [{ attrs: { label: { text: condition, fontSize: 11, fill: '#334155' } } }] : [],
  )
}

function fillNodeForm(model: WorkflowNodeModel): void {
  const rule = model.approver ?? { type: 'USER' }
  nodeForm.key = model.key
  nodeForm.name = model.name ?? ''
  nodeForm.type = model.type
  nodeForm.approvalMode = model.approvalMode ?? 'ALL'
  nodeForm.approverType = rule.type ?? 'USER'
  nodeForm.userIdsText = (rule.userIds ?? []).join(',')
  nodeForm.roleCode = rule.roleCode ?? ''
  nodeForm.deptId = rule.deptId ?? ''
  nodeForm.field = rule.field ?? ''
  nodeForm.timeoutSeconds = model.timeoutSeconds ?? undefined
  nodeForm.timeoutAction = model.timeoutAction ?? 'REMIND'
  nodeForm.rejectPolicy = model.rejectPolicy ?? ''
}

function selectNode(node: Node): void {
  fillingSelection = true
  selectedKind.value = 'node'
  selectedId.value = node.id
  const data = node.getData() as { node?: WorkflowNodeModel } | undefined
  fillNodeForm(data?.node ?? { key: node.id, name: node.id, type: 'APPROVAL' })
  void nextTick(() => {
    fillingSelection = false
  })
}

function selectEdge(edge: Edge): void {
  fillingSelection = true
  selectedKind.value = 'edge'
  selectedId.value = edge.id
  edgeForm.from = edge.getSourceCellId() ?? ''
  edgeForm.to = edge.getTargetCellId() ?? ''
  edgeForm.condition = String(
    (edge.getData() as { condition?: string } | undefined)?.condition ?? '',
  )
  void nextTick(() => {
    fillingSelection = false
  })
}

function clearSelection(): void {
  selectedKind.value = null
  selectedId.value = null
}

function addNode(type: 'START' | 'APPROVAL' | 'CONDITION' | 'END'): void {
  if (!graph) return
  const existing = new Set(graph.getNodes().map((node) => node.id))
  if (type === 'START' && existing.has('start')) {
    ElMessage.info('已存在 START 节点')
    return
  }
  let key = type.toLowerCase()
  if (key !== 'start' && key !== 'end') {
    let index = 1
    while (existing.has(`${key}_${index}`)) index += 1
    key = `${key}_${index}`
  } else if (existing.has(key)) {
    let index = 2
    while (existing.has(`${key}_${index}`)) index += 1
    key = `${key}_${index}`
  }
  const node: WorkflowNodeModel = { key, name: nodeTypeLabels[type], type }
  if (type === 'APPROVAL') {
    node.approvalMode = 'ALL'
    node.approver = { type: 'USER', userIds: [] }
  }
  const index = graph.getNodes().length
  const added = addNodeToGraph(node, 40 + Math.floor(index / 4) * 230, 30 + (index % 4) * 100)
  if (added) {
    selectNode(added)
    syncJson()
  }
}

function removeSelected(): void {
  if (!graph || !selectedId.value) return
  const cell = graph.getCellById(selectedId.value)
  if (!cell) return
  if (cell.isNode()) {
    for (const edge of graph.getConnectedEdges(cell)) graph.removeCell(edge)
  }
  graph.removeCell(cell)
  clearSelection()
  syncJson()
}

function applyJson(): void {
  let parsed: unknown
  try {
    parsed = JSON.parse(jsonText.value)
  } catch {
    ElMessage.error('JSON 不是合法格式')
    return
  }
  if (typeof parsed !== 'object' || parsed === null) {
    ElMessage.error('流程定义必须是 JSON 对象')
    return
  }
  const model = parsed as WorkflowDefinitionModel
  if (!Array.isArray(model.nodes) || !Array.isArray(model.edges)) {
    ElMessage.error('流程定义必须包含 nodes 与 edges 数组')
    return
  }
  renderGraph(model)
  ElMessage.success('已应用 JSON 到画布（保存后提交校验）')
}

function resetJson(): void {
  syncJson()
}

function getDefinition(): WorkflowDefinitionModel {
  if (selectedKind.value === 'node') applyNodeForm()
  if (selectedKind.value === 'edge') applyEdgeForm()
  return collectDefinition()
}

function setDefinition(model: WorkflowDefinitionModel): void {
  jsonText.value = JSON.stringify(model, null, 2)
  if (graph) renderGraph(model)
}

function buildGraph(): void {
  if (!containerRef.value) return
  graph = new Graph({
    container: containerRef.value,
    // X6 writes its size as inline width/height from the container at construction time. Inside
    // an el-dialog the container height can still be 0 during the open transition, so pass an
    // explicit size (and keep it in sync on window resize).
    width: containerRef.value.clientWidth || 1000,
    height: 560,
    grid: { size: 10, visible: true, type: 'dot', args: { color: '#cbd5e1' } },
    panning: true,
    mousewheel: true,
    connecting: {
      router: 'manhattan',
      connector: { name: 'rounded', args: { radius: 8 } },
      anchor: 'center',
      connectionPoint: 'anchor',
      allowBlank: false,
      allowMulti: true,
      snap: { radius: 20 },
      createEdge() {
        return new Shape.Edge({
          zIndex: 1,
          attrs: {
            line: {
              stroke: '#64748b',
              strokeWidth: 1.5,
              targetMarker: { name: 'block', width: 10, height: 8 },
            },
          },
        })
      },
    },
  })
  graph.on('node:click', ({ node }) => selectNode(node))
  graph.on('edge:click', ({ edge }) => selectEdge(edge))
  graph.on('blank:click', () => clearSelection())
  graph.on('edge:connected', ({ edge, isNew }) => {
    if (!isNew) return
    const from = edge.getSourceCellId()
    const to = edge.getTargetCellId()
    if (!from || !to) return
    if (from === to) {
      graph?.removeCell(edge)
      ElMessage.warning('不允许自环连线')
      return
    }
    edge.setData({ condition: '' }, { overwrite: true })
    selectEdge(edge)
    syncJson()
  })
  graph.on('node:mouseleave', ({ node }) => {
    // no-op: kept for future hover highlighting
    void node
  })
  const initial = props.initial ?? emptyDefinition()
  jsonText.value = JSON.stringify(initial, null, 2)
  renderGraph(initial)
}

watch(
  () => nodeForm,
  () => {
    if (!fillingSelection) applyNodeForm()
  },
  { deep: true },
)

watch(
  () => edgeForm,
  () => {
    if (!fillingSelection) applyEdgeForm()
  },
  { deep: true },
)

onMounted(() => {
  buildGraph()
  window.addEventListener('resize', onResize)
})

function onResize(): void {
  if (graph && containerRef.value) graph.resize(containerRef.value.clientWidth, 560)
}

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  graph?.dispose()
  graph = null
})

defineExpose({ getDefinition, setDefinition, applyJson, addNode, removeSelected })
</script>

<template>
  <div class="designer" data-testid="workflow-designer">
    <div class="designer__toolbar">
      <el-button size="small" data-testid="designer-add-start" @click="addNode('START')"
        >+ 开始</el-button
      >
      <el-button size="small" data-testid="designer-add-approval" @click="addNode('APPROVAL')"
        >+ 审批</el-button
      >
      <el-button size="small" data-testid="designer-add-condition" @click="addNode('CONDITION')"
        >+ 条件网关</el-button
      >
      <el-button size="small" data-testid="designer-add-end" @click="addNode('END')"
        >+ 结束</el-button
      >
      <el-button
        size="small"
        type="danger"
        plain
        :disabled="!selectedId"
        data-testid="designer-delete"
        @click="removeSelected"
      >
        删除选中
      </el-button>
      <span class="designer__hint">从节点右侧圆点拖到目标节点左侧圆点即可连线；节点可拖拽。</span>
    </div>

    <div class="designer__body">
      <div ref="containerRef" class="designer__canvas" data-testid="designer-canvas"></div>

      <aside class="designer__panel">
        <div class="designer__panel-title">{{ selectedLabel }}</div>
        <template v-if="selectedKind === 'node'">
          <el-form label-position="top" size="small">
            <el-form-item label="节点 key（只读）">
              <el-input :model-value="nodeForm.key" disabled data-testid="designer-node-key" />
            </el-form-item>
            <el-form-item label="节点名称">
              <el-input v-model="nodeForm.name" maxlength="128" data-testid="designer-node-name" />
            </el-form-item>
            <el-form-item label="节点类型">
              <el-input :model-value="nodeTypeLabels[nodeForm.type] ?? nodeForm.type" disabled />
            </el-form-item>
            <template v-if="nodeForm.type === 'APPROVAL'">
              <el-form-item label="审批方式">
                <el-select
                  v-model="nodeForm.approvalMode"
                  data-testid="designer-mode"
                  style="width: 100%"
                >
                  <el-option label="会签（ALL，全部通过才前进）" value="ALL" />
                  <el-option label="或签（ANY，一人通过即前进）" value="ANY" />
                </el-select>
              </el-form-item>
              <el-form-item label="审批人规则">
                <el-select
                  v-model="nodeForm.approverType"
                  data-testid="designer-approver-type"
                  style="width: 100%"
                >
                  <el-option label="指定人 (USER)" value="USER" />
                  <el-option label="角色 (ROLE)" value="ROLE" />
                  <el-option label="部门负责人 (DEPT_LEADER)" value="DEPT_LEADER" />
                  <el-option label="发起人上级 (STARTER_MANAGER)" value="STARTER_MANAGER" />
                  <el-option label="表单字段 (FORM_FIELD)" value="FORM_FIELD" />
                </el-select>
              </el-form-item>
              <el-form-item
                v-if="nodeForm.approverType === 'USER'"
                label="用户 ID 列表（逗号分隔）"
              >
                <el-input
                  v-model="nodeForm.userIdsText"
                  placeholder="1,2,3"
                  data-testid="designer-user-ids"
                />
              </el-form-item>
              <el-form-item v-if="nodeForm.approverType === 'ROLE'" label="角色编码 roleCode">
                <el-input
                  v-model="nodeForm.roleCode"
                  placeholder="例如 MANAGER"
                  data-testid="designer-role-code"
                />
              </el-form-item>
              <el-form-item
                v-if="nodeForm.approverType === 'DEPT_LEADER'"
                label="部门 ID（留空=发起人部门）"
              >
                <el-input
                  v-model="nodeForm.deptId"
                  placeholder="可选"
                  data-testid="designer-dept-id"
                />
              </el-form-item>
              <el-form-item v-if="nodeForm.approverType === 'FORM_FIELD'" label="表单字段名">
                <el-input
                  v-model="nodeForm.field"
                  placeholder="例如 approverId"
                  data-testid="designer-field"
                />
              </el-form-item>
              <el-form-item label="超时秒数（留空=不超时）">
                <el-input-number
                  v-model="nodeForm.timeoutSeconds"
                  :min="1"
                  :max="2592000"
                  :controls="false"
                  style="width: 100%"
                  data-testid="designer-timeout-seconds"
                />
              </el-form-item>
              <el-form-item v-if="nodeForm.timeoutSeconds" label="超时动作">
                <el-select
                  v-model="nodeForm.timeoutAction"
                  data-testid="designer-timeout-action"
                  style="width: 100%"
                >
                  <el-option label="站内信提醒 (REMIND)" value="REMIND" />
                  <el-option label="自动通过并流转 (AUTO_APPROVE)" value="AUTO_APPROVE" />
                </el-select>
              </el-form-item>
              <el-form-item label="驳回策略（留空继承全局）">
                <el-select
                  v-model="nodeForm.rejectPolicy"
                  placeholder="继承 settings.rejectPolicy"
                  clearable
                  data-testid="designer-reject-policy"
                  style="width: 100%"
                >
                  <el-option label="退回发起人 (TO_STARTER)" value="TO_STARTER" />
                  <el-option label="退回上一节点 (TO_PREVIOUS)" value="TO_PREVIOUS" />
                </el-select>
              </el-form-item>
            </template>
            <p v-if="nodeForm.type === 'CONDITION'" class="designer__note">
              条件网关的逻辑在连线属性里配置：每条出边填 condition 表达式，不带 condition
              的一条为默认边。
            </p>
          </el-form>
        </template>
        <template v-else-if="selectedKind === 'edge'">
          <el-form label-position="top" size="small">
            <el-form-item label="起点 → 终点">
              <el-input :model-value="`${edgeForm.from} → ${edgeForm.to}`" disabled />
            </el-form-item>
            <el-form-item label="条件表达式（仅条件网关出边可填）">
              <el-input
                v-model="edgeForm.condition"
                type="textarea"
                :rows="3"
                placeholder="例如 $amount >= 1000"
                data-testid="designer-edge-condition"
              />
            </el-form-item>
            <p class="designer__note">
              支持
              $变量、$form.xxx、数字/字符串/布尔字面量、比较、&&、||、!、算术与括号；不允许函数调用。
            </p>
          </el-form>
        </template>
        <div v-else class="designer__empty">点击画布中的节点或连线查看并编辑属性。</div>

        <div class="designer__json">
          <div class="designer__json-head">
            <strong>JSON 编辑</strong>
            <el-button size="small" link @click="resetJson">从画布同步</el-button>
            <el-button
              size="small"
              link
              type="primary"
              data-testid="designer-apply-json"
              @click="applyJson"
              >应用到画布</el-button
            >
          </div>
          <el-input v-model="jsonText" type="textarea" :rows="9" data-testid="designer-json" />
        </div>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.designer {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.designer__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.designer__hint {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.designer__body {
  display: flex;
  gap: 10px;
  min-height: 540px;
}

.designer__canvas {
  flex: 1;
  min-width: 0;
  height: 560px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 8px;
  overflow: hidden;
}

.designer__panel {
  display: flex;
  flex-direction: column;
  width: 320px;
  max-height: 560px;
  padding: 10px;
  overflow-y: auto;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 8px;
  background: var(--app-card, #fff);
}

.designer__panel-title {
  margin-bottom: 8px;
  font-weight: 650;
}

.designer__empty,
.designer__note {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  line-height: 1.6;
}

.designer__json {
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid var(--app-border, #e2e8f0);
}

.designer__json-head {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 4px;
  font-size: 12px;
}
</style>
