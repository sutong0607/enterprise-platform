<script setup lang="ts">
import { storeToRefs } from 'pinia'
import { computed, onMounted } from 'vue'
import { useHealthStore } from '../stores/health'

type TagType = 'primary' | 'success' | 'info' | 'warning' | 'danger'

const healthStore = useHealthStore()
const { state, data, error, checkedAt, isUp } = storeToRefs(healthStore)

const statusLabel = computed(() => {
  if (state.value === 'idle') return '等待检查'
  if (state.value === 'loading') return '检查中'
  if (state.value === 'error') return '连接失败'
  return data.value?.status ?? 'UNKNOWN'
})

const statusTagType = computed<TagType>(() => {
  if (state.value === 'loading') return 'warning'
  if (state.value === 'success' && isUp.value) return 'success'
  if (state.value === 'success' || state.value === 'error') return 'danger'
  return 'info'
})

const checkedAtLabel = computed(() => {
  if (!checkedAt.value) return '尚未检查'
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'medium' }).format(
    checkedAt.value,
  )
})

const componentRows = computed(() =>
  Object.entries(data.value?.components ?? {}).map(([name, component]) => ({
    name,
    status: component.status ?? 'UNKNOWN',
  })),
)

onMounted(() => {
  void healthStore.check()
})
</script>

<template>
  <section class="hero">
    <el-tag type="info" effect="plain" round>Stage 0 · 仓库与骨架</el-tag>
    <h1>可运行的企业平台骨架</h1>
    <p class="hero-lead">
      前端通过 <code>/api</code> 代理访问 Spring Boot Actuator 健康检查，验证 Vue、Vite、Pinia
      与后端已经连通。
    </p>
  </section>

  <el-row :gutter="20" class="content-row">
    <el-col :xs="24" :md="14">
      <el-card class="panel" shadow="never">
        <template #header>
          <div class="panel-heading">
            <div>
              <span class="panel-title">后端健康状态</span>
              <span class="endpoint">GET /api/actuator/health</span>
            </div>
            <el-tag :type="statusTagType" effect="light">{{ statusLabel }}</el-tag>
          </div>
        </template>

        <div v-if="state === 'success'" class="status-success">
          <p class="status-line">
            后端健康状态：<strong>{{ statusLabel }}</strong>
          </p>
          <p class="muted">最近检查：{{ checkedAtLabel }}</p>
        </div>

        <div v-else-if="state === 'error'" class="status-error">
          <p class="status-line">
            后端健康状态：<strong>{{ statusLabel }}</strong>
          </p>
          <p class="error-detail">{{ error }}</p>
          <p class="muted">最近检查：{{ checkedAtLabel }}</p>
        </div>

        <div v-else class="status-loading">
          <p class="status-line">正在请求后端健康检查…</p>
        </div>

        <template v-if="componentRows.length">
          <el-divider />
          <ul class="component-list">
            <li v-for="row in componentRows" :key="row.name">
              <span>{{ row.name }}</span>
              <el-tag size="small" :type="row.status === 'UP' ? 'success' : 'danger'">
                {{ row.status }}
              </el-tag>
            </li>
          </ul>
        </template>

        <template #footer>
          <div class="panel-footer">
            <span class="muted">Vite 代理：/api → http://localhost:8080</span>
            <el-button type="primary" :loading="state === 'loading'" @click="healthStore.check">
              重新检查
            </el-button>
          </div>
        </template>
      </el-card>
    </el-col>

    <el-col :xs="24" :md="10">
      <el-card class="panel" shadow="never">
        <template #header>
          <div class="panel-heading">
            <span class="panel-title">骨架清单</span>
            <el-tag size="small" effect="plain">无业务逻辑</el-tag>
          </div>
        </template>
        <ul class="stack-list">
          <li><span>前端</span><strong>Vue 3.5 · Vite · TS</strong></li>
          <li><span>基础库</span><strong>Element Plus · Pinia · Vue Router 4</strong></li>
          <li><span>后端</span><strong>Spring Boot 4.0 · JDK 21</strong></li>
          <li><span>接口</span><strong>Actuator · springdoc-openapi</strong></li>
          <li><span>基础设施</span><strong>MySQL 8.4 · Redis 7 · MinIO 兼容存储</strong></li>
        </ul>
      </el-card>
    </el-col>
  </el-row>
</template>

<style scoped>
.hero {
  padding: 28px 0 30px;
}

.hero h1 {
  margin: 16px 0 12px;
  color: #0f172a;
  font-size: clamp(2rem, 5vw, 3.3rem);
  font-weight: 750;
  line-height: 1.12;
  letter-spacing: -0.03em;
}

.hero-lead {
  max-width: 720px;
  margin: 0;
  color: #475569;
  font-size: 15px;
  line-height: 1.8;
}

.hero-lead code {
  padding: 2px 7px;
  border-radius: 6px;
  color: #1e3a8a;
  font-size: 0.9em;
  background: #e2e8f0;
}

.content-row {
  row-gap: 20px;
}

.panel {
  border: 1px solid #e5eaf2;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.88);
}

.panel :deep(.el-card__header) {
  padding: 18px 20px;
  border-bottom-color: #edf1f6;
}

.panel :deep(.el-card__body) {
  padding: 20px;
}

.panel :deep(.el-card__footer) {
  padding: 14px 20px 16px;
  border-top-color: #edf1f6;
}

.panel-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.panel-title {
  color: #0f172a;
  font-size: 15px;
  font-weight: 650;
}

.endpoint {
  display: block;
  margin-top: 5px;
  color: #94a3b8;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.status-line {
  margin: 0;
  color: #334155;
  font-size: 15px;
}

.status-line strong {
  display: inline-block;
  margin-left: 4px;
  color: #0f172a;
  font-size: 26px;
  letter-spacing: -0.02em;
  vertical-align: -2px;
}

.status-success strong {
  color: #15803d;
}

.status-error strong {
  color: #b91c1c;
}

.error-detail {
  margin: 12px 0 0;
  padding: 10px 12px;
  border-radius: 10px;
  color: #991b1b;
  font-size: 13px;
  line-height: 1.6;
  background: #fef2f2;
}

.muted {
  margin: 10px 0 0;
  color: #94a3b8;
  font-size: 12px;
}

.component-list,
.stack-list {
  display: grid;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.component-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 10px;
  color: #334155;
  font-size: 13px;
  background: #f8fafc;
}

.stack-list li {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 10px;
  color: #64748b;
  font-size: 13px;
  border-bottom: 1px dashed #e2e8f0;
}

.stack-list li:last-child {
  padding-bottom: 0;
  border-bottom: 0;
}

.stack-list strong {
  color: #334155;
  font-weight: 550;
  text-align: right;
}

.panel-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.panel-footer .muted {
  margin: 0;
}

@media (max-width: 767px) {
  .hero {
    padding-top: 16px;
  }
}
</style>
