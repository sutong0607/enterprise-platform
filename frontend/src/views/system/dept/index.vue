<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import SearchForm from '../../../components/SearchForm.vue'
import { createDept, deleteDept, listDepts, updateDept } from '../../../api/system'
import { notifySuccess } from '../../../utils/notify'
import { filterTree, flattenTree } from '../../../utils/table'
import type { DeptNode, DeptSavePayload } from '../../../types/system'

defineOptions({ name: 'SystemDeptView' })

const loading = ref(false)
const errorMessage = ref<string | null>(null)
const depts = ref<DeptNode[]>([])
const filters = reactive({ keyword: '', status: '' })

const deptFlat = computed(() => flattenTree(depts.value, (node) => node.children))
const deptById = computed(
  () => new Map(deptFlat.value.map(({ node }) => [String(node.id), node] as const)),
)
const filteredDepts = computed(() => {
  const keyword = filters.keyword.trim().toLowerCase()
  const status = filters.status
  return filterTree(
    depts.value,
    (node) => node.children,
    (node) =>
      (!keyword || node.deptName.toLowerCase().includes(keyword)) &&
      (status === '' || String(node.status) === String(status)),
  )
})

async function loadDepts(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    depts.value = await listDepts()
  } catch (cause) {
    errorMessage.value = cause instanceof Error ? cause.message : '部门数据加载失败'
    depts.value = []
  } finally {
    loading.value = false
  }
}

async function handleSearch(): Promise<void> {
  // The dept endpoint returns the whole tree; filters are applied locally.
  await loadDepts()
}

async function handleReset(): Promise<void> {
  filters.keyword = ''
  filters.status = ''
  await loadDepts()
}

onMounted(() => {
  void loadDepts()
})

// ---------------------------------------------------------------- create / edit / move

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit' | 'move'>('create')
const dialogTitle = computed(() => {
  if (dialogMode.value === 'create') return '新增部门'
  return dialogMode.value === 'move' ? '移动部门' : '编辑部门'
})
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  parentId: '0',
  deptName: '',
  sortNo: 0,
  leaderId: '',
  phone: '',
  email: '',
  status: '1',
})

const rules: FormRules = {
  deptName: [
    { required: true, whitespace: true, message: 'deptName 不能为空', trigger: 'blur' },
    { max: 128, message: 'deptName 长度不能超过 128', trigger: 'blur' },
  ],
  leaderId: [{ pattern: /^\d*$/, message: 'leaderId 必须为数字 ID', trigger: 'blur' }],
  phone: [{ max: 32, message: 'phone 长度不能超过 32', trigger: 'blur' }],
  email: [{ max: 128, message: 'email 长度不能超过 128', trigger: 'blur' }],
}

const parentOptions = computed(() => {
  const current = editingId.value ? deptById.value.get(editingId.value) : undefined
  return deptFlat.value
    .filter(({ node }) => {
      if (!current) return true
      if (String(node.id) === String(current.id)) return false
      return !(current.path && node.path && node.path.startsWith(current.path))
    })
    .map(({ node, depth }) => ({
      id: String(node.id),
      label: `${'\u3000'.repeat(depth)}${node.deptName}`,
    }))
})

function resetForm(row?: DeptNode, parentId?: string): void {
  form.parentId =
    row?.parentId && String(row.parentId) !== '0' ? String(row.parentId) : (parentId ?? '0')
  form.deptName = row?.deptName ?? ''
  form.sortNo = row?.sortNo ?? 0
  form.leaderId = row?.leaderId ? String(row.leaderId) : ''
  form.phone = row?.phone ?? ''
  form.email = row?.email ?? ''
  form.status = String(row?.status ?? 1)
}

function openCreate(parentId = '0'): void {
  dialogMode.value = 'create'
  editingId.value = null
  resetForm(undefined, parentId)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: DeptNode, mode: 'edit' | 'move' = 'edit'): void {
  dialogMode.value = mode
  editingId.value = row.id
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveDept(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: DeptSavePayload = {
      parentId: form.parentId || '0',
      deptName: form.deptName.trim(),
      sortNo: form.sortNo,
      phone: form.phone.trim(),
      email: form.email.trim(),
      status: Number(form.status),
    }
    if (form.leaderId.trim()) payload.leaderId = form.leaderId.trim()
    if (dialogMode.value === 'create') {
      await createDept(payload)
      notifySuccess('部门已创建')
    } else if (editingId.value) {
      await updateDept(editingId.value, payload)
      notifySuccess(dialogMode.value === 'move' ? '部门已移动（子部门 path 已同步）' : '部门已更新')
    }
    dialogVisible.value = false
    await loadDepts()
  } catch {
    // The request layer already shows the backend message (e.g. cycle or children/user guard).
  } finally {
    saving.value = false
  }
}

