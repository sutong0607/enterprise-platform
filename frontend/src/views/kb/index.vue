<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, FolderOpened, Search } from '@element-plus/icons-vue'
import {
  createKbDoc,
  createKbSpace,
  deleteKbDoc,
  getKbDoc,
  getKbOptions,
  listKbDocs,
  listKbSpaces,
  listKbVersions,
  publishKbDoc,
  rollbackKbDoc,
  updateKbDoc,
} from '../../api/kb'
import { searchGlobal } from '../../api/search'
import type {
  KbDocSavePayload,
  KbDocView,
  KbRoleOption,
  KbSpaceView,
  KbVersionView,
} from '../../types/kb'
import type { SearchHit } from '../../types/search'
import { buildKbTree, type KbTreeNode } from '../../utils/kbTree'
import { renderMarkdown } from '../../utils/markdown'
import { formatDateTime } from '../../utils/format'
import { notifySuccess } from '../../utils/notify'

defineOptions({ name: 'KbView' })

const route = useRoute()
const spaces = ref<KbSpaceView[]>([])
const spaceId = ref('')
const docs = ref<KbDocView[]>([])
const selectedDoc = ref<KbDocView | null>(null)
const roles = ref<KbRoleOption[]>([])
const loadingDocs = ref(false)
const docLoading = ref(false)

const searchKeyword = ref('')
const searchMode = ref(false)
const searching = ref(false)
const searchHits = ref<SearchHit[]>([])
const searchTotal = ref(0)

const treeData = computed(() => buildKbTree(docs.value))
const renderedContent = computed(() => renderMarkdown(selectedDoc.value?.content))
const directors = computed(() =>
  docs.value.filter((doc) => doc.docType === 'DIR' && doc.id !== docEditingId.value),
)

// ------------------------------------------------------------------ dialogs

const spaceDialogVisible = ref(false)
const spaceForm = reactive({
  spaceName: '',
  description: '',
  visibility: 'PUBLIC',
  visibleRoles: [] as string[],
})
const docDialogVisible = ref(false)
const docEditingId = ref<string | null>(null)
const docForm = reactive({
  parentId: '0',
  docName: '',
  docType: 'DOC',
  content: '',
  visibility: 'INHERIT',
  visibleRoles: [] as string[],
  sortNo: 0,
})
const versionDialogVisible = ref(false)
const versions = ref<KbVersionView[]>([])

async function loadRoles(): Promise<void> {
  try {
    const result = await getKbOptions()
    roles.value = result.roles
  } catch {
    roles.value = []
  }
}

async function loadSpaces(): Promise<void> {
  spaces.value = await listKbSpaces()
  if (!spaces.value.some((space) => space.id === spaceId.value)) {
    spaceId.value = spaces.value[0]?.id ?? ''
  }
  if (spaceId.value) await loadDocs()
  else docs.value = []
}

async function loadDocs(): Promise<void> {
  if (!spaceId.value) {
    docs.value = []
    return
  }
  loadingDocs.value = true
  try {
    docs.value = await listKbDocs(spaceId.value)
  } finally {
    loadingDocs.value = false
  }
}

async function onSpaceChange(): Promise<void> {
  selectedDoc.value = null
  searchMode.value = false
  searchKeyword.value = ''
  await loadDocs()
}

async function openDoc(id: string): Promise<void> {
  if (!id) return
  docLoading.value = true
  try {
    const doc = await getKbDoc(id)
    selectedDoc.value = doc
    if (doc.spaceId !== spaceId.value && spaces.value.some((space) => space.id === doc.spaceId)) {
      spaceId.value = doc.spaceId
      await loadDocs()
    }
  } finally {
    docLoading.value = false
  }
}

function onNodeClick(node: KbTreeNode): void {
  void openDoc(node.id)
}

