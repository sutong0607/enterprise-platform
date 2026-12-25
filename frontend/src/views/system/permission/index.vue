<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import SearchForm from '../../../components/SearchForm.vue'
import {
  createPermission,
  deletePermission,
  listPermissions,
  updatePermission,
} from '../../../api/system'
import { confirmAction } from '../../../utils/confirm'
import { notifySuccess } from '../../../utils/notify'
import type { PermissionView } from '../../../types/system'

defineOptions({ name: 'SystemPermissionView' })

const allPermissions = ref<PermissionView[]>([])
const loading = ref(false)
const loadError = ref('')
const filters = reactive({ keyword: '', module: '' })
const deletingId = ref<string | null>(null)

const modules = computed(() =>
  Array.from(new Set(allPermissions.value.map((permission) => permission.module))).sort(),
)

const filteredPermissions = computed(() => {
  const keyword = filters.keyword.trim().toLowerCase()
  return allPermissions.value.filter((permission) => {
    if (filters.module && permission.module !== filters.module) return false
    if (!keyword) return true
    return (
      permission.permissionCode.toLowerCase().includes(keyword) ||
      permission.permissionName.toLowerCase().includes(keyword) ||
      permission.module.toLowerCase().includes(keyword)
    )
  })
})

const groups = computed(() => {
  const byModule = new Map<string, PermissionView[]>()
  for (const permission of filteredPermissions.value) {
    const items = byModule.get(permission.module) ?? []
    items.push(permission)
    byModule.set(permission.module, items)
  }
  return Array.from(byModule.entries())
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([module, items]) => ({ module, items }))
})

async function loadPermissions(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    allPermissions.value = await listPermissions()
  } catch (cause) {
    allPermissions.value = []
    loadError.value = cause instanceof Error ? cause.message : '权限点加载失败'
  } finally {
    loading.value = false
  }
}

function resetFilters(): void {
  filters.keyword = ''
  filters.module = ''
  void loadPermissions()
}

onMounted(() => {
  void loadPermissions()
})

// ---------------------------------------------------------------- create / edit

const dialogVisible = ref(false)
const dialogTitle = ref('新增权限点')
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  permissionCode: '',
  permissionName: '',
  description: '',
  status: '1',
})

const rules: FormRules = {
  permissionCode: [
    { required: true, whitespace: true, message: '权限码不能为空', trigger: 'blur' },
    {
      pattern: /^[a-z][a-z0-9_-]*(:[a-z][a-z0-9_-]*){2}$/,
      message: '格式应为 module:resource:action（小写字母、数字、_、-）',
      trigger: 'blur',
    },
  ],
  permissionName: [
    { required: true, whitespace: true, message: '权限名称不能为空', trigger: 'blur' },
    { max: 128, message: 'permissionName 长度不能超过 128', trigger: 'blur' },
  ],
  description: [{ max: 500, message: 'description 长度不能超过 500', trigger: 'blur' }],
}

function resetForm(row?: PermissionView): void {
  form.permissionCode = row?.permissionCode ?? ''
  form.permissionName = row?.permissionName ?? ''
  form.description = row?.description ?? ''
  form.status = String(row?.status ?? 1)
}

