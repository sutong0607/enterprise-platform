<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import FileUpload from '../../../components/FileUpload.vue'
import {
  createUser,
  deleteUser,
  listDepts,
  listRoles,
  listUsers,
  resetUserPassword,
  updateUser,
  updateUserStatus,
} from '../../../api/system'
import { useAuthStore } from '../../../stores/auth'
import { confirmAction } from '../../../utils/confirm'
import { notifySuccess } from '../../../utils/notify'
import { flattenTree, localTableResult } from '../../../utils/table'
import type {
  DeptNode,
  RoleView,
  UserCreatePayload,
  UserUpdatePayload,
  UserView,
} from '../../../types/system'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'SystemUserView' })

interface UserRow extends UserView {
  deptName: string
  roleNames: string[]
  roleText: string
}

const auth = useAuthStore()
const tableRef = ref()
const searching = ref(false)
const metaLoading = ref(false)
const users = ref<UserView[]>([])
const depts = ref<DeptNode[]>([])
const roles = ref<RoleView[]>([])
const selected = ref<UserRow[]>([])
const batchDeleting = ref(false)

const filters = reactive({ keyword: '', deptId: '', roleId: '', status: '' })

const deptFlat = computed(() => flattenTree(depts.value, (node) => node.children))
const deptById = computed(
  () => new Map(deptFlat.value.map(({ node }) => [String(node.id), node] as const)),
)
const deptNameById = computed(
  () => new Map(deptFlat.value.map(({ node }) => [String(node.id), node.deptName] as const)),
)
const deptOptions = computed(() =>
  deptFlat.value.map(({ node, depth }) => ({
    id: String(node.id),
    label: `${'\u3000'.repeat(depth)}${node.deptName}`,
  })),
)
const roleNameById = computed(
  () => new Map(roles.value.map((role) => [String(role.id), role.roleName] as const)),
)

const columns: ProTableColumn[] = [
  { key: 'username', prop: 'username', label: '用户名', minWidth: 130, sortable: true },
  { key: 'nickname', prop: 'nickname', label: '昵称', minWidth: 130 },
  { key: 'deptName', prop: 'deptName', label: '部门', minWidth: 130, slotName: 'dept' },
  { key: 'roleText', prop: 'roleText', label: '角色', minWidth: 170, slotName: 'roles' },
  { key: 'status', prop: 'status', label: '状态', width: 90, sortable: true, slotName: 'status' },
  { key: 'mobile', prop: 'mobile', label: '手机号', width: 132 },
  {
    key: 'actions',
    label: '操作',
    width: 250,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function isInDeptSubtree(userDeptId: string, selectedDeptId: string): boolean {
  if (!userDeptId) return false
  if (userDeptId === selectedDeptId) return true
  const selectedDept = deptById.value.get(selectedDeptId)
  const userDept = deptById.value.get(userDeptId)
  if (selectedDept?.path && userDept?.path) return userDept.path.startsWith(selectedDept.path)
  return false
}

async function loadUsers(query: ProTableQuery): Promise<ProTableResult<UserRow>> {
  // Client-side filtering/paging over the tenant + @DataScope restricted list.
  const all = await listUsers()
  users.value = all
  const keyword = filters.keyword.trim().toLowerCase()
  const filtered = all.filter((user) => {
    if (keyword) {
      const haystack = [user.username, user.nickname, user.realName, user.mobile, user.email]
        .filter(Boolean)
        .join(' ')
        .toLowerCase()
      if (!haystack.includes(keyword)) return false
    }
    if (filters.deptId && !isInDeptSubtree(String(user.deptId ?? ''), filters.deptId)) return false
    if (filters.roleId && !(user.roleIds ?? []).map(String).includes(filters.roleId)) return false
    if (filters.status !== '' && String(user.status) !== String(filters.status)) return false
    return true
  })
  const rows: UserRow[] = filtered.map((user) => {
    const deptId = user.deptId ? String(user.deptId) : ''
    const deptName =
      deptId && deptId !== '0' ? (deptNameById.value.get(deptId) ?? `部门 #${deptId}`) : '未分配'
    const roleNames = (user.roleIds ?? []).map(
      (roleId) => roleNameById.value.get(String(roleId)) ?? `角色 #${roleId}`,
    )
    return { ...user, deptName, roleNames, roleText: roleNames.join('、') }
  })
  return localTableResult(rows, query)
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
  filters.deptId = ''
  filters.roleId = ''
  filters.status = ''
  await handleSearch()
}

function refresh(): void {
  void tableRef.value?.reload()
}

onMounted(async () => {
  metaLoading.value = true
  try {
    const tasks: Promise<unknown>[] = []
    if (auth.hasPerm('system:dept:list')) {
      tasks.push(
        listDepts()
          .then((data) => (depts.value = data))
          .catch(() => undefined),
      )
    }
    if (auth.hasPerm('system:role:list')) {
      tasks.push(
        listRoles()
          .then((data) => (roles.value = data))
          .catch(() => undefined),
      )
    }
    await Promise.all(tasks)
  } finally {
    metaLoading.value = false
  }
  await nextTick()
  // Refresh once the dept/role names needed by the cells and filters are available.
  void tableRef.value?.reload(true)
})

// ---------------------------------------------------------------- create / edit

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const dialogTitle = computed(() => (dialogMode.value === 'create' ? '新增用户' : '编辑用户'))
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  username: '',
  password: '',
  nickname: '',
  realName: '',
  deptId: '',
  mobile: '',
  email: '',
  gender: '',
  status: '1',
  remark: '',
  avatar: '',
  roleIds: [] as string[],
})

