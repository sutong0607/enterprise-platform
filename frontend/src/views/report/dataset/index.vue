<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import ProTable from '../../../components/ProTable.vue'
import {
  createDataset,
  deleteDataset,
  exportReportExcel,
  exportReportPdf,
  getDataset,
  getDatasetRules,
  getReportOptions,
  listDatasets,
  saveDatasetRules,
  testRunDataset,
  updateDataset,
} from '../../../api/report'
import { saveBlob } from '../../../utils/download'
import { formatDateTime } from '../../../utils/format'
import type {
  DatasetRuleItem,
  DatasetRunResult,
  DatasetView,
  ReportFieldDef,
  ReportOptionRole,
  ReportParamDef,
  RuleType,
} from '../../../types/report'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'ReportDatasetView' })

const tableRef = ref()
const keyword = ref('')

const columns: ProTableColumn[] = [
  { key: 'datasetName', prop: 'datasetName', label: '数据集', minWidth: 190 },
  { key: 'description', label: '说明', minWidth: 160, slotName: 'description' },
  { key: 'limits', label: '超时 / 行上限 / 缓存', width: 210, slotName: 'limits' },
  { key: 'updatedAt', label: '更新时间', width: 180, slotName: 'updatedAt' },
  {
    key: 'actions',
    label: '操作',
    width: 380,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadDatasets(query: ProTableQuery): Promise<ProTableResult<DatasetView>> {
  return listDatasets({
    page: query.page,
    size: query.size,
    keyword: keyword.value.trim() || undefined,
  })
}

async function refresh(): Promise<void> {
  await tableRef.value?.search()
}

// ------------------------------------------------------------------ create / edit

interface DatasetForm {
  datasetName: string
  description: string
  sqlTemplate: string
  timeoutSeconds: number
  maxRows: number
  cacheSeconds: number
  params: ReportParamDef[]
  fields: ReportFieldDef[]
}

const editVisible = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)
const form = reactive<DatasetForm>({
  datasetName: '',
  description: '',
  sqlTemplate: '',
  timeoutSeconds: 15,
  maxRows: 1000,
  cacheSeconds: 0,
  params: [],
  fields: [],
})

function resetForm(): void {
  form.datasetName = ''
  form.description = ''
  form.sqlTemplate = ''
  form.timeoutSeconds = 15
  form.maxRows = 1000
  form.cacheSeconds = 0
  form.params = []
  form.fields = []
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  editVisible.value = true
}

async function openEdit(row: DatasetView): Promise<void> {
  try {
    const detail = await getDataset(row.id)
    const ds = detail.dataset
    editingId.value = ds.id
    form.datasetName = ds.datasetName
    form.description = ds.description ?? ''
    form.sqlTemplate = ds.sqlTemplate
    form.timeoutSeconds = ds.timeoutSeconds
    form.maxRows = ds.maxRows
    form.cacheSeconds = ds.cacheSeconds
    form.params = ds.params.map((p) => ({ ...p, defaultValue: p.defaultValue ?? null }))
    form.fields = ds.fields.map((f) => ({ ...f }))
    editVisible.value = true
  } catch {
    /* error toast handled by the request layer */
  }
}

function addParam(): void {
  form.params.push({ name: '', label: '', type: 'STRING', defaultValue: null, required: false })
}

function addField(): void {
  form.fields.push({ name: '', label: '', type: 'STRING' })
}

function payloadFromForm(): {
  datasetName: string
  description: string | null
  sqlTemplate: string
  params: ReportParamDef[]
  fields: ReportFieldDef[]
  timeoutSeconds: number
  maxRows: number
  cacheSeconds: number
} {
  return {
    datasetName: form.datasetName.trim(),
    description: form.description.trim() || null,
    sqlTemplate: form.sqlTemplate,
    params: form.params
      .filter((p) => p.name.trim() !== '')
      .map((p) => ({
        name: p.name.trim(),
        label: p.label.trim() || p.name.trim(),
        type: p.type,
        defaultValue: p.defaultValue && p.defaultValue.trim() !== '' ? p.defaultValue : null,
        required: Boolean(p.required),
      })),
    fields: form.fields
      .filter((f) => f.name.trim() !== '')
      .map((f) => ({
        name: f.name.trim(),
        label: f.label.trim() || f.name.trim(),
        type: f.type,
      })),
    timeoutSeconds: form.timeoutSeconds,
    maxRows: form.maxRows,
    cacheSeconds: form.cacheSeconds,
  }
}

async function submitEdit(): Promise<void> {
  if (saving.value) return
  saving.value = true
  try {
    const payload = payloadFromForm()
    if (editingId.value) {
      await updateDataset(editingId.value, payload)
      ElMessage.success('数据集已更新')
    } else {
      await createDataset(payload)
      ElMessage.success('数据集已创建')
    }
    editVisible.value = false
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  } finally {
    saving.value = false
  }
}

async function removeDataset(row: DatasetView): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除数据集「${row.datasetName}」？`, '删除确认', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteDataset(row.id)
    ElMessage.success('已删除')
    await refresh()
  } catch {
    /* error toast handled by the request layer */
  }
}

// ------------------------------------------------------------------ test-run

const runVisible = ref(false)
const runDataset = ref<DatasetView | null>(null)
const runValues = reactive<Record<string, string>>({})
const runResult = ref<DatasetRunResult | null>(null)
const runError = ref('')
const running = ref(false)

async function openRun(row: DatasetView): Promise<void> {
  try {
    const detail = await getDataset(row.id)
    runDataset.value = detail.dataset
    for (const key of Object.keys(runValues)) delete runValues[key]
    for (const param of detail.dataset.params) {
      runValues[param.name] = param.defaultValue ?? ''
    }
    runResult.value = null
    runError.value = ''
    runVisible.value = true
  } catch {
    /* error toast handled by the request layer */
  }
}

async function executeRun(): Promise<void> {
  if (!runDataset.value || running.value) return
  running.value = true
  runError.value = ''
  try {
    const params: Record<string, unknown> = {}
    for (const param of runDataset.value.params) {
      params[param.name] = runValues[param.name] ?? ''
    }
    runResult.value = await testRunDataset(runDataset.value.id, params)
  } catch (cause) {
    runResult.value = null
    runError.value = cause instanceof Error ? cause.message : '运行失败'
  } finally {
    running.value = false
  }
}

// ------------------------------------------------------------------ rules

interface RuleDraft {
  roleId: string
  ruleType: RuleType
  rowColumn: string
  filterExpr: string
  hiddenText: string
}

const rulesVisible = ref(false)
const rulesDataset = ref<DatasetView | null>(null)
const rulesLoading = ref(false)
const rulesSaving = ref(false)
const rulesRows = ref<RuleDraft[]>([])
const roleOptions = ref<ReportOptionRole[]>([])

async function openRules(row: DatasetView): Promise<void> {
  rulesDataset.value = row
  rulesVisible.value = true
  rulesLoading.value = true
  rulesRows.value = []
  try {
    const [rules, options] = await Promise.all([getDatasetRules(row.id), getReportOptions()])
    roleOptions.value = options.roles
    rulesRows.value = rules.map((rule) => ({
      roleId: rule.roleId,
      ruleType: rule.ruleType,
      rowColumn: rule.rowColumn ?? '',
      filterExpr: rule.filterExpr ?? '',
      hiddenText: rule.hiddenColumns.join(', '),
    }))
  } catch {
    /* error toast handled by the request layer */
  } finally {
    rulesLoading.value = false
  }
}

function addRule(): void {
  const used = new Set(rulesRows.value.map((r) => r.roleId))
  const nextRole = roleOptions.value.find((role) => !used.has(role.id)) ?? roleOptions.value[0]
  rulesRows.value.push({
    roleId: nextRole?.id ?? '',
    ruleType: 'ALL',
    rowColumn: '',
    filterExpr: '',
    hiddenText: '',
  })
}

function removeRule(index: number): void {
  rulesRows.value.splice(index, 1)
}

function roleName(roleId: string): string {
  return roleOptions.value.find((role) => role.id === roleId)?.name ?? roleId
}

async function submitRules(): Promise<void> {
  if (!rulesDataset.value || rulesSaving.value) return
  rulesSaving.value = true
  try {
    const payload: DatasetRuleItem[] = rulesRows.value.map((row) => ({
      roleId: row.roleId,
      ruleType: row.ruleType,
      rowColumn: row.ruleType === 'SELF' || row.ruleType === 'DEPT' ? row.rowColumn.trim() : null,
      filterExpr: row.ruleType === 'CUSTOM' ? row.filterExpr.trim() : null,
      hiddenColumns: row.hiddenText
        .split(',')
        .map((item) => item.trim())
        .filter((item) => item !== ''),
    }))
    await saveDatasetRules(rulesDataset.value.id, payload)
    ElMessage.success('行列权限已保存')
    rulesVisible.value = false
  } catch {
    /* error toast handled by the request layer */
  } finally {
    rulesSaving.value = false
  }
}

// ------------------------------------------------------------------ export

const exporting = ref('')

async function exportDataset(row: DatasetView, format: 'excel' | 'pdf'): Promise<void> {
  exporting.value = `${row.id}-${format}`
  try {
    const payload = { targetType: 'DATASET' as const, targetId: row.id, params: {} }
    const blob =
      format === 'excel' ? await exportReportExcel(payload) : await exportReportPdf(payload)
    saveBlob(blob, `dataset-${row.id}.${format === 'excel' ? 'xlsx' : 'pdf'}`)
    ElMessage.success('已开始下载导出文件')
  } catch {
    /* error toast handled by the request layer */
  } finally {
    exporting.value = ''
  }
}

onMounted(() => {
  void refresh()
})
</script>

<template>
  <div class="report-dataset" data-testid="report-dataset-page">
    <div class="toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索数据集名称 / 说明"
        clearable
        style="width: 260px"
        data-testid="dataset-keyword"
        @keyup.enter="refresh"
      />
      <el-button data-testid="dataset-search" @click="refresh">查询</el-button>
      <div class="spacer" />
      <el-button
        v-auth="'rpt:dataset:create'"
        type="primary"
        data-testid="dataset-create"
        @click="openCreate"
      >
        新增数据集
      </el-button>
    </div>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadDatasets"
      row-key="id"
      :page-sizes="[10, 20, 50]"
      data-testid="report-dataset-table"
    >
      <template #description="{ row }">{{ row.description || '-' }}</template>
      <template #limits="{ row }">
        {{ row.timeoutSeconds }}s / {{ row.maxRows }} 行 / {{ row.cacheSeconds }}s
      </template>
      <template #updatedAt="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      <template #actions="{ row }">
        <el-button
          link
          type="primary"
          data-testid="dataset-run"
          :data-row-id="row && row.id"
          @click="openRun(row)"
          >测试运行</el-button
        >
        <el-button
          v-auth="'rpt:dataset:update'"
          link
          type="primary"
          data-testid="dataset-edit"
          :data-row-id="row && row.id"
          @click="openEdit(row)"
          >编辑</el-button
        >
        <el-button
          v-auth="'rpt:dataset:rule'"
          link
          type="primary"
          data-testid="dataset-rules"
          :data-row-id="row && row.id"
          @click="openRules(row)"
          >行列权限</el-button
        >
        <el-button
          v-auth="'rpt:export:excel'"
          link
          type="primary"
          :loading="exporting === `${row.id}-excel`"
          data-testid="dataset-export-excel"
          @click="exportDataset(row, 'excel')"
          >Excel</el-button
        >
        <el-button
          v-auth="'rpt:export:pdf'"
          link
          type="primary"
          :loading="exporting === `${row.id}-pdf`"
          data-testid="dataset-export-pdf"
          @click="exportDataset(row, 'pdf')"
          >PDF</el-button
        >
        <el-button
          v-auth="'rpt:dataset:delete'"
          link
          type="danger"
          data-testid="dataset-delete"
          @click="removeDataset(row)"
          >删除</el-button
        >
      </template>
    </ProTable>

    <!-- create / edit dataset -->
    <el-dialog
      v-model="editVisible"
      :title="editingId ? '编辑数据集' : '新增数据集'"
      width="920px"
      top="5vh"
      data-testid="dataset-edit-dialog"
    >
      <el-form label-width="110px">
        <el-form-item label="数据集名称" required>
          <el-input v-model="form.datasetName" maxlength="128" data-testid="dataset-name-input" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" maxlength="500" />
        </el-form-item>
        <el-form-item label="SQL 模板" required>
          <el-input
            v-model="form.sqlTemplate"
            type="textarea"
            :rows="7"
            placeholder="只读 SELECT；参数用 :name 占位符绑定；不允许拼接字符串、DDL/DML、多语句、注释、子查询、UNION"
            data-testid="dataset-sql-input"
          />
          <div class="hint">
            所有参数通过命名占位符绑定（如 <code>:ownerId</code>）。系统会为每张表自动注入
            <code>tenant_id = :tenantId</code> 租户条件，并对白名单外的表 / 敏感表 / 缺少 tenant_id
            的表拒绝执行。
          </div>
        </el-form-item>
        <el-form-item label="参数定义">
          <div class="editor-list" data-testid="dataset-params-editor">
            <div v-for="(param, index) in form.params" :key="index" class="editor-row">
              <el-input v-model="param.name" placeholder="参数名" style="width: 130px" />
              <el-input v-model="param.label" placeholder="显示名" style="width: 130px" />
              <el-select v-model="param.type" style="width: 110px">
                <el-option
                  v-for="type in ['STRING', 'NUMBER', 'DATE', 'DATETIME', 'BOOLEAN']"
                  :key="type"
                  :label="type"
                  :value="type"
                />
              </el-select>
              <el-input v-model="param.defaultValue" placeholder="默认值" style="width: 120px" />
              <el-checkbox v-model="param.required">必填</el-checkbox>
              <el-button link type="danger" @click="form.params.splice(index, 1)">移除</el-button>
            </div>
            <el-button size="small" data-testid="dataset-add-param" @click="addParam"
              >添加参数</el-button
            >
          </div>
        </el-form-item>
        <el-form-item label="字段定义">
          <div class="editor-list" data-testid="dataset-fields-editor">
            <div v-for="(field, index) in form.fields" :key="index" class="editor-row">
              <el-input
                v-model="field.name"
                placeholder="列名（结果列别名，小写）"
                style="width: 160px"
              />
              <el-input v-model="field.label" placeholder="显示名" style="width: 140px" />
              <el-select v-model="field.type" style="width: 110px">
                <el-option
                  v-for="type in ['STRING', 'NUMBER', 'DATE', 'DATETIME', 'BOOLEAN']"
                  :key="type"
                  :label="type"
                  :value="type"
                />
              </el-select>
              <el-button link type="danger" @click="form.fields.splice(index, 1)">移除</el-button>
            </div>
            <el-button size="small" data-testid="dataset-add-field" @click="addField"
              >添加字段</el-button
            >
          </div>
        </el-form-item>
        <el-form-item label="超时 / 行数 / 缓存">
          <div class="editor-row">
            <span class="lbl">超时秒</span>
            <el-input-number v-model="form.timeoutSeconds" :min="1" :max="60" size="small" />
            <span class="lbl">行数上限</span>
            <el-input-number v-model="form.maxRows" :min="1" :max="5000" size="small" />
            <span class="lbl">缓存秒</span>
            <el-input-number v-model="form.cacheSeconds" :min="0" :max="3600" size="small" />
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" data-testid="dataset-save" @click="submitEdit"
          >保存</el-button
        >
      </template>
    </el-dialog>

    <!-- test run -->
    <el-dialog
      v-model="runVisible"
      :title="`测试运行 · ${runDataset?.datasetName ?? ''}`"
      width="900px"
      top="8vh"
      data-testid="dataset-run-dialog"
    >
      <template v-if="runDataset">
        <el-form v-if="runDataset.params.length > 0" label-width="120px" size="small">
          <el-form-item
            v-for="param in runDataset.params"
            :key="param.name"
            :label="param.label"
            :required="param.required"
          >
            <el-select
              v-if="param.type === 'BOOLEAN'"
              v-model="runValues[param.name]"
              :data-testid="`run-param-${param.name}`"
              style="width: 220px"
            >
              <el-option label="true" value="true" />
              <el-option label="false" value="false" />
            </el-select>
            <el-input
              v-else
              v-model="runValues[param.name]"
              :placeholder="`${param.type}${param.required ? '（必填）' : ''}`"
              :data-testid="`run-param-${param.name}`"
              style="width: 320px"
            />
          </el-form-item>
        </el-form>
        <div class="run-actions">
          <el-button type="primary" :loading="running" data-testid="run-submit" @click="executeRun"
            >执行查询</el-button
          >
          <span class="hint">行权限按当前登录用户的角色生效；结果列名统一小写。</span>
        </div>
        <el-alert
          v-if="runError"
          :title="runError"
          type="error"
          :closable="false"
          show-icon
          data-testid="run-error"
        />
        <div v-if="runResult" class="run-result" data-testid="run-result">
          <div class="run-meta">
            <el-tag
              data-testid="run-datasource"
              :type="runResult.dataSource === 'report' ? 'success' : 'info'"
            >
              数据源：{{ runResult.dataSource }}
            </el-tag>
            <el-tag data-testid="run-cached" :type="runResult.cached ? 'warning' : 'info'">
              {{ runResult.cached ? '缓存命中' : '实时查询' }}
            </el-tag>
            <el-tag type="info"
              >返回 {{ runResult.rowCount }} / 上限 {{ runResult.maxRows }} 行</el-tag
            >
            <el-tag type="info">{{ runResult.durationMs }} ms</el-tag>
            <el-tag v-if="runResult.truncated" type="warning" data-testid="run-truncated"
              >已截断，仅返回前 {{ runResult.maxRows }} 行</el-tag
            >
          </div>
          <el-table
            :data="runResult.rows"
            size="small"
            border
            max-height="360"
            data-testid="run-table"
          >
            <el-table-column
              v-for="column in runResult.columns"
              :key="column.name"
              :prop="column.name"
              :label="column.label"
              min-width="120"
              show-overflow-tooltip
            />
          </el-table>
        </div>
      </template>
    </el-dialog>

    <!-- row / column rules -->
    <el-dialog
      v-model="rulesVisible"
      :title="`行列权限 · ${rulesDataset?.datasetName ?? ''}`"
      width="980px"
      top="6vh"
      data-testid="dataset-rules-dialog"
    >
      <el-alert type="info" :closable="false" show-icon class="rules-tip">
        数据集未配置规则时，拥有执行权限的用户可查看全部租户内行；配置规则后，仅命中当前用户角色的规则生效（多角色规则
        OR 合并，ALL 规则放开行、但隐藏列仍合并）。SELF 用
        <code>:currentUserId</code>，DEPT 用本部门及子部门，CUSTOM 可用
        <code>:currentUserId</code> / <code>:userDeptIds</code> 与数据集参数。
      </el-alert>
      <div v-loading="rulesLoading">
        <div v-if="rulesRows.length === 0" class="hint">暂无规则（默认全部可见）。</div>
        <div
          v-for="(rule, index) in rulesRows"
          :key="index"
          class="rule-row"
          data-testid="rule-row"
        >
          <el-select
            v-model="rule.roleId"
            placeholder="角色"
            filterable
            :data-testid="`rule-role-${index}`"
            style="width: 170px"
          >
            <el-option
              v-for="role in roleOptions"
              :key="role.id"
              :label="`${role.name} (${role.code})`"
              :value="role.id"
            />
          </el-select>
          <el-select
            v-model="rule.ruleType"
            :data-testid="`rule-type-${index}`"
            style="width: 110px"
          >
            <el-option label="ALL 全部" value="ALL" />
            <el-option label="SELF 本人" value="SELF" />
            <el-option label="DEPT 本部门" value="DEPT" />
            <el-option label="CUSTOM" value="CUSTOM" />
          </el-select>
          <el-input
            v-if="rule.ruleType === 'SELF' || rule.ruleType === 'DEPT'"
            v-model="rule.rowColumn"
            placeholder="过滤列，如 c.owner_id / c.dept_id"
            :data-testid="`rule-column-${index}`"
            style="width: 200px"
          />
          <el-input
            v-if="rule.ruleType === 'CUSTOM'"
            v-model="rule.filterExpr"
            placeholder="过滤条件，如 c.owner_id = :currentUserId"
            :data-testid="`rule-expr-${index}`"
            style="width: 300px"
          />
          <el-input
            v-model="rule.hiddenText"
            placeholder="隐藏列（逗号分隔，列名小写）"
            :data-testid="`rule-hidden-${index}`"
            style="width: 220px"
          />
          <el-button link type="danger" @click="removeRule(index)">移除</el-button>
          <span class="role-name">{{ roleName(rule.roleId) }}</span>
        </div>
        <el-button size="small" data-testid="rules-add" @click="addRule">新增角色规则</el-button>
      </div>
      <template #footer>
        <el-button @click="rulesVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="rulesSaving"
          data-testid="rules-save"
          @click="submitRules"
          >保存规则</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.report-dataset {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
}
.spacer {
  flex: 1;
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 20px;
  margin-top: 4px;
}
.editor-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}
.editor-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.editor-row .lbl {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.run-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}
.run-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}
.rule-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 8px;
  padding: 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}
.rule-row .role-name {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.rules-tip {
  margin-bottom: 10px;
}
</style>
