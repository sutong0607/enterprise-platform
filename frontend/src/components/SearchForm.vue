<script setup lang="ts">
import { ref } from 'vue'
import { ArrowDown, ArrowUp } from '@element-plus/icons-vue'

defineOptions({ name: 'SearchForm' })

withDefaults(defineProps<{ loading?: boolean }>(), { loading: false })
const emit = defineEmits<{ search: []; reset: [] }>()
const expanded = ref(false)

function handleSubmit(): void {
  emit('search')
}
</script>

<template>
  <el-form class="search-form" :inline="true" @submit.prevent="handleSubmit">
    <div class="search-form__row">
      <div class="search-form__fields">
        <slot />
      </div>
      <div class="search-form__actions">
        <el-button
          type="primary"
          native-type="submit"
          :loading="loading"
          data-testid="search-submit"
        >
          查询
        </el-button>
        <el-button data-testid="search-reset" @click="emit('reset')">重置</el-button>
        <el-button
          v-if="$slots.advanced"
          link
          type="primary"
          data-testid="search-toggle"
          @click="expanded = !expanded"
        >
          {{ expanded ? '收起' : '展开' }}
          <el-icon class="search-form__chevron">
            <ArrowUp v-if="expanded" />
            <ArrowDown v-else />
          </el-icon>
        </el-button>
      </div>
    </div>
    <div
      v-if="$slots.advanced && expanded"
      class="search-form__advanced"
      data-testid="search-advanced"
    >
      <slot name="advanced" />
    </div>
  </el-form>
</template>

<style scoped>
.search-form {
  margin-bottom: 14px;
  padding: 14px 16px 2px;
  border: 1px solid var(--app-border, #e5e9f1);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.search-form__row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 4px 12px;
}

.search-form__fields {
  display: flex;
  flex: 1 1 auto;
  flex-wrap: wrap;
  align-items: flex-start;
  min-width: 0;
}

.search-form__fields :deep(.el-form-item),
.search-form__advanced :deep(.el-form-item) {
  margin-right: 16px;
  margin-bottom: 12px;
}

.search-form__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 12px;
}

.search-form__advanced {
  display: flex;
  flex-wrap: wrap;
  padding-top: 12px;
  border-top: 1px dashed var(--app-border, #e2e8f0);
}

.search-form__chevron {
  margin-left: 2px;
}
</style>