const userRules: FormRules = {
  username: [
    { required: true, whitespace: true, message: 'username 不能为空', trigger: 'blur' },
    { max: 64, message: 'username 长度不能超过 64', trigger: 'blur' },
  ],
  password: [
    { required: true, whitespace: true, message: 'password 不能为空', trigger: 'blur' },
    { max: 128, message: 'password 长度不能超过 128', trigger: 'blur' },
  ],
  nickname: [{ max: 64, message: 'nickname 长度不能超过 64', trigger: 'blur' }],
  realName: [{ max: 64, message: 'realName 长度不能超过 64', trigger: 'blur' }],
  mobile: [{ max: 32, message: 'mobile 长度不能超过 32', trigger: 'blur' }],
  email: [{ max: 128, message: 'email 长度不能超过 128', trigger: 'blur' }],
  remark: [{ max: 500, message: 'remark 长度不能超过 500', trigger: 'blur' }],
}

function resetUserForm(row?: UserRow): void {
  form.username = row?.username ?? ''
  form.password = ''
  form.nickname = row?.nickname ?? ''
  form.realName = row?.realName ?? ''
  form.deptId = row?.deptId && String(row.deptId) !== '0' ? String(row.deptId) : ''
  form.mobile = row?.mobile ?? ''
  form.email = row?.email ?? ''
  form.gender = row?.gender === null || row?.gender === undefined ? '' : String(row.gender)
  form.status = String(row?.status ?? 1)
  form.remark = row?.remark ?? ''
  form.avatar = row?.avatar ?? ''
  form.roleIds = (row?.roleIds ?? []).map(String)
}

