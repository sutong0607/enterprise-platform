<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import ProTable from '../../../components/ProTable.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  createTenant,
  getTenant,
  listTenants,
  purgeTenant,
  updateTenant,
  updateTenantStatus,
} from '../../../api/system'
import { formatDateTime } from '../../../utils/format'
import { notifySuccess, notifyWarning } from '../../../utils/notify'
import type { TenantCreatePayload, TenantUpdatePayload, TenantView } from '../../../types/system'
import type { ProTableColumn, ProTableQuery, ProTableResult } from '../../../types/table'

defineOptions({ name: 'SystemTenantView' })

const tableRef = ref()
const searching = ref(false)
const filters = reactive({ keyword: '', status: '', packageCode: '' })

const columns: ProTableColumn[] = [
  { key: 'tenantCode', prop: 'tenantCode', label: '租户编码', minWidth: 150 },
  { key: 'tenantName', prop: 'tenantName', label: '租户名称', minWidth: 160 },
  { key: 'packageCode', label: '套餐', width: 100, slotName: 'packageCode' },
  { key: 'status', label: '状态', width: 84, slotName: 'status' },
  { key: 'quota', label: '用户数 / 配额', width: 126, slotName: 'quota' },
  { key: 'expireAt', label: '到期时间', width: 178, slotName: 'expireAt' },
  { key: 'contactName', prop: 'contactName', label: '联系人', minWidth: 100 },
  { key: 'contactPhone', prop: 'contactPhone', label: '联系电话', minWidth: 130 },
  { key: 'createdAt', label: '创建时间', width: 178, slotName: 'createdAt' },
  {
    key: 'actions',
    label: '操作',
    width: 214,
    slotName: 'actions',
    align: 'right',
    hideable: false,
  },
]

function loadTenants(query: ProTableQuery): Promise<ProTableResult<TenantView>> {
  return listTenants({
    page: query.page,
    size: query.size,
    keyword: filters.keyword.trim() || undefined,
    status: filters.status === '' ? undefined : filters.status,
    packageCode: filters.packageCode || undefined,
  })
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
  filters.packageCode = ''
  await handleSearch()
}

function refresh(): void {
  void tableRef.value?.reload()
}

// ---------------------------------------------------------------- create / edit

const dialogVisible = ref(false)
const dialogTitle = ref('新增租户')
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  tenantCode: '',
  tenantName: '',
  contactName: '',
  contactPhone: '',
  contactEmail: '',
  status: '1',
  expireAt: '',
  maxUserCount: 0,
  packageCode: 'STANDARD',
  remark: '',
  adminUsername: 'admin',
  adminPassword: '',
  adminNickname: '租户管理员',
})

const rules: FormRules = {
  tenantCode: [
    { required: true, whitespace: true, message: '租户编码不能为空', trigger: 'blur' },
    {
      pattern: /^[A-Za-z][A-Za-z0-9_-]{1,63}$/,
      message: '以字母开头，只能包含字母、数字、下划线和短横线',
      trigger: 'blur',
    },
  ],
  tenantName: [
    { required: true, whitespace: true, message: '租户名称不能为空', trigger: 'blur' },
    { max: 128, message: 'tenantName 长度不能超过 128', trigger: 'blur' },
  ],
  contactName: [{ max: 64, message: 'contactName 长度不能超过 64', trigger: 'blur' }],
  contactPhone: [{ max: 32, message: 'contactPhone 长度不能超过 32', trigger: 'blur' }],
  contactEmail: [
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
    { max: 128, message: 'contactEmail 长度不能超过 128', trigger: 'blur' },
  ],
  remark: [{ max: 500, message: 'remark 长度不能超过 500', trigger: 'blur' }],
  adminUsername: [{ max: 64, message: 'adminUsername 长度不能超过 64', trigger: 'blur' }],
  adminPassword: [
    { required: true, message: '初始密码不能为空', trigger: 'blur' },
    { min: 8, max: 128, message: '初始密码长度需为 8–128', trigger: 'blur' },
  ],
  adminNickname: [{ max: 64, message: 'adminNickname 长度不能超过 64', trigger: 'blur' }],
}

function toEditableDate(value: string | null): string {
  return value ? formatDateTime(value) : ''
}

function resetForm(row?: TenantView): void {
  form.tenantCode = row?.tenantCode ?? ''
  form.tenantName = row?.tenantName ?? ''
  form.contactName = row?.contactName ?? ''
  form.contactPhone = row?.contactPhone ?? ''
  form.contactEmail = row?.contactEmail ?? ''
  form.status = String(row?.status ?? 1)
  form.expireAt = toEditableDate(row?.expireAt ?? null)
  form.maxUserCount = row?.maxUserCount ?? 0
  form.packageCode = row?.packageCode ?? 'STANDARD'
  form.remark = row?.remark ?? ''
  form.adminUsername = 'admin'
  form.adminPassword = ''
  form.adminNickname = '租户管理员'
}

