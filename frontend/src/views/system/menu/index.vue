<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import ConfirmDelete from '../../../components/ConfirmDelete.vue'
import DictSelect from '../../../components/DictSelect.vue'
import DictTag from '../../../components/DictTag.vue'
import EditDialog from '../../../components/EditDialog.vue'
import SearchForm from '../../../components/SearchForm.vue'
import { createMenu, deleteMenu, listMenus, updateMenu } from '../../../api/system'
import { notifySuccess } from '../../../utils/notify'
import { filterTree, flattenTree } from '../../../utils/table'
import type { AdminMenuNode, MenuSavePayload } from '../../../types/system'

defineOptions({ name: 'SystemMenuView' })

const loading = ref(false)
const errorMessage = ref<string | null>(null)
const menus = ref<AdminMenuNode[]>([])
const filters = reactive({ keyword: '', menuType: '', status: '' })

const allFlat = computed(() => flattenTree(menus.value, (node) => node.children))
const filteredMenus = computed(() => {
  const keyword = filters.keyword.trim().toLowerCase()
  return filterTree(
    menus.value,
    (node) => node.children,
    (node) =>
      (!keyword ||
        node.menuName.toLowerCase().includes(keyword) ||
        (node.permissionCode ?? '').toLowerCase().includes(keyword) ||
        (node.routePath ?? '').toLowerCase().includes(keyword)) &&
      (filters.menuType === '' || node.menuType === filters.menuType) &&
      (filters.status === '' || String(node.status) === String(filters.status)),
  )
})

async function loadMenus(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    menus.value = await listMenus()
  } catch (cause) {
    errorMessage.value = cause instanceof Error ? cause.message : '菜单数据加载失败'
    menus.value = []
  } finally {
    loading.value = false
  }
}

async function handleSearch(): Promise<void> {
  await loadMenus()
}

async function handleReset(): Promise<void> {
  filters.keyword = ''
  filters.menuType = ''
  filters.status = ''
  await loadMenus()
}

onMounted(() => {
  void loadMenus()
})

// ---------------------------------------------------------------- create / edit

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const dialogTitle = computed(() => (dialogMode.value === 'create' ? '新增菜单' : '编辑菜单'))
const editingId = ref<string | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  parentId: '0',
  menuName: '',
  menuType: 'M',
  routePath: '',
  componentPath: '',
  redirect: '',
  icon: '',
  permissionCode: '',
  sortNo: 0,
  visible: '1',
  status: '1',
})