function openCreate(): void {
  dialogMode.value = 'create'
  editingId.value = null
  resetUserForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: UserRow): void {
  dialogMode.value = 'edit'
  editingId.value = row.id
  resetUserForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function createPayload(): UserCreatePayload {
  const payload: UserCreatePayload = {
    username: form.username.trim(),
    password: form.password,
    nickname: form.nickname.trim() || undefined,
    realName: form.realName.trim() || undefined,
    mobile: form.mobile.trim() || undefined,
    email: form.email.trim() || undefined,
    status: Number(form.status),
    remark: form.remark.trim() || undefined,
    roleIds: [...form.roleIds],
  }
  if (form.deptId) payload.deptId = form.deptId
  if (form.gender !== '') payload.gender = Number(form.gender)
  if (form.avatar) payload.avatar = form.avatar
  return payload
}

function updatePayload(): UserUpdatePayload {
  const payload: UserUpdatePayload = {
    nickname: form.nickname.trim(),
    realName: form.realName.trim(),
    deptId: form.deptId || '0',
    mobile: form.mobile.trim(),
    email: form.email.trim(),
    status: Number(form.status),
    remark: form.remark.trim(),
    avatar: form.avatar || undefined,
    roleIds: [...form.roleIds],
  }
  if (form.gender !== '') payload.gender = Number(form.gender)
  return payload
}

async function saveUser(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (dialogMode.value === 'create') {
      await createUser(createPayload())
      notifySuccess('用户已创建')
    } else if (editingId.value) {
      await updateUser(editingId.value, updatePayload())
      notifySuccess('用户已更新')
    }
    dialogVisible.value = false
    await tableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- reset password

const resetVisible = ref(false)
const resetTarget = ref<UserRow | null>(null)
const resetSaving = ref(false)
const resetFormRef = ref<FormInstance>()
const resetForm = reactive({ newPassword: '' })
const resetRules: FormRules = {
  newPassword: [
    { required: true, whitespace: true, message: 'newPassword 不能为空', trigger: 'blur' },
    { max: 128, message: 'newPassword 长度不能超过 128', trigger: 'blur' },
  ],
}

function openReset(row: UserRow): void {
  resetTarget.value = row
  resetForm.newPassword = ''
  resetVisible.value = true
  void nextTick(() => resetFormRef.value?.clearValidate())
}

async function saveReset(): Promise<void> {
  if (resetSaving.value || !resetFormRef.value || !resetTarget.value) return
  const valid = await resetFormRef.value.validate().catch(() => false)
  if (!valid) return
  resetSaving.value = true
  try {
    await resetUserPassword(resetTarget.value.id, resetForm.newPassword)
    notifySuccess('密码已重置')
    resetVisible.value = false
  } catch {
    // The request layer already shows the backend message.
  } finally {
    resetSaving.value = false
  }
}

// ---------------------------------------------------------------- status / delete

async function toggleStatus(row: UserRow): Promise<void> {
  const nextStatus = row.status === 1 ? 0 : 1
  const message =
    nextStatus === 0
      ? `确定禁用用户「${row.username}」吗？禁用后该用户将无法登录。`
      : `确定启用用户「${row.username}」吗？`
  if (!(await confirmAction(message, nextStatus === 0 ? '禁用用户' : '启用用户'))) return
  try {
    await updateUserStatus(row.id, nextStatus)
    notifySuccess(nextStatus === 1 ? '用户已启用' : '用户已禁用')
    await tableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message.
  }
}

async function removeUser(row: UserRow): Promise<void> {
  try {
    await deleteUser(row.id)
    notifySuccess('用户已删除')
    await tableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message.
  }
}

async function batchDelete(): Promise<void> {
  if (!selected.value.length || batchDeleting.value) return
  batchDeleting.value = true
  const targets = [...selected.value]
  let failed = 0
  try {
    for (const user of targets) {
      try {
        await deleteUser(user.id)
      } catch {
        failed += 1
      }
    }
    const removed = targets.length - failed
    if (failed === 0) notifySuccess(`已删除 ${removed} 个用户`)
    else notifySuccess(`已删除 ${removed} 个用户，${failed} 个失败`)
    tableRef.value?.clearSelection()
    await tableRef.value?.search()
  } finally {
    batchDeleting.value = false
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>用户管理</h1>
        <p>
          列表由 <code>/system/users</code> 返回，受 <code>@DataScope</code> 数据范围约束（当前可见
          {{ users.length }}
          位用户，仅本列表）；支持部门/角色/状态筛选、角色绑定、重置密码、启禁用与批量删除。
        </p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="用户名 / 昵称 / 手机号"
          clearable
          maxlength="64"
          data-testid="user-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="user_status" placeholder="全部" />
      </el-form-item>
      <template #advanced>
        <el-form-item label="部门">
          <el-select
            v-model="filters.deptId"
            placeholder="全部部门（含下级）"
            clearable
            filterable
            :loading="metaLoading"
            data-testid="user-filter-dept"
          >
            <el-option
              v-for="item in deptOptions"
              :key="item.id"
              :label="item.label"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="角色">
          <el-select
            v-model="filters.roleId"
            placeholder="全部角色"
            clearable
            filterable
            :loading="metaLoading"
            data-testid="user-filter-role"
          >
            <el-option
              v-for="role in roles"
              :key="role.id"
              :label="role.roleName"
              :value="role.id"
            />
          </el-select>
        </el-form-item>
      </template>
    </SearchForm>

    <ProTable
      ref="tableRef"
      v-model:selection="selected"
      :columns="columns"
      :load="loadUsers"
      row-key="id"
      selectable
      data-testid="user-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'system:user:create'"
          type="primary"
          data-testid="user-create"
          @click="openCreate"
        >
          新增用户
        </el-button>
        <ConfirmDelete
          v-auth="'system:user:delete'"
          :disabled="selected.length === 0"
          :loading="batchDeleting"
          data-testid="user-batch-delete"
          :message="`确定删除选中的 ${selected.length} 个用户吗？删除后不可恢复。`"
          @confirm="batchDelete"
        >
          批量删除（{{ selected.length }}）
        </ConfirmDelete>
        <el-button data-testid="user-refresh" @click="refresh">刷新</el-button>
      </template>

      <template #dept="{ row }">{{ row.deptName }}</template>
      <template #roles="{ row }">
        <template v-if="row.roleNames.length">
          <el-tag
            v-for="name in row.roleNames"
            :key="name"
            size="small"
            effect="plain"
            class="user-role-tag"
          >
            {{ name }}
          </el-tag>
        </template>
        <span v-else class="muted-text">未分配</span>
      </template>
      <template #status="{ row }">
        <DictTag dict-type="user_status" :value="row.status" />
      </template>
      <template #actions="{ row }">
        <el-button
          v-auth="'system:user:update'"
          link
          type="primary"
          :data-testid="`user-edit-${row.id}`"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <el-button
          v-auth="'system:user:reset'"
          link
          type="primary"
          :data-testid="`user-reset-${row.id}`"
          @click="openReset(row)"
        >
          重置密码
        </el-button>
        <el-button
          v-auth="'system:user:update'"
          link
          type="warning"
          :data-testid="`user-toggle-${row.id}`"
          @click="toggleStatus(row)"
        >
          {{ row.status === 1 ? '禁用' : '启用' }}
        </el-button>
        <ConfirmDelete
          v-auth="'system:user:delete'"
          link
          :data-testid="`user-delete-${row.id}`"
          :message="`确定删除用户「${row.username}」吗？删除后不可恢复。`"
          @confirm="removeUser(row)"
        />
      </template>
    </ProTable>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="660px"
      @confirm="saveUser"
    >
      <el-form ref="formRef" :model="form" :rules="userRules" label-width="92px">
        <el-form-item v-if="dialogMode === 'edit'" label="用户名">
          <el-input :model-value="form.username" disabled />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'create'" label="用户名" prop="username">
          <el-input
            v-model="form.username"
            maxlength="64"
            placeholder="请输入用户名"
            data-testid="user-form-username"
          />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'create'" label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            maxlength="128"
            autocomplete="new-password"
            placeholder="请输入初始密码"
            data-testid="user-form-password"
          />
        </el-form-item>
        <el-form-item label="昵称" prop="nickname">
          <el-input
            v-model="form.nickname"
            maxlength="64"
            placeholder="可选，缺省时创建取用户名"
            data-testid="user-form-nickname"
          />
        </el-form-item>
        <el-form-item label="真实姓名" prop="realName">
          <el-input v-model="form.realName" maxlength="64" data-testid="user-form-realname" />
        </el-form-item>
        <el-form-item label="部门">
          <el-select
            v-model="form.deptId"
            filterable
            clearable
            placeholder="未分配"
            :loading="metaLoading"
            style="width: 100%"
            data-testid="user-form-dept"
          >
            <el-option
              v-for="item in deptOptions"
              :key="item.id"
              :label="item.label"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="角色">
          <el-select
            v-model="form.roleIds"
            multiple
            filterable
            clearable
            placeholder="绑定角色（可多选）"
            :loading="metaLoading"
            style="width: 100%"
            data-testid="user-form-roles"
          >
            <el-option
              v-for="role in roles"
              :key="role.id"
              :label="`${role.roleName}（${role.roleCode}）`"
              :value="role.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="手机号" prop="mobile">
          <el-input v-model="form.mobile" maxlength="32" data-testid="user-form-mobile" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" maxlength="128" data-testid="user-form-email" />
        </el-form-item>
        <el-form-item label="性别">
          <DictSelect v-model="form.gender" dict-type="gender" placeholder="未选择" />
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
            data-testid="user-form-remark"
          />
        </el-form-item>
        <el-form-item label="头像">
          <FileUpload
            v-model="form.avatar"
            accept=".jpg,.jpeg,.png,.gif,.webp,.bmp"
            hint="支持图片分片上传、sha256 秒传与断点续传；成功后回填头像文件 ID。"
          />
        </el-form-item>
      </el-form>
    </EditDialog>

    <EditDialog
      v-model="resetVisible"
      title="重置密码"
      :submitting="resetSaving"
      width="460px"
      confirm-text="重置"
      @confirm="saveReset"
    >
      <el-alert
        :closable="false"
        show-icon
        type="warning"
        :title="`即将重置用户「${resetTarget?.username ?? ''}」的密码`"
        class="reset-alert"
      />
      <el-form ref="resetFormRef" :model="resetForm" :rules="resetRules" label-width="92px">
        <el-form-item label="新密码" prop="newPassword">
          <el-input
            v-model="resetForm.newPassword"
            type="password"
            show-password
            maxlength="128"
            autocomplete="new-password"
            placeholder="请输入新密码"
            data-testid="user-reset-password"
          />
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

.admin-page__head code {
  padding: 1px 5px;
  border-radius: 4px;
  color: var(--el-color-primary);
  font-size: 12px;
  background: var(--el-color-primary-light-9);
}

.user-role-tag {
  margin: 2px 4px 2px 0;
}

.muted-text {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.reset-alert {
  margin-bottom: 14px;
}
</style>