function openCreate(): void {
  editingId.value = null
  dialogTitle.value = '新增租户'
  resetForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function openEdit(row: TenantView): Promise<void> {
  editingId.value = row.id
  dialogTitle.value = '编辑租户'
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
  try {
    const detail = await getTenant(row.id)
    if (editingId.value === row.id) resetForm(detail)
  } catch {
    // The request layer already shows the backend message; keep the row snapshot.
  }
}

async function saveTenant(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const common = {
      tenantName: form.tenantName.trim(),
      contactName: form.contactName.trim(),
      contactPhone: form.contactPhone.trim(),
      contactEmail: form.contactEmail.trim(),
      status: Number(form.status),
      expireAt: form.expireAt || '',
      maxUserCount: form.maxUserCount ?? 0,
      packageCode: form.packageCode || 'STANDARD',
      remark: form.remark,
    }
    if (editingId.value) {
      const payload: TenantUpdatePayload = {
        ...common,
        tenantCode: form.tenantCode.trim(),
      }
      await updateTenant(editingId.value, payload)
      notifySuccess('租户已更新')
    } else {
      const payload: TenantCreatePayload = {
        ...common,
        tenantCode: form.tenantCode.trim(),
        adminUsername: form.adminUsername.trim() || 'admin',
        adminPassword: form.adminPassword,
        adminNickname: form.adminNickname.trim() || undefined,
      }
      await createTenant(payload)
      notifySuccess('租户已创建，初始管理员可使用该租户编码登录')
    }
    dialogVisible.value = false
    await tableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- status toggle

const statusChangingId = ref<string | null>(null)

async function toggleStatus(row: TenantView): Promise<void> {
  if (statusChangingId.value) return
  if (row.id === '1' && row.status === 1) {
    notifyWarning('默认租户不可停用')
    return
  }
  statusChangingId.value = row.id
  try {
    await updateTenantStatus(row.id, row.status === 1 ? 0 : 1)
    notifySuccess(row.status === 1 ? '租户已停用' : '租户已启用')
    await tableRef.value?.reload()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    statusChangingId.value = null
  }
}

// ---------------------------------------------------------------- purge (V14 lifecycle)

const purgeVisible = ref(false)
const purgeTarget = ref<TenantView | null>(null)
const purgeReason = ref('')
const purging = ref(false)

function openPurge(row: TenantView): void {
  purgeTarget.value = row
  purgeReason.value = ''
  purgeVisible.value = true
}

async function confirmPurge(): Promise<void> {
  if (purging.value || !purgeTarget.value) return
  const reason = purgeReason.value.trim()
  if (!reason) {
    notifyWarning('请输入销毁原因')
    return
  }
  purging.value = true
  try {
    await purgeTenant(purgeTarget.value.id, reason)
    notifySuccess('租户已归档并销毁')
    purgeVisible.value = false
    await tableRef.value?.search()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    purging.value = false
  }
}
</script>

<template>
  <div class="admin-page" data-testid="tenant-page">
    <header class="admin-page__head">
      <div>
        <h1>租户管理</h1>
        <p>平台级租户目录：租户资料、启停、套餐与用户配额、到期时间；仅平台管理员可操作。</p>
      </div>
    </header>

    <SearchForm :loading="searching" @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="租户编码 / 名称 / 联系人"
          clearable
          maxlength="128"
          data-testid="tenant-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="tenant_status" placeholder="全部" />
      </el-form-item>
      <el-form-item label="套餐">
        <DictSelect v-model="filters.packageCode" dict-type="tenant_package" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <ProTable
      ref="tableRef"
      :columns="columns"
      :load="loadTenants"
      row-key="id"
      data-testid="tenant-table"
    >
      <template #toolbar>
        <el-button
          v-auth="'system:tenant:create'"
          type="primary"
          data-testid="tenant-create"
          @click="openCreate"
        >
          新增租户
        </el-button>
        <el-button data-testid="tenant-refresh" @click="refresh">刷新</el-button>
      </template>

      <template #packageCode="{ row }">
        <DictTag dict-type="tenant_package" :value="row.packageCode" />
      </template>
      <template #status="{ row }">
        <DictTag dict-type="tenant_status" :value="row.status" />
      </template>
      <template #quota="{ row }">
        {{ row.userCount }} /
        {{ row.maxUserCount === 0 ? '不限' : row.maxUserCount }}
      </template>
      <template #expireAt="{ row }">{{ formatDateTime(row.expireAt) }}</template>
      <template #createdAt="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      <template #actions="{ row }">
        <el-button
          v-auth="'system:tenant:update'"
          link
          type="primary"
          :data-testid="`tenant-edit-${row.id}`"
          @click="openEdit(row)"
        >
          编辑
        </el-button>
        <el-button
          v-auth="'system:tenant:update'"
          link
          :type="row.status === 1 ? 'warning' : 'success'"
          :disabled="row.id === '1' && row.status === 1"
          :loading="statusChangingId === row.id"
          :data-testid="`tenant-toggle-${row.id}`"
          @click="toggleStatus(row)"
        >
          {{ row.status === 1 ? '停用' : '启用' }}
        </el-button>
        <el-button
          v-if="row.id !== '1'"
          v-auth="'system:tenant:delete'"
          link
          type="danger"
          :data-testid="`tenant-purge-${row.id}`"
          @click="openPurge(row)"
        >
          销毁
        </el-button>
      </template>
    </ProTable>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="720px"
      @confirm="saveTenant"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" @submit.prevent>
        <el-form-item label="租户编码" prop="tenantCode">
          <el-input
            v-model="form.tenantCode"
            :disabled="editingId !== null"
            maxlength="64"
            placeholder="例如 acme"
            data-testid="tenant-form-code"
          />
          <span v-if="editingId !== null" class="form-tip">租户编码创建后不可修改</span>
        </el-form-item>
        <el-form-item label="租户名称" prop="tenantName">
          <el-input
            v-model="form.tenantName"
            maxlength="128"
            placeholder="请输入租户名称"
            data-testid="tenant-form-name"
          />
        </el-form-item>
        <el-form-item label="联系人" prop="contactName">
          <el-input v-model="form.contactName" maxlength="64" data-testid="tenant-form-contact" />
        </el-form-item>
        <el-form-item label="联系电话" prop="contactPhone">
          <el-input v-model="form.contactPhone" maxlength="32" data-testid="tenant-form-phone" />
        </el-form-item>
        <el-form-item label="联系邮箱" prop="contactEmail">
          <el-input v-model="form.contactEmail" maxlength="128" data-testid="tenant-form-email" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <DictSelect
            v-model="form.status"
            dict-type="tenant_status"
            :clearable="false"
            data-testid="tenant-form-status"
          />
        </el-form-item>
        <el-form-item label="套餐" prop="packageCode">
          <DictSelect
            v-model="form.packageCode"
            dict-type="tenant_package"
            :clearable="false"
            data-testid="tenant-form-package"
          />
          <span class="form-tip">租户展示/管理元数据，不对应计费套餐。</span>
        </el-form-item>
        <el-form-item label="到期时间" prop="expireAt">
          <el-date-picker
            v-model="form.expireAt"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="留空表示不过期"
            style="width: 100%"
            data-testid="tenant-form-expire"
          />
        </el-form-item>
        <el-form-item label="用户配额" prop="maxUserCount">
          <el-input-number
            v-model="form.maxUserCount"
            :min="0"
            :max="1000000"
            :step="10"
            data-testid="tenant-form-max-users"
          />
          <span class="form-tip">最大用户数，0 表示不限制。</span>
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            data-testid="tenant-form-remark"
          />
        </el-form-item>

        <template v-if="editingId === null">
          <el-divider content-position="left">初始租户管理员</el-divider>
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="保存后即可用「租户编码 + 该账号密码」登录；新租户默认只有工作台页面。"
          />
          <el-form-item label="管理员账号" prop="adminUsername">
            <el-input
              v-model="form.adminUsername"
              maxlength="64"
              placeholder="默认 admin"
              data-testid="tenant-form-admin-username"
            />
          </el-form-item>
          <el-form-item label="初始密码" prop="adminPassword">
            <el-input
              v-model="form.adminPassword"
              type="password"
              show-password
              maxlength="128"
              placeholder="8–128 位"
              data-testid="tenant-form-admin-password"
            />
          </el-form-item>
          <el-form-item label="管理员昵称" prop="adminNickname">
            <el-input
              v-model="form.adminNickname"
              maxlength="64"
              data-testid="tenant-form-admin-nickname"
            />
          </el-form-item>
        </template>
      </el-form>
    </EditDialog>

    <el-dialog
      v-model="purgeVisible"
      title="销毁租户"
      width="560px"
      data-testid="tenant-purge-dialog"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="销毁将先写入 sys_tenant_archive 归档，再物理删除该租户的全部数据，且不可恢复。"
      />
      <p v-if="purgeTarget" class="purge-target">
        租户：<strong>{{ purgeTarget.tenantName }}</strong
        >（{{ purgeTarget.tenantCode }}）
      </p>
      <el-form label-width="90px">
        <el-form-item label="销毁原因" required>
          <el-input
            v-model="purgeReason"
            type="textarea"
            :rows="3"
            maxlength="500"
            placeholder="必填，将记入归档记录"
            data-testid="tenant-purge-reason"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="purging" @click="purgeVisible = false">取消</el-button>
        <el-button
          type="danger"
          :loading="purging"
          data-testid="tenant-purge-confirm"
          @click="confirmPurge"
        >
          确认销毁
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-page {
  display: grid;
  gap: 0;
}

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

.form-tip {
  margin-left: 10px;
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

.purge-target {
  margin: 14px 0;
  color: var(--app-text, #0f172a);
  font-size: 13px;
}
</style>