const rules: FormRules = {
  menuName: [
    { required: true, whitespace: true, message: 'menuName 不能为空', trigger: 'blur' },
    { max: 64, message: 'menuName 长度不能超过 64', trigger: 'blur' },
  ],
  menuType: [{ required: true, message: 'menuType 不能为空', trigger: 'change' }],
  routePath: [{ max: 255, message: 'routePath 长度不能超过 255', trigger: 'blur' }],
  componentPath: [{ max: 255, message: 'componentPath 长度不能超过 255', trigger: 'blur' }],
  redirect: [{ max: 255, message: 'redirect 长度不能超过 255', trigger: 'blur' }],
  icon: [{ max: 128, message: 'icon 长度不能超过 128', trigger: 'blur' }],
  permissionCode: [
    { max: 128, message: 'permissionCode 长度不能超过 128', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (form.menuType === 'F' && String(value ?? '').trim() === '') {
          callback(new Error('按钮类型菜单必须填写权限码'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
}

const parentOptions = computed(() => {
  const excluded = new Set<string>()
  if (editingId.value) {
    const find = (nodes: AdminMenuNode[]): AdminMenuNode | null => {
      for (const node of nodes) {
        if (String(node.id) === editingId.value) return node
        const found = find(node.children ?? [])
        if (found) return found
      }
      return null
    }
    const collect = (node: AdminMenuNode): void => {
      excluded.add(String(node.id))
      for (const child of node.children ?? []) collect(child)
    }
    const current = find(menus.value)
    if (current) collect(current)
  }
  return flattenTree(menus.value, (node) => node.children)
    .filter(({ node }) => node.menuType !== 'F' && !excluded.has(String(node.id)))
    .map(({ node, depth }) => ({
      id: String(node.id),
      label: `${'\u3000'.repeat(depth)}${node.menuName}`,
    }))
})

function resetForm(row?: AdminMenuNode): void {
  form.parentId = row?.parentId && String(row.parentId) !== '0' ? String(row.parentId) : '0'
  form.menuName = row?.menuName ?? ''
  form.menuType = row?.menuType ?? 'C'
  form.routePath = row?.routePath ?? ''
  form.componentPath = row?.componentPath ?? ''
  form.redirect = row?.redirect ?? ''
  form.icon = row?.icon ?? ''
  form.permissionCode = row?.permissionCode ?? row?.perms ?? ''
  form.sortNo = row?.sortNo ?? 0
  form.visible = String(row?.visible ?? 1)
  form.status = String(row?.status ?? 1)
}

function openCreate(parent?: AdminMenuNode): void {
  dialogMode.value = 'create'
  editingId.value = null
  resetForm()
  form.parentId = parent ? String(parent.id) : '0'
  form.menuType = parent?.menuType === 'C' ? 'F' : parent?.menuType === 'M' ? 'C' : 'M'
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: AdminMenuNode): void {
  dialogMode.value = 'edit'
  editingId.value = row.id
  resetForm(row)
  dialogVisible.value = true
  void nextTick(() => formRef.value?.clearValidate())
}

async function saveMenu(): Promise<void> {
  if (saving.value || !formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: MenuSavePayload = {
      parentId: form.parentId || '0',
      menuName: form.menuName.trim(),
      menuType: form.menuType,
      routePath: form.routePath.trim(),
      componentPath: form.componentPath.trim(),
      redirect: form.redirect.trim(),
      icon: form.icon.trim(),
      permissionCode: form.permissionCode.trim(),
      sortNo: form.sortNo,
      visible: Number(form.visible),
      status: Number(form.status),
    }
    if (dialogMode.value === 'create') {
      await createMenu(payload)
      notifySuccess('菜单已创建')
    } else if (editingId.value) {
      await updateMenu(editingId.value, payload)
      notifySuccess('菜单已更新')
    }
    dialogVisible.value = false
    await loadMenus()
  } catch {
    // The request layer already shows the backend message.
  } finally {
    saving.value = false
  }
}

async function removeMenu(row: AdminMenuNode): Promise<void> {
  try {
    await deleteMenu(row.id)
    notifySuccess('菜单已删除')
    await loadMenus()
  } catch {
    // The request layer already shows the backend message (children guard).
  }
}
</script>

<template>
  <div class="admin-page">
    <header class="admin-page__head">
      <div>
        <h1>菜单管理</h1>
        <p>
          树表格维护 M（目录）/ C（页面）/
          F（按钮）菜单，含路由、组件标识、权限码、图标、排序与可见性。
        </p>
      </div>
    </header>

    <SearchForm @search="handleSearch" @reset="handleReset">
      <el-form-item label="关键字">
        <el-input
          v-model="filters.keyword"
          placeholder="菜单名称 / 路由 / 权限码"
          clearable
          maxlength="64"
          data-testid="menu-keyword"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="类型">
        <DictSelect v-model="filters.menuType" dict-type="menu_type" placeholder="全部" />
      </el-form-item>
      <el-form-item label="状态">
        <DictSelect v-model="filters.status" dict-type="user_status" placeholder="全部" />
      </el-form-item>
    </SearchForm>

    <section class="tree-card">
      <div class="tree-card__toolbar">
        <el-button
          v-auth="'system:menu:create'"
          type="primary"
          data-testid="menu-create"
          @click="openCreate()"
        >
          新增菜单
        </el-button>
        <el-button data-testid="menu-refresh" @click="loadMenus">刷新</el-button>
        <span class="tree-card__hint">共 {{ allFlat.length }} 个菜单节点（含按钮）</span>
      </div>

      <div v-if="errorMessage" class="tree-state" data-testid="menu-error">
        <el-alert :title="errorMessage" type="error" show-icon :closable="false" />
        <el-button type="primary" @click="loadMenus">重试</el-button>
      </div>
      <div v-else-if="loading" data-testid="menu-loading">
        <el-skeleton :rows="8" animated />
      </div>
      <el-empty v-else-if="!filteredMenus.length" description="暂无数据" data-testid="menu-empty" />
      <el-table
        v-else
        :data="filteredMenus"
        row-key="id"
        default-expand-all
        border
        class="menu-table"
        data-testid="menu-table"
      >
        <el-table-column prop="menuName" label="菜单名称" min-width="220" />
        <el-table-column label="类型" width="86">
          <template #default="{ row }">
            <DictTag dict-type="menu_type" :value="row.menuType" />
          </template>
        </el-table-column>
        <el-table-column prop="routePath" label="路由" min-width="156">
          <template #default="{ row }">{{ row.routePath || '—' }}</template>
        </el-table-column>
        <el-table-column prop="componentPath" label="组件标识" min-width="168">
          <template #default="{ row }">{{ row.componentPath || '—' }}</template>
        </el-table-column>
        <el-table-column label="权限码" min-width="170">
          <template #default="{ row }">{{ row.permissionCode || '—' }}</template>
        </el-table-column>
        <el-table-column prop="sortNo" label="排序" width="72" />
        <el-table-column label="可见" width="82">
          <template #default="{ row }">
            <DictTag dict-type="yes_no" :value="row.visible" />
          </template>
        </el-table-column>
        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <DictTag dict-type="user_status" :value="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="204" align="right" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.menuType !== 'F'"
              v-auth="'system:menu:create'"
              link
              type="primary"
              :data-testid="`menu-add-child-${row.id}`"
              @click="openCreate(row)"
            >
              新增子菜单
            </el-button>
            <el-button
              v-auth="'system:menu:update'"
              link
              type="primary"
              :data-testid="`menu-edit-${row.id}`"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <ConfirmDelete
              v-auth="'system:menu:delete'"
              link
              :data-testid="`menu-delete-${row.id}`"
              :message="`确定删除菜单「${row.menuName}」吗？存在子菜单时后端会拒绝删除。`"
              @confirm="removeMenu(row)"
            />
          </template>
        </el-table-column>
      </el-table>
    </section>

    <EditDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="saving"
      width="700px"
      top="5vh"
      @confirm="saveMenu"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="104px">
        <el-form-item label="上级菜单">
          <el-select
            v-model="form.parentId"
            filterable
            style="width: 100%"
            data-testid="menu-form-parent"
          >
            <el-option label="根菜单（无上级）" value="0" />
            <el-option
              v-for="item in parentOptions"
              :key="item.id"
              :label="item.label"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="菜单类型" prop="menuType">
          <DictSelect v-model="form.menuType" dict-type="menu_type" :clearable="false" />
          <span class="field-hint"
            >M 目录需要子节点才显示分组；C 页面生成路由；F 按钮不生成路由。</span
          >
        </el-form-item>
        <el-form-item label="菜单名称" prop="menuName">
          <el-input
            v-model="form.menuName"
            maxlength="64"
            placeholder="请输入菜单名称"
            data-testid="menu-form-name"
          />
        </el-form-item>
        <el-form-item label="路由路径" prop="routePath">
          <el-input
            v-model="form.routePath"
            maxlength="255"
            placeholder="如 /system/user（C 类型）"
            data-testid="menu-form-route"
          />
        </el-form-item>
        <el-form-item label="组件标识" prop="componentPath">
          <el-input
            v-model="form.componentPath"
            maxlength="255"
            placeholder="如 system/user/index，对应 views/system/user/index.vue"
            data-testid="menu-form-component"
          />
        </el-form-item>
        <el-form-item label="重定向" prop="redirect">
          <el-input v-model="form.redirect" maxlength="255" placeholder="可选" />
        </el-form-item>
        <el-form-item label="图标" prop="icon">
          <el-input
            v-model="form.icon"
            maxlength="128"
            placeholder="Element Plus 图标名，如 Setting"
            data-testid="menu-form-icon"
          />
        </el-form-item>
        <el-form-item label="权限码" prop="permissionCode">
          <el-input
            v-model="form.permissionCode"
            maxlength="128"
            placeholder="如 system:user:list（F 类型必填）"
            data-testid="menu-form-permission"
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="99999" controls-position="right" />
        </el-form-item>
        <el-form-item label="可见">
          <DictSelect v-model="form.visible" dict-type="yes_no" :clearable="false" />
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

.field-hint {
  margin-left: 10px;
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}
</style>