async function runDocSearch(): Promise<void> {
  const keyword = searchKeyword.value.trim()
  if (!keyword) {
    searchMode.value = false
    searchHits.value = []
    searchTotal.value = 0
    await loadDocs()
    return
  }
  searching.value = true
  try {
    const response = await searchGlobal({ keyword, types: 'KB_DOC', limit: 20 })
    searchHits.value = response.groups.flatMap((group) => group.items)
    searchTotal.value = response.total
    searchMode.value = true
  } finally {
    searching.value = false
  }
}

async function openSearchHit(hit: SearchHit): Promise<void> {
  await openDoc(hit.id)
}

// ------------------------------------------------------------------ space dialog

function openCreateSpace(): void {
  spaceForm.spaceName = ''
  spaceForm.description = ''
  spaceForm.visibility = 'PUBLIC'
  spaceForm.visibleRoles = []
  spaceDialogVisible.value = true
}

async function submitSpace(): Promise<void> {
  if (!spaceForm.spaceName.trim()) {
    ElMessage.warning('请填写空间名称')
    return
  }
  const created = await createKbSpace({
    spaceName: spaceForm.spaceName.trim(),
    description: spaceForm.description.trim() || null,
    visibility: spaceForm.visibility,
    visibleRoles: spaceForm.visibility === 'ROLES' ? spaceForm.visibleRoles : [],
  })
  spaceDialogVisible.value = false
  await loadSpaces()
  spaceId.value = created.id
  await loadDocs()
  notifySuccess('知识库空间已创建')
}

// ------------------------------------------------------------------ doc dialog

function resetDocForm(type: string): void {
  docEditingId.value = null
  docForm.parentId = '0'
  docForm.docName = ''
  docForm.docType = type
  docForm.content = ''
  docForm.visibility = 'INHERIT'
  docForm.visibleRoles = []
  docForm.sortNo = 0
}

function openCreateDoc(type: string): void {
  if (!spaceId.value) {
    ElMessage.warning('请先创建或选择一个知识库空间')
    return
  }
  resetDocForm(type)
  docDialogVisible.value = true
}

function openEditDoc(): void {
  const doc = selectedDoc.value
  if (!doc) return
  docEditingId.value = doc.id
  docForm.parentId = doc.parentId || '0'
  docForm.docName = doc.docName
  docForm.docType = doc.docType
  docForm.content = doc.content ?? ''
  docForm.visibility = doc.visibility
  docForm.visibleRoles = [...doc.visibleRoles]
  docForm.sortNo = doc.sortNo
  docDialogVisible.value = true
}

async function submitDoc(): Promise<void> {
  if (!docForm.docName.trim()) {
    ElMessage.warning('请填写文档名称')
    return
  }
  const payload: KbDocSavePayload = {
    parentId: docForm.parentId,
    docName: docForm.docName.trim(),
    content: docForm.docType === 'DIR' ? null : docForm.content,
    visibility: docForm.visibility,
    visibleRoles: docForm.visibility === 'RESTRICTED' ? docForm.visibleRoles : [],
    sortNo: Number(docForm.sortNo) || 0,
  }
  let saved: KbDocView
  if (docEditingId.value) {
    saved = await updateKbDoc(docEditingId.value, payload)
    notifySuccess('文档已保存（已发布内容会回到草稿，需重新发布）')
  } else {
    saved = await createKbDoc({ ...payload, spaceId: spaceId.value, docType: docForm.docType })
    notifySuccess('文档已创建为草稿')
  }
  docDialogVisible.value = false
  await loadDocs()
  selectedDoc.value = saved
}

async function publishDoc(): Promise<void> {
  const doc = selectedDoc.value
  if (!doc) return
  await ElMessageBox.confirm(
    `确认发布「${doc.docName}」？发布后会生成新的不可变版本并进入全文搜索索引。`,
    '发布文档',
    { confirmButtonText: '发布', cancelButtonText: '取消', type: 'info' },
  )
  const published = await publishKbDoc(doc.id)
  selectedDoc.value = published
  await loadDocs()
  notifySuccess(`已发布 v${published.publishedVersion}`)
}