function openCreate(): void {
  editingId.value = null
  dialogTitle.value = '新增权限点'
  resetForm()
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: PermissionView): void {
  editingId.value = row.id
  dialogTitle.value = '编辑权限点'
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function savePermission(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (editingId.value) {
      await updatePermission(editingId.value, {
        permissionName: form.permissionName.trim(),
        description: form.description.trim(),
        status: Number(form.status),
      })
      notifySuccess('权限点已更新')
    } else {
      await createPermission({
        permissionCode: form.permissionCode.trim(),
        permissionName: form.permissionName.trim(),
        description: form.description.trim(),
        status: Number(form.status),
      })
      filters.keyword = ''
      filters.module = ''
      notifySuccess('权限点已创建，可在角色管理中分配')
    }
    dialogVisible.value = false
    await loadPermissions()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

async function removePermission(row: PermissionView): Promise<void> {
  const confirmed = await confirmAction(
    `确定删除权限点「${row.permissionCode}」吗？将同时移除它的角色授权，已缓存权限的用户会被立即刷新。`,
    '删除权限点',
  )
  if (!confirmed || deletingId.value) return
  deletingId.value = row.id
  try {
    await deletePermission(row.id)
    notifySuccess('权限点已删除')
    await loadPermissions()
  } catch {
    // The request layer already shows the backend message (for example a menu reference).
  } finally {
    deletingId.value = null
  }
}
</script>

<template>
  <div class="admin-page" data-testid="permission-page">
    <header class="admin-page__head">
      <div>
        <h1>权限点管理</h1>
        <p>
          按模块分组的权限点目录。权限码创建后不可修改（被 @PreAuthorize
          与菜单引用）；变更会清除命中用户的权限缓存，新增权限点可直接在角色管理中分配。
        </p>
      </div>
      <div class="summary" data-testid="permission-summary">
        {{ allPermissions.length }} 个权限点 · {{ modules.length }} 个模块
      </div>
    </header>

    <SearchForm @search="loadPermissions" @reset="resetFilters">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="权限码 / 名称 / 模块"
          clearable
          maxlength="128"
          data-testid="permission-keyword"
        />
      </el-form-item>
      <el-form-item label="模块">
        <el-select
          v-model="filters.module"
          clearable
          placeholder="全部模块"
          style="width: 160px"
          data-testid="permission-module-filter"
        >
          <el-option v-for="module in modules" :key="module" :label="module" :value="module" />
        </el-select>
      </el-form-item>
    </SearchForm>

    <div class="toolbar">
      <el-button
        v-auth="'system:permission:create'"
        type="primary"
        data-testid="permission-create"
        @click="openCreate"
      >
        新增权限点
      </el-button>
      <el-button data-testid="permission-refresh" :loading="loading" @click="loadPermissions">
        刷新
      </el-button>
    </div>

    <el-alert
      v-if="loadError"
      type="error"
      :closable="false"
      show-icon
      :title="loadError"
      data-testid="permission-load-error"
    />

    <div v-if="loading && allPermissions.length === 0" class="loading-tip">权限点加载中…</div>
    <el-empty
      v-else-if="!loading && groups.length === 0"
      description="没有匹配的权限点"
      data-testid="permission-empty"
    />

    <template v-else>
      <section
        v-for="group in groups"
        :key="group.module"
        class="permission-group"
        :data-testid="`permission-group-${group.module}`"
      >
        <header class="permission-group__head">
          <h2>{{ group.module }}</h2>
          <el-tag type="info" effect="plain" round>{{ group.items.length }} 个权限点</el-tag>
        </header>
        <el-table :data="group.items" row-key="id" size="small">
          <el-table-column label="权限名称" prop="permissionName" min-width="170" />
          <el-table-column label="权限码" min-width="240">
            <template #default="{ row }">
              <code class="permission-code">{{ row.permissionCode }}</code>
            </template>
          </el-table-column>
          <el-table-column label="资源 / 动作" min-width="140">
            <template #default="{ row }">{{ row.resource }} / {{ row.action }}</template>
          </el-table-column>
          <el-table-column label="状态" width="86">
            <template #default="{ row }">
              <DictTag dict-type="user_status" :value="row.status" />
            </template>
          </el-table-column>
          <el-table-column label="描述" min-width="220">
            <template #default="{ row }">{{ row.description || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="right">
            <template #default="{ row }">
              <el-button
                v-auth="'system:permission:update'"
                link
                type="primary"
                :data-testid="`permission-edit-${row.id}`"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                v-auth="'system:permission:delete'"
                link
                type="danger"
                :loading="deletingId === row.id"
                :data-testid="`permission-delete-${row.id}`"
                @click="removePermission(row)"
              >
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </template>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="640px"
      @confirm="savePermission"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px" @submit.prevent>
        <el-form-item label="权限码" prop="permissionCode">
          <el-input
            v-model="form.permissionCode"
            :disabled="editingId !== null"
            maxlength="128"
            placeholder="例如 crm:customer:export"
            data-testid="permission-form-code"
          />
          <span class="form-tip">
            {{
              editingId
                ? '权限码创建后不可修改'
                : '三段式 module:resource:action，自动拆分模块/资源/动作'
            }}
          </span>
        </el-form-item>
        <el-form-item label="权限名称" prop="permissionName">
          <el-input
            v-model="form.permissionName"
            maxlength="128"
            placeholder="例如 客户-导出"
            data-testid="permission-form-name"
          />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <DictSelect
            v-model="form.status"
            dict-type="user_status"
            :clearable="false"
            data-testid="permission-form-status"
          />
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="可选说明，便于角色分配时识别"
            data-testid="permission-form-description"
          />
        </el-form-item>
      </el-form>
    </EditDialog>
  </div>
</template>

<style scoped>
.admin-page {
  display: grid;
  gap: 14px;
}

.admin-page__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.admin-page__head h1 {
  margin: 0;
  color: var(--app-text, #0f172a);
  font-size: 24px;
  letter-spacing: -0.02em;
}

.admin-page__head p {
  max-width: 820px;
  margin: 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.summary {
  flex: none;
  padding: 7px 12px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 999px;
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
  white-space: nowrap;
}

.toolbar {
  display: flex;
  gap: 8px;
}

.loading-tip {
  padding: 28px;
  color: var(--app-text-muted, #64748b);
  text-align: center;
}

.permission-group {
  overflow: hidden;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.permission-group__head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--app-border, #e2e8f0);
  background: var(--app-fill, #f8fafc);
}

.permission-group__head h2 {
  margin: 0;
  color: var(--app-text, #0f172a);
  font-size: 15px;
}

.permission-code {
  padding: 2px 6px;
  border-radius: 5px;
  background: var(--app-fill, #f1f5f9);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}

.form-tip {
  display: block;
  width: 100%;
  margin-top: 4px;
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
  line-height: 1.5;
}
</style>
