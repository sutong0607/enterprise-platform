<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'
import { listDepts, listMenus, listPermissions } from '../api/system'
import type { AdminMenuNode, DeptNode, PermissionView } from '../types/system'

defineOptions({ name: 'PermissionTreeSelect' })

type TreeKind = 'menu' | 'permission' | 'dept'

interface TreeNode {
  id: string
  label: string
  disabled?: boolean
  children?: TreeNode[]
}

const props = withDefaults(
  defineProps<{
    kind: TreeKind
    modelValue: string[]
    height?: string
  }>(),
  { height: '360px' },
)

const emit = defineEmits<{ 'update:modelValue': [value: string[]] }>()

const treeRef = ref()
const treeData = ref<TreeNode[]>([])
const loading = ref(false)
const errorMessage = ref<string | null>(null)
const treeKey = ref(0)
const parentOf = new Map<string, string | null>()
let loadSeq = 0

function buildMenuNodes(nodes: AdminMenuNode[], parentId: string | null, out: TreeNode[]): void {
  for (const node of nodes) {
    const id = String(node.id)
    parentOf.set(id, parentId)
    const suffix =
      node.menuType === 'M' ? '（目录）' : node.menuType === 'C' ? '（菜单）' : '（按钮）'
    const item: TreeNode = { id, label: `${node.menuName}${suffix}` }
    if (node.children?.length) {
      item.children = []
      buildMenuNodes(node.children, id, item.children)
    }
    out.push(item)
  }
}

function buildDeptNodes(nodes: DeptNode[]): TreeNode[] {
  return nodes.map((node) => {
    const item: TreeNode = {
      id: String(node.id),
      label: node.status === 0 ? `${node.deptName}（停用）` : node.deptName,
    }
    if (node.children?.length) item.children = buildDeptNodes(node.children)
    return item
  })
}

function buildPermissionTree(permissions: PermissionView[]): TreeNode[] {
  const groups = new Map<string, TreeNode[]>()
  for (const permission of permissions) {
    const module = permission.module || 'other'
    const items = groups.get(module) ?? []
    items.push({
      id: String(permission.id),
      label: `${permission.permissionName}（${permission.permissionCode}）`,
    })
    groups.set(module, items)
  }
  return [...groups.entries()].map(([module, children]) => ({
    id: `module:${module}`,
    label: `${module}（${children.length}）`,
    // Group nodes are synthetic keys filtered out before emitting; they must stay
    // enabled because Element Plus propagates a disabled parent to all children.
    children,
  }))
}

function normalizeMenuKeys(keys: string[]): string[] {
  const next = new Set(keys.map(String))
  for (const key of [...next]) {
    let parent = parentOf.get(key) ?? null
    while (parent) {
      next.add(parent)
      parent = parentOf.get(parent) ?? null
    }
  }
  return [...next]
}

function normalizeKeys(keys: string[]): string[] {
  const clean = keys.map(String).filter((key) => !key.startsWith('module:'))
  return props.kind === 'menu' ? normalizeMenuKeys(clean) : clean
}

function applyChecked(): void {
  const keys = normalizeKeys(props.modelValue ?? [])
  treeRef.value?.setCheckedKeys(keys, false)
}

async function loadTree(): Promise<void> {
  const seq = ++loadSeq
  loading.value = true
  errorMessage.value = null
  treeData.value = []
  parentOf.clear()
  try {
    let nodes: TreeNode[]
    if (props.kind === 'menu') {
      nodes = []
      buildMenuNodes(await listMenus(), null, nodes)
    } else if (props.kind === 'permission') {
      nodes = buildPermissionTree(await listPermissions())
    } else {
      nodes = buildDeptNodes(await listDepts())
    }
    if (seq !== loadSeq) return
    treeData.value = nodes
    treeKey.value += 1
    loading.value = false
    await nextTick()
    if (seq === loadSeq) applyChecked()
  } catch (cause) {
    if (seq !== loadSeq) return
    loading.value = false
    errorMessage.value = cause instanceof Error ? cause.message : '数据加载失败'
  }
}

function handleCheck(): void {
  const checked = (treeRef.value?.getCheckedKeys(false) ?? []).map(String)
  const clean = checked.filter((key: string) => !key.startsWith('module:'))
  emit('update:modelValue', props.kind === 'menu' ? normalizeMenuKeys(clean) : clean)
}

onMounted(() => {
  void loadTree()
})

watch(
  () => props.kind,
  () => {
    void loadTree()
  },
)

watch(
  () => props.modelValue,
  () => {
    void nextTick(() => applyChecked())
  },
  { deep: true },
)
</script>

<template>
  <div class="permission-tree" :data-kind="kind" data-testid="permission-tree">
    <div v-if="errorMessage" class="permission-tree__error">
      <el-alert :title="errorMessage" type="error" show-icon :closable="false" />
      <el-button type="primary" size="small" @click="loadTree">重试</el-button>
    </div>
    <el-skeleton v-else-if="loading" :rows="5" animated />
    <template v-else>
      <div v-if="treeData.length" class="permission-tree__scroll" :style="{ height }">
        <el-tree
          ref="treeRef"
          :key="treeKey"
          :data="treeData"
          node-key="id"
          show-checkbox
          check-strictly
          default-expand-all
          :expand-on-click-node="false"
          :props="{ label: 'label', children: 'children', disabled: 'disabled' }"
          @check="handleCheck"
        >
          <template #default="{ data }">
            <span class="permission-tree__label" :data-node-id="data.id">{{ data.label }}</span>
          </template>
        </el-tree>
      </div>
      <el-empty v-else description="暂无可分配的数据" :image-size="64" />
    </template>
  </div>
</template>

<style scoped>
.permission-tree {
  min-height: 120px;
}

.permission-tree__scroll {
  overflow: auto;
  padding: 6px 8px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 10px;
  background: var(--app-card, #fff);
}

.permission-tree__error {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
}

.permission-tree__label {
  font-size: 13px;
}

.permission-tree :deep(.el-tree-node__content) {
  height: 32px;
}

/* Permission group nodes are labels only: hide their synthetic checkbox. */
.permission-tree[data-kind='permission']
  :deep(.el-tree-node__content:has(.permission-tree__label[data-node-id^='module:']) .el-checkbox) {
  display: none;
}
</style>