async function removeDoc(): Promise<void> {
  const doc = selectedDoc.value
  if (!doc) return
  await ElMessageBox.confirm(`确认删除「${doc.docName}」？`, '删除文档', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  })
  await deleteKbDoc(doc.id)
  selectedDoc.value = null
  await loadDocs()
  notifySuccess('文档已删除')
}

// ------------------------------------------------------------------ versions

async function openVersions(): Promise<void> {
  const doc = selectedDoc.value
  if (!doc) return
  versions.value = await listKbVersions(doc.id)
  versionDialogVisible.value = true
}

async function rollbackVersion(versionNo: number): Promise<void> {
  const doc = selectedDoc.value
  if (!doc) return
  await ElMessageBox.confirm(
    `确认回滚到 v${versionNo}？系统会追加一个新版本并重新索引，历史版本不会被删除。`,
    '回滚版本',
    { confirmButtonText: '回滚', cancelButtonText: '取消', type: 'warning' },
  )
  const rolled = await rollbackKbDoc(doc.id, versionNo)
  versionDialogVisible.value = false
  selectedDoc.value = rolled
  await loadDocs()
  notifySuccess(`已回滚到 v${versionNo}，生成新版本 v${rolled.publishedVersion}`)
}

function visibilityText(value: string): string {
  if (value === 'PUBLIC') return '公开'
  if (value === 'ROLES') return '指定角色'
  if (value === 'PRIVATE') return '私有'
  if (value === 'INHERIT') return '继承空间'
  if (value === 'RESTRICTED') return '指定角色'
  return value
}

watch(
  () => route.query.docId,
  (value) => {
    if (typeof value === 'string' && value && value !== selectedDoc.value?.id) {
      void openDoc(value)
    }
  },
)

onMounted(async () => {
  await Promise.all([loadRoles(), loadSpaces()])
  const docId = route.query.docId
  if (typeof docId === 'string' && docId) await openDoc(docId)
})
</script>

