<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import PermissionTreeSelect from '../../../components/PermissionTreeSelect.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  assignRole,
  createRole,
  deleteRole,
  getRole,
  listRoles,
  updateRole,
} from '../../../api/system'
import { notifySuccess } from '../../../utils/notify'
import { localTableResult } from '../../../utils/table'
import type { RoleSavePayload, RoleView } from '../../../types/system'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'SystemRoleView' })

const tableRef = ref()
const searching = ref(false)
const roles = ref<RoleView[]>([])
const filters = reactive({ keyword: '', status: '' })

const columns: ProTableColumn[] = [
  { key: 'roleName', prop: 'roleName', label: '角色名称', minWidth: 150, sortable: true },
  { key: 'roleCode', prop: 'roleCode', label: '角色编码', minWidth: 170, sortable: true },
  { key: 'dataScope', prop: 'dataScope', label: '数据范围', width: 120, slotName: 'dataScope' },
  { key: 'status', prop: 'status', label: '状态', width: 90, sortable: true, slotName: 'status' },
  { key: 'sortNo', prop: 'sortNo', label: '排序', width: 78, sortable: true },
  { key: 'remark', prop: 'remark', label: '备注', minWidth: 160 },
  {
    key: 'actions',
    label: '操作',
    width: 196,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

async function loadRoles(query: ProTableQuery): Promise<ProTableResult<RoleView>> {
  const all = await listRoles()
  roles.value = all
  const keyword = filters.keyword.trim().toLowerCase()
  const filtered = all.filter((role) => {
    if (keyword && !`${role.roleName} ${role.roleCode}`.toLowerCase().includes(keyword)) {
      return false
    }
    if (filters.status !== '' && String(role.status) !== String(filters.status)) return false
    return true
  })
  return localTableResult(filtered, query)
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
  filters.status = ''
  await handleSearch()
}

function refresh(): void {
  void tableRef.value?.reload()
}

// ---------------------------------------------------------------- create / edit

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const dialogTitle = computed(() => (dialogMode.value === 'create' ? '新增角色' : '编辑角色'))
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  roleCode: '',
  roleName: '',
  dataScope: '4',
  sortNo: 0,
  status: '1',
  remark: '',
})

const rules: FormRules = {
  roleCode: [
    { required: true, whitespace: true, message: 'roleCode 不能为空', trigger: 'blur' },
    { max: 64, message: 'roleCode 长度不能超过 64', trigger: 'blur' },
  ],
  roleName: [
    { required: true, whitespace: true, message: 'roleName 不能为空', trigger: 'blur' },
    { max: 64, message: 'roleName 长度不能超过 64', trigger: 'blur' },
  ],
  remark: [{ max: 500, message: 'remark 长度不能超过 500', trigger: 'blur' }],
}

function resetForm(row?: RoleView): void {
  form.roleCode = row?.roleCode ?? ''
  form.roleName = row?.roleName ?? ''
  form.dataScope = row?.dataScope ?? '4'
  form.sortNo = row?.sortNo ?? 0
  form.status = String(row?.status ?? 1)
  form.remark = row?.remark ?? ''
}

