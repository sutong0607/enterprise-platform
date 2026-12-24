<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { searchGlobal } from '../api/search'
import type { SearchHit, SearchResponse } from '../types/search'
import { notifyError } from '../utils/notify'

defineOptions({ name: 'GlobalSearch' })

const router = useRouter()
const visible = ref(false)
const keyword = ref('')
const loading = ref(false)
const searched = ref(false)
const result = ref<SearchResponse | null>(null)
const inputRef = ref<{ focus: () => void } | null>(null)
let sequence = 0

function open(): void {
  visible.value = true
  void nextTick(() => inputRef.value?.focus())
}

function close(): void {
  visible.value = false
}

function reset(): void {
  keyword.value = ''
  searched.value = false
  result.value = null
  loading.value = false
}

async function runSearch(): Promise<void> {
  const query = keyword.value.trim()
  if (!query) {
    searched.value = false
    result.value = null
    return
  }
  const current = ++sequence
  loading.value = true
  try {
    const response = await searchGlobal({ keyword: query })
    if (current !== sequence) return
    result.value = response
    searched.value = true
  } catch (error) {
    if (current !== sequence) return
    searched.value = true
    result.value = null
    notifyError(error instanceof Error ? error.message : '搜索失败')
  } finally {
    if (current === sequence) loading.value = false
  }
}

function go(hit: SearchHit): void {
  visible.value = false
  if (!hit.url) return
  void router.push(hit.url).catch(() => undefined)
}

function onKeydown(event: KeyboardEvent): void {
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    if (visible.value) close()
    else open()
  }
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))

defineExpose({ open, close })
</script>

<template>
  <el-button
    class="search-trigger"
    text
    :aria-label="'全局搜索（⌘K）'"
    :data-active="visible ? 'true' : 'false'"
    data-testid="global-search-trigger"
    @click="open"
  >
    <el-icon :size="16"><Search /></el-icon>
    <span class="search-trigger-label">搜索</span>
    <kbd class="search-shortcut">⌘K</kbd>
  </el-button>

  <el-dialog
    v-model="visible"
    width="700px"
    top="9vh"
    :show-close="false"
    append-to-body
    class="global-search-dialog"
    data-testid="global-search-dialog"
    @closed="reset"
  >
    <template #header>
      <div class="search-head">
        <span class="search-title">全局搜索</span>
        <span class="search-hint">仅展示当前账号有权访问的客户、商机与知识库文档</span>
      </div>
    </template>
    <div class="global-search">
      <el-input
        ref="inputRef"
        v-model="keyword"
        size="large"
        clearable
        placeholder="输入关键词，回车搜索"
        data-testid="global-search-input"
        @keyup.enter="runSearch"
        @clear="reset"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
        <template #append>
          <el-button :loading="loading" data-testid="global-search-submit" @click="runSearch">
            搜索
          </el-button>
        </template>
      </el-input>

      <p v-if="result" class="search-summary" data-testid="global-search-summary">
        共 {{ result.total }} 条结果 · 引擎 {{ result.engine }} · {{ result.tookMs }} ms
      </p>

      <div v-if="result && result.groups.length > 0" class="search-results">
        <section
          v-for="group in result.groups"
          :key="group.type"
          class="search-group"
          data-testid="global-search-group"
        >
          <h4 class="group-title">
            {{ group.label }}
            <span class="group-count">{{ group.total }}</span>
          </h4>
          <button
            v-for="hit in group.items"
            :key="`${hit.type}-${hit.id}`"
            type="button"
            class="search-hit"
            data-testid="global-search-hit"
            @click="go(hit)"
          >
            <span class="hit-title">{{ hit.title }}</span>
            <span class="hit-snippet">{{ hit.snippet || '（无摘要）' }}</span>
          </button>
        </section>
      </div>
      <el-empty
        v-else-if="searched && !loading"
        description="没有找到你有权访问的结果"
        :image-size="72"
        data-testid="global-search-empty"
      />
      <p v-else-if="!searched" class="search-tip">
        支持按客户名称/编号、商机名称/描述、知识库标题与正文搜索。
      </p>
    </div>
  </el-dialog>
</template>

<style scoped>
.search-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 9px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 8px;
  background: var(--app-bg, #f8fafc);
}
.search-trigger-label {
  font-size: 13px;
}
.search-shortcut {
  padding: 1px 5px;
  border: 1px solid var(--app-border, #dfe5ee);
  border-radius: 4px;
  color: #64748b;
  font-size: 11px;
  line-height: 1.4;
  background: #fff;
}
.search-head {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.search-title {
  font-size: 16px;
  font-weight: 650;
}
.search-hint {
  color: #64748b;
  font-size: 12px;
  font-weight: 400;
}
.global-search {
  min-height: 220px;
}
.search-summary {
  margin: 12px 0 0;
  color: #64748b;
  font-size: 12px;
}
.search-results {
  max-height: 58vh;
  margin-top: 8px;
  overflow: auto;
}
.search-group + .search-group {
  margin-top: 14px;
}
.group-title {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 8px 0 6px;
  color: #334155;
  font-size: 13px;
}
.group-count {
  color: #64748b;
  font-size: 12px;
  font-weight: 400;
}
.search-hit {
  display: flex;
  flex-direction: column;
  gap: 3px;
  width: 100%;
  padding: 9px 10px;
  border: 1px solid transparent;
  border-radius: 8px;
  text-align: left;
  background: transparent;
  cursor: pointer;
}
.search-hit:hover,
.search-hit:focus-visible {
  border-color: #bfdbfe;
  outline: none;
  background: #eff6ff;
}
.hit-title {
  color: #1d4ed8;
  font-size: 14px;
  font-weight: 600;
}
.hit-snippet {
  color: #475569;
  font-size: 12px;
  line-height: 1.55;
}
.search-tip {
  margin: 28px 0 0;
  color: #64748b;
  font-size: 13px;
  text-align: center;
}
@media (max-width: 720px) {
  .search-trigger-label,
  .search-shortcut {
    display: none;
  }
}
</style>