async function removeDept(row: DeptNode): Promise<void> {
  try {
    await deleteDept(row.id)
    notifySuccess('部门已删除')
    await loadDepts()
  } catch {
    // The request layer already shows the backend message (children/users protection).
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>部门管理</h1>
        <p>
          树表格展示物化路径部门；支持新增、编辑、移动（改上级）与删除，移动由后端递归刷新子树
          path。
        </p>
      </div>
    </header>

    <SearchForm @search="handleSearch" @reset="handleReset">
      <el-form-item label="部门名称">
        <el-input
          v-model="filters.keyword"
          placeholder="按部门名称筛选"
          clearable
          maxlength="128"
          data-testid="dept-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="user_status" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <section class="tree-card">
      <div class="tree-card__toolbar">
        <el-button
          v-auth="'system:dept:create'"
          type="primary"
          data-testid="dept-create"
          @click="openCreate()"
        >
          新增部门
        </el-button>
        <el-button data-testid="dept-refresh" @click="loadDepts">刷新</el-button>
        <span class="tree-card__hint">共 {{ deptFlat.length }} 个部门（含全部层级）</span>
      </div>

      <div v-if="errorMessage" class="tree-state" data-testid="dept-error">
        <el-alert :title="errorMessage" type="error" show-icon :closable="false" />
        <el-button type="primary" @click="loadDepts">重试</el-button>
      </div>
      <div v-else-if="loading" data-testid="dept-loading">
        <el-skeleton :rows="7" animated />
      </div>
      <el-empty v-else-if="!filteredDepts.length" description="暂无数据" data-testid="dept-empty" />
      <el-table
        v-else
        :data="filteredDepts"
        row-key="id"
        default-expand-all
        border
        class="dept-table"
        data-testid="dept-table"
      >
        <el-table-column prop="deptName" label="部门名称" min-width="220" />
        <el-table-column prop="sortNo" label="排序" width="76" />
        <el-table-column prop="leaderId" label="负责人 ID" width="126">
          <template #default="{ row }">{{ row.leaderId || '—' }}</template>
        </el-table-column>
        <el-table-column prop="phone" label="联系电话" width="142">
          <template #default="{ row }">{{ row.phone || '—' }}</template>
        </el-table-column>
        <el-table-column prop="email" label="邮箱" min-width="170">
          <template #default="{ row }">{{ row.email || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="88">
          <template #default="{ row }">
            <DictTag dict-type="user_status" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="246" align="right" fixed="right">
          <template #default="{ row }">
            <el-button
              v-auth="'system:dept:create'"
              link
              type="primary"
              :data-testid="`dept-add-child-${row.id}`"
              @click="openCreate(String(row.id))"
            >
              新增子部门
            </el-button>
            <el-button
              v-auth="'system:dept:update'"
              link
              type="primary"
              :data-testid="`dept-edit-${row.id}`"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-auth="'system:dept:update'"
              link
              type="warning"
              :data-testid="`dept-move-${row.id}`"
              @click="openEdit(row, 'move')"
            >
              移动
            </el-button>
            <ConfirmDelete
              v-auth="'system:dept:delete'"
              link
              :data-testid="`dept-delete-${row.id}`"
              :message="`确定删除部门「${row.deptName}」吗？若存在子部门或部门下有用户，后端会拒绝删除。`"
              @confirm="removeDept(row)"
            />
          </template>
        </el-table-column>
      </el-table>
    </section>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="620px"
      @confirm="saveDept"
    >
      <el-alert
        v-if="dialogMode === 'move'"
        type="info"
        show-icon
        :closable="false"
        class="move-tip"
        title="移动部门会递归刷新该部门及全部后代的物化 path；不能移动到自身或其下级。"
      />
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="上级部门">
          <el-select
            v-model="form.parentId"
            filterable
            style="width: 100%"
            data-testid="dept-form-parent"
          >
            <el-option label="根部门（无上级）" value="0" />
            <el-option
              v-for="item in parentOptions"
              :key="item.id"
              :label="item.label"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="部门名称" prop="deptName">
          <el-input
            v-model="form.deptName"
            maxlength="128"
            placeholder="请输入部门名称"
            data-testid="dept-form-name"
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="99999" controls-position="right" />
        </el-form-item>
        <el-form-item label="负责人 ID" prop="leaderId">
          <el-input
            v-model="form.leaderId"
            maxlength="32"
            placeholder="可选：负责人用户 ID"
            data-testid="dept-form-leader"
          />
        </el-form-item>
        <el-form-item label="联系电话" prop="phone">
          <el-input v-model="form.phone" maxlength="32" data-testid="dept-form-phone" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" maxlength="128" data-testid="dept-form-email" />
        </el-form-item>
        <el-form-item label="状态">
          <DictSelect v-model="form.status" dict-type="user_status" :clearable="false" />
        </el-form-item>
      </el-form>
    </EditDialog>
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

.tree-card {
  padding: 14px 16px 16px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.tree-card__toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.tree-card__hint {
  margin-left: auto;
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.tree-state {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: 24px 8px;
}

.move-tip {
  margin-bottom: 12px;
}
</style>