function openCreate(): void {
  dialogMode.value = 'create'
  editingId.value = null
  resetForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: RoleView): void {
  dialogMode.value = 'edit'
  editingId.value = row.id
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveRole(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: RoleSavePayload = {
      roleCode: form.roleCode.trim(),
      roleName: form.roleName.trim(),
      dataScope: form.dataScope || undefined,
      sortNo: form.sortNo,
      status: Number(form.status),
      remark: form.remark.trim(),
    }
    if (dialogMode.value === 'create') {
      await createRole(payload)
      notifySuccess('角色已创建')
    } else if (editingId.value) {
      await updateRole(editingId.value, payload)
      notifySuccess('角色已更新')
    }
    dialogVisible.value = false
    await tableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- assign menus / permissions / depts

const assignVisible = ref(false)
const assignReady = ref(false)
const assignTarget = ref<RoleView | null>(null)
const assignSaving = ref(false)
const assignTab = ref('menu')
const assignForm = reactive({
  menuIds: [] as string[],
  permissionIds: [] as string[],
  deptIds: [] as string[],
})

async function openAssign(row: RoleView): Promise<void> {
  assignTarget.value = row
  assignTab.value = 'menu'
  assignReady.value = false
  assignForm.menuIds = []
  assignForm.permissionIds = []
  assignForm.deptIds = []
  assignVisible.value = true
  try {
    const detail = await getRole(row.id)
    assignForm.menuIds = (detail.menuIds ?? []).map(String)
    assignForm.permissionIds = (detail.permissionIds ?? []).map(String)
    assignForm.deptIds = (detail.deptIds ?? []).map(String)
    assignReady.value = true
  } catch {
    assignVisible.value = false
  }
}

async function saveAssign(): Promise<void> {
  if (!assignReady.value || assignSaving.value || !assignTarget.value) return
  assignSaving.value = true
  try {
    await assignRole(assignTarget.value.id, {
      menuIds: [...assignForm.menuIds],
      permissionIds: [...assignForm.permissionIds],
      deptIds: [...assignForm.deptIds],
    })
    notifySuccess('分配已保存，相关用户重新登录后菜单/权限生效')
    assignVisible.value = false
    await tableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    assignSaving.value = false
  }
}

// ---------------------------------------------------------------- delete

async function removeRole(row: RoleView): Promise<void> {
  try {
    await deleteRole(row.id)
    notifySuccess('角色已删除')
    await tableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message.
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>角色管理</h1>
        <p>
          角色 CRUD
          与菜单/权限点/自定义部门分配；分配后由后端失效权限缓存，相关用户重新登录即可看到最新菜单。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="角色名称 / 编码"
          clearable
          maxlength="64"
          data-testid="role-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="user_status" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadRoles"
      row-key="id"
      data-testid="role-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'system:role:create'"
          type="primary"
          data-testid="role-create"
          @click="openCreate"
        >
          新增角色
        </el-button>
        <el-button data-testid="role-refresh" @click="refresh">刷新</el-button>
      </template>

      <template #dataScope="{ row }">
        <DictTag dict-type="data_scope" :value="row.dataScope" />
      </template>
      <template #status="{ row }">
        <DictTag dict-type="user_status" :value="row.status" />
      </template>
      <template #actions="{ row }">
        <el-button
          v-auth="'system:role:update'"
          link
          type="primary"
          :data-testid="`role-edit-${row.id}`"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <el-button
          v-auth="'system:role:assign'"
          link
          type="primary"
          :data-testid="`role-assign-${row.id}`"
          @click="openAssign(row)"
        >
          分配
        </el-button>
        <ConfirmDelete
          v-auth="'system:role:delete'"
          link
          :data-testid="`role-delete-${row.id}`"
          :message="`确定删除角色「${row.roleName}」吗？关联的用户/菜单/权限关系也会被清理。`"
          @confirm="removeRole(row)"
        />
      </template>
    </ProTable>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="620px"
      @confirm="saveRole"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="角色编码" prop="roleCode">
          <el-input
            v-model="form.roleCode"
            maxlength="64"
            placeholder="例如 OPERATOR"
            data-testid="role-form-code"
          />
        </el-form-item>
        <el-form-item label="角色名称" prop="roleName">
          <el-input
            v-model="form.roleName"
            maxlength="64"
            placeholder="请输入角色名称"
            data-testid="role-form-name"
          />
        </el-form-item>
        <el-form-item label="数据范围">
          <DictSelect v-model="form.dataScope" dict-type="data_scope" :clearable="false" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="99999" controls-position="right" />
        </el-form-item>
        <el-form-item label="状态">
          <DictSelect v-model="form.status" dict-type="user_status" :clearable="false" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            data-testid="role-form-remark"
          />
        </el-form-item>
      </el-form>
    </EditDialog>

    <EditDialog
      v-model="assignVisible"
      :title="`分配 · ${assignTarget?.roleName ?? ''}`"
      :submitting="assignSaving"
      width="900px"
      top="5vh"
      confirm-text="保存分配"
      @confirm="saveAssign"
    >
      <div v-if="!assignReady" class="assign-loading">
        <el-skeleton :rows="7" animated />
      </div>
      <template v-else>
        <el-alert
          class="assign-tip"
          type="info"
          show-icon
          :closable="false"
          title="菜单、权限点、自定义部门分别独立保存；菜单项勾选父级目录后，子页面才会出现在侧边栏对应分组下。"
        />
        <el-tabs v-model="assignTab">
          <el-tab-pane label="菜单" name="menu">
            <PermissionTreeSelect v-model="assignForm.menuIds" kind="menu" height="380px" />
          </el-tab-pane>
          <el-tab-pane label="权限点" name="permission">
            <PermissionTreeSelect
              v-model="assignForm.permissionIds"
              kind="permission"
              height="380px"
            />
          </el-tab-pane>
          <el-tab-pane label="自定义部门" name="dept">
            <p class="assign-hint">仅当角色数据范围为「自定义」（5）时生效，用于按部门集合过滤。</p>
            <PermissionTreeSelect v-model="assignForm.deptIds" kind="dept" height="330px" />
          </el-tab-pane>
        </el-tabs>
      </template>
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

.assign-loading {
  padding: 8px 0 16px;
}

.assign-tip {
  margin-bottom: 12px;
}

.assign-hint {
  margin: 0 0 10px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}
</style>