<template>
  <div class="kb-page" data-testid="kb-page">
    <aside class="kb-side">
      <div class="side-head">
        <span class="side-title">知识库</span>
        <el-button
          v-auth="'kb:space:create'"
          size="small"
          data-testid="kb-space-create"
          @click="openCreateSpace"
          >新建空间</el-button
        >
      </div>

      <el-select
        v-model="spaceId"
        placeholder="选择空间"
        style="width: 100%"
        data-testid="kb-space-select"
        @change="onSpaceChange"
      >
        <el-option
          v-for="space in spaces"
          :key="space.id"
          :label="`${space.spaceName}（${visibilityText(space.visibility)}）`"
          :value="space.id"
        />
      </el-select>

      <div class="doc-search">
        <el-input
          v-model="searchKeyword"
          placeholder="全文搜索知识库"
          clearable
          data-testid="kb-search-input"
          @keyup.enter="runDocSearch"
          @clear="runDocSearch"
        >
          <template #prefix
            ><el-icon><Search /></el-icon
          ></template>
        </el-input>
        <el-button
          :loading="searching"
          type="primary"
          plain
          data-testid="kb-search-button"
          @click="runDocSearch"
          >搜索</el-button
        >
      </div>

      <div class="tree-actions">
        <el-button
          v-auth="'kb:doc:edit'"
          size="small"
          :icon="FolderOpened"
          data-testid="kb-create-dir"
          @click="openCreateDoc('DIR')"
          >新建目录</el-button
        >
        <el-button
          v-auth="'kb:doc:edit'"
          size="small"
          type="primary"
          :icon="Document"
          data-testid="kb-create-doc"
          @click="openCreateDoc('DOC')"
          >新建文档</el-button
        >
        <el-button size="small" @click="loadDocs">刷新</el-button>
      </div>

      <div v-if="searchMode" class="search-results" data-testid="kb-search-results">
        <p class="search-total">全文搜索命中 {{ searchTotal }} 条（仅当前账号可见的已发布文档）</p>
        <button
          v-for="hit in searchHits"
          :key="hit.id"
          type="button"
          class="search-hit"
          data-testid="kb-search-result"
          @click="openSearchHit(hit)"
        >
          <span class="hit-title">{{ hit.title }}</span>
          <span class="hit-snippet">{{ hit.snippet }}</span>
        </button>
        <el-empty v-if="searchHits.length === 0" description="没有匹配的文档" :image-size="52" />
      </div>

      <el-scrollbar v-else class="tree-scroll">
        <el-tree
          v-loading="loadingDocs"
          :data="treeData"
          node-key="id"
          :props="{ label: 'label', children: 'children' }"
          default-expand-all
          highlight-current
          :expand-on-click-node="false"
          data-testid="kb-tree"
          @node-click="onNodeClick"
        >
          <template #default="{ data }">
            <span class="tree-node">
              <el-tag v-if="data.doc.docType === 'DIR'" size="small" type="info">目录</el-tag>
              <el-tag v-else-if="data.doc.status === 'PUBLISHED'" size="small" type="success"
                >已发布</el-tag
              >
              <el-tag v-else size="small" type="warning">草稿</el-tag>
              <span class="tree-label">{{ data.label }}</span>
            </span>
          </template>
        </el-tree>
        <el-empty
          v-if="!loadingDocs && treeData.length === 0"
          description="该空间还没有文档"
          :image-size="60"
        />
      </el-scrollbar>
    </aside>

    <section v-loading="docLoading" class="kb-main">
      <template v-if="selectedDoc">
        <header class="doc-head">
          <div class="doc-heading">
            <h2 class="doc-title" data-testid="kb-doc-title">{{ selectedDoc.docName }}</h2>
            <div class="doc-tags">
              <el-tag size="small" :type="selectedDoc.docType === 'DIR' ? 'info' : 'primary'">
                {{ selectedDoc.docType === 'DIR' ? '目录' : 'Markdown 文档' }}
              </el-tag>
              <el-tag
                size="small"
                :type="selectedDoc.status === 'PUBLISHED' ? 'success' : 'warning'"
              >
                {{ selectedDoc.status === 'PUBLISHED' ? '已发布' : '草稿' }}
              </el-tag>
              <el-tag size="small" type="info">当前草稿 v{{ selectedDoc.currentVersion }}</el-tag>
              <el-tag size="small" type="info"
                >可见性：{{ visibilityText(selectedDoc.visibility) }}</el-tag
              >
              <span class="doc-meta">更新于 {{ formatDateTime(selectedDoc.updatedAt) }}</span>
            </div>
          </div>
          <div class="doc-actions">
            <el-button v-auth="'kb:doc:edit'" data-testid="kb-doc-edit" @click="openEditDoc"
              >编辑</el-button
            >
            <el-button
              v-auth="'kb:doc:publish'"
              type="primary"
              data-testid="kb-doc-publish"
              @click="publishDoc"
              >发布</el-button
            >
            <el-button v-auth="'kb:doc:read'" data-testid="kb-doc-versions" @click="openVersions"
              >版本历史</el-button
            >
            <el-button
              v-auth="'kb:doc:delete'"
              type="danger"
              plain
              data-testid="kb-doc-delete"
              @click="removeDoc"
              >删除</el-button
            >
          </div>
        </header>

        <div v-if="selectedDoc.docType === 'DIR'" class="dir-placeholder">
          这是一个目录，请选择其下的文档进行查看或编辑。
        </div>
        <article
          v-else
          class="markdown-body"
          data-testid="kb-markdown"
          v-html="renderedContent"
        ></article>
      </template>
      <el-empty v-else description="从左侧知识库树选择文档，或使用全文搜索" />
    </section>

    <!-- create space -->
    <el-dialog
      v-model="spaceDialogVisible"
      title="新建知识库空间"
      width="560px"
      data-testid="kb-space-dialog"
    >
      <el-form label-width="100px" @submit.prevent>
        <el-form-item label="空间名称" required>
          <el-input
            v-model="spaceForm.spaceName"
            maxlength="128"
            data-testid="kb-space-name-input"
          />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="spaceForm.description" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
        <el-form-item label="可见性">
          <el-select
            v-model="spaceForm.visibility"
            style="width: 100%"
            data-testid="kb-space-visibility"
          >
            <el-option label="公开（有知识库权限即可见）" value="PUBLIC" />
            <el-option label="指定角色" value="ROLES" />
            <el-option label="私有（仅空间所有者/文档创建人）" value="PRIVATE" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="spaceForm.visibility === 'ROLES'" label="可见角色" required>
          <el-select
            v-model="spaceForm.visibleRoles"
            multiple
            style="width: 100%"
            data-testid="kb-space-roles"
          >
            <el-option v-for="role in roles" :key="role.id" :label="role.name" :value="role.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="spaceDialogVisible = false">取消</el-button>
        <el-button type="primary" data-testid="kb-space-submit" @click="submitSpace"
          >创建空间</el-button
        >
      </template>
    </el-dialog>

    <!-- create/edit document -->
    <el-dialog
      v-model="docDialogVisible"
      :title="docEditingId ? '编辑文档' : docForm.docType === 'DIR' ? '新建目录' : '新建文档'"
      width="860px"
      top="6vh"
      data-testid="kb-doc-dialog"
    >
      <el-form label-width="94px" @submit.prevent>
        <el-form-item label="名称" required>
          <el-input v-model="docForm.docName" maxlength="255" data-testid="kb-doc-name-input" />
        </el-form-item>
        <el-form-item v-if="!docEditingId" label="类型">
          <el-radio-group v-model="docForm.docType">
            <el-radio value="DOC">Markdown 文档</el-radio>
            <el-radio value="DIR">目录</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="父目录">
          <el-select v-model="docForm.parentId" style="width: 100%" data-testid="kb-doc-parent">
            <el-option label="根目录" value="0" />
            <el-option
              v-for="dir in directors"
              :key="dir.id"
              :label="dir.docName"
              :value="dir.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="可见性">
          <el-select
            v-model="docForm.visibility"
            style="width: 100%"
            data-testid="kb-doc-visibility"
          >
            <el-option label="继承空间可见性" value="INHERIT" />
            <el-option label="指定角色可见" value="RESTRICTED" />
            <el-option label="仅创建人可见" value="PRIVATE" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="docForm.visibility === 'RESTRICTED'" label="可见角色" required>
          <el-select
            v-model="docForm.visibleRoles"
            multiple
            style="width: 100%"
            data-testid="kb-doc-roles"
          >
            <el-option v-for="role in roles" :key="role.id" :label="role.name" :value="role.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="docForm.sortNo" :min="0" :max="99999" />
        </el-form-item>
        <el-form-item v-if="docForm.docType === 'DOC'" label="Markdown">
          <el-input
            v-model="docForm.content"
            type="textarea"
            :rows="15"
            placeholder="支持 Markdown：标题、粗体、列表、链接、行内代码与代码块"
            data-testid="kb-doc-content-input"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="docDialogVisible = false">取消</el-button>
        <el-button type="primary" data-testid="kb-doc-submit" @click="submitDoc">
          {{ docEditingId ? '保存草稿' : '创建' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- version history -->
    <el-dialog
      v-model="versionDialogVisible"
      title="版本历史（只追加，可回滚）"
      width="920px"
      data-testid="kb-version-dialog"
    >
      <el-table :data="versions" size="small" max-height="520" data-testid="kb-version-table">
        <el-table-column prop="versionNo" label="版本" width="70" />
        <el-table-column prop="docName" label="标题" min-width="180" />
        <el-table-column prop="remark" label="备注" min-width="150" />
        <el-table-column label="发布时间" width="180">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-auth="'kb:doc:rollback'"
              link
              type="primary"
              data-testid="kb-rollback"
              @click="rollbackVersion(row.versionNo)"
              >回滚到此版本</el-button
            >
          </template>
        </el-table-column>
        <el-table-column type="expand" width="36">
          <template #default="{ row }">
            <pre class="version-content">{{ row.content }}</pre>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="versions.length === 0" description="尚未发布过，暂无版本" :image-size="56" />
    </el-dialog>
  </div>
</template>

<style scoped>
.kb-page {
  display: grid;
  grid-template-columns: 330px minmax(0, 1fr);
  gap: 16px;
  min-height: calc(100vh - 150px);
}
.kb-side,
.kb-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 14px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 12px;
  background: #fff;
}
.kb-side {
  gap: 10px;
}
.side-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.side-title {
  color: #0f172a;
  font-size: 15px;
  font-weight: 650;
}
.doc-search {
  display: flex;
  gap: 6px;
}
.tree-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.tree-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.tree-scroll {
  flex: 1;
  min-height: 260px;
}
.tree-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
}
.tree-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tree-scroll :deep(.el-tree-node__content) {
  height: 34px;
}
.search-results {
  flex: 1;
  min-height: 120px;
  overflow: auto;
}
.search-total {
  margin: 2px 0 8px;
  color: #64748b;
  font-size: 12px;
}
.search-hit {
  display: flex;
  flex-direction: column;
  gap: 3px;
  width: 100%;
  padding: 8px 9px;
  border: 1px solid transparent;
  border-radius: 8px;
  text-align: left;
  background: transparent;
  cursor: pointer;
}
.search-hit:hover {
  border-color: #bfdbfe;
  background: #eff6ff;
}
.hit-title {
  color: #1d4ed8;
  font-size: 13px;
  font-weight: 600;
}
.hit-snippet {
  color: #475569;
  font-size: 12px;
  line-height: 1.5;
}
.kb-main {
  overflow: hidden;
}
.doc-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef2f7;
}
.doc-heading {
  min-width: 0;
}
.doc-title {
  margin: 0 0 8px;
  color: #0f172a;
  font-size: 22px;
  line-height: 1.3;
  word-break: break-word;
}
.doc-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.doc-meta {
  color: #64748b;
  font-size: 12px;
}
.doc-actions {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  flex-wrap: wrap;
}
.doc-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.dir-placeholder {
  margin: 32px 0;
  color: #64748b;
  text-align: center;
}
.markdown-body {
  flex: 1;
  min-height: 300px;
  overflow: auto;
  padding: 14px 2px 30px;
  color: #1f2937;
  font-size: 14px;
  line-height: 1.75;
  word-break: break-word;
}
.markdown-body :deep(h1),
.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4),
.markdown-body :deep(h5),
.markdown-body :deep(h6) {
  margin: 18px 0 8px;
  color: #0f172a;
  line-height: 1.35;
}
.markdown-body :deep(h1) {
  font-size: 24px;
}
.markdown-body :deep(h2) {
  font-size: 20px;
}
.markdown-body :deep(h3) {
  font-size: 17px;
}
.markdown-body :deep(a) {
  color: #2563eb;
  text-decoration: underline;
}
.markdown-body :deep(code) {
  padding: 1px 5px;
  border-radius: 4px;
  background: #eef2f7;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.9em;
}
.markdown-body :deep(pre.md-code) {
  padding: 12px 14px;
  border-radius: 8px;
  overflow: auto;
  background: #0f172a;
  color: #e2e8f0;
  line-height: 1.55;
}
.markdown-body :deep(pre.md-code code) {
  padding: 0;
  background: transparent;
  color: inherit;
}
.markdown-body :deep(blockquote) {
  margin: 8px 0;
  padding: 2px 12px;
  border-left: 3px solid #93c5fd;
  color: #475569;
  background: #f8fafc;
}
.markdown-body :deep(ul) {
  padding-left: 22px;
}
.version-content {
  max-height: 240px;
  margin: 0;
  padding: 10px 12px;
  overflow: auto;
  border-radius: 6px;
  background: #f8fafc;
  color: #334155;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-word;
}
@media (max-width: 980px) {
  .kb-page {
    grid-template-columns: 1fr;
  }
}
</style>
