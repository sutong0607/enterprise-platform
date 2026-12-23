<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { storeToRefs } from 'pinia'
import { Key, Menu as MenuIcon, Odometer, User } from '@element-plus/icons-vue'
import { t, useI18n } from '../../i18n'
import { useAuthStore } from '../../stores/auth'
import { useHealthStore } from '../../stores/health'
import type { MenuNode } from '../../types/auth'

defineOptions({ name: 'DashboardView' })

const auth = useAuthStore()
const { locale } = useI18n()
const healthStore = useHealthStore()
const { state, data, error, checkedAt } = storeToRefs(healthStore)

const displayName = computed(
  () =>
    auth.user?.nickname || auth.user?.realName || auth.user?.username || t('layout.userFallback'),
)
const welcome = computed(() => t('dashboard.welcome', { name: displayName.value }))
const today = computed(() => {
  try {
    return new Intl.DateTimeFormat(locale.value, { dateStyle: 'full' }).format(new Date())
  } catch {
    return ''
  }
})

function countMenuNodes(nodes: MenuNode[]): number {
  let total = 0
  for (const node of nodes) {
    if (node.menuType === 'F') continue
    total += 1 + countMenuNodes(node.children ?? [])
  }
  return total
}

const visibleMenuCount = computed(() => countMenuNodes(auth.menus))
const roleText = computed(() =>
  auth.roles.length ? auth.roles.join(' / ') : t('dashboard.rolesEmpty'),
)
const healthLabel = computed(() => {
  if (state.value === 'loading' || state.value === 'idle') return t('common.loading')
  if (state.value === 'error') return t('dashboard.health.down')
  return data.value?.status ?? t('dashboard.health.unknown')
})
const healthTagType = computed<'success' | 'danger' | 'info' | 'warning'>(() => {
  if (state.value === 'success' && data.value?.status === 'UP') return 'success'
  if (state.value === 'error' || state.value === 'success') return 'danger'
  return 'warning'
})
const checkedAtLabel = computed(() => {
  if (!checkedAt.value) return ''
  try {
    return new Intl.DateTimeFormat(locale.value, {
      dateStyle: 'medium',
      timeStyle: 'medium',
    }).format(checkedAt.value)
  } catch {
    return checkedAt.value.toISOString()
  }
})
const healthError = computed(() => error.value || t('dashboard.health.error'))

const stats = computed(() => [
  {
    key: 'permissions',
    label: t('dashboard.stat.permissions'),
    value: auth.permissions.length,
    icon: Key,
    tone: 'blue',
  },
  {
    key: 'roles',
    label: t('dashboard.stat.roles'),
    value: auth.roles.length,
    icon: User,
    tone: 'violet',
  },
  {
    key: 'menus',
    label: t('dashboard.stat.menus'),
    value: visibleMenuCount.value,
    icon: MenuIcon,
    tone: 'teal',
  },
])

onMounted(() => {
  void healthStore.check()
})
</script>

<template>
  <div class="dashboard-page">
    <section class="welcome">
      <div class="welcome-copy">
        <el-tag round effect="light">{{ t('dashboard.stageNote') }}</el-tag>
        <h1>{{ welcome }}</h1>
        <p class="welcome-lead">{{ t('dashboard.lead') }}</p>
        <p class="welcome-desc">{{ t('dashboard.description') }}</p>
      </div>
      <div class="welcome-date">
        <el-icon :size="20"><Odometer /></el-icon>
        <span>{{ today }}</span>
      </div>
    </section>

    <section class="stat-grid">
      <article v-for="stat in stats" :key="stat.key" class="stat-card" :class="`tone-${stat.tone}`">
        <div class="stat-icon">
          <el-icon :size="20"><component :is="stat.icon" /></el-icon>
        </div>
        <div class="stat-meta">
          <span class="stat-label">{{ stat.label }}</span>
          <strong class="stat-value">{{ stat.value }}</strong>
        </div>
      </article>
    </section>

    <section class="panel-grid">
      <el-card class="dashboard-card" shadow="never">
        <template #header>
          <div class="card-head">
            <span class="card-title">{{ t('dashboard.quickTitle') }}</span>
            <el-tag size="small" type="success" effect="plain">{{ auth.user?.username }}</el-tag>
          </div>
        </template>
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item :label="t('dashboard.quick.account')">
            {{ displayName }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('dashboard.quick.tenant')">
            {{ auth.user?.tenantId ?? '—' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('dashboard.quick.dept')">
            {{ auth.user?.deptId ?? '—' }}
          </el-descriptions-item>
          <el-descriptions-item :label="t('dashboard.quick.roles')">
            {{ roleText }}
          </el-descriptions-item>
        </el-descriptions>
      </el-card>

      <el-card class="dashboard-card" shadow="never">
        <template #header>
          <div class="card-head">
            <div>
              <span class="card-title">{{ t('dashboard.health.title') }}</span>
              <span class="card-endpoint">{{ t('dashboard.health.endpoint') }}</span>
            </div>
            <el-tag :type="healthTagType" effect="light" data-testid="health-status">
              {{ healthLabel }}
            </el-tag>
          </div>
        </template>

        <p v-if="state === 'error'" class="health-error">{{ healthError }}</p>
        <p v-else class="health-note">
          {{
            state === 'loading' || state === 'idle'
              ? t('common.loading')
              : t('dashboard.health.lastChecked', { time: checkedAtLabel })
          }}
        </p>

        <template #footer>
          <div class="card-footer">
            <el-button size="small" :loading="state === 'loading'" @click="healthStore.check">
              {{ t('dashboard.health.refresh') }}
            </el-button>
          </div>
        </template>
      </el-card>
    </section>
  </div>
</template>

<style scoped>
.dashboard-page {
  display: grid;
  gap: 18px;
}

.welcome {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding: 26px 28px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 18px;
  background:
    radial-gradient(circle at 92% 10%, rgba(37, 99, 235, 0.12), transparent 18rem),
    var(--app-card, #fff);
}

.welcome h1 {
  margin: 14px 0 8px;
  color: var(--app-text, #0f172a);
  font-size: clamp(24px, 3vw, 32px);
  letter-spacing: -0.02em;
}

.welcome-lead {
  margin: 0;
  color: var(--app-text, #334155);
  font-size: 14px;
}

.welcome-desc {
  max-width: 720px;
  margin: 8px 0 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.welcome-date {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.stat-card {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px 20px;
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.stat-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 12px;
}

.tone-blue .stat-icon {
  color: #1d4ed8;
  background: rgba(37, 99, 235, 0.12);
}

.tone-violet .stat-icon {
  color: #6d28d9;
  background: rgba(124, 58, 237, 0.12);
}

.tone-teal .stat-icon {
  color: #0f766e;
  background: rgba(15, 118, 110, 0.12);
}

.stat-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.stat-label {
  color: var(--app-text-muted, #64748b);
  font-size: 12px;
}

.stat-value {
  color: var(--app-text, #0f172a);
  font-size: 26px;
  font-weight: 700;
  line-height: 1.2;
}

.panel-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.dashboard-card {
  border: 1px solid var(--app-border, #e2e8f0);
  border-radius: 14px;
  background: var(--app-card, #fff);
}

.dashboard-card :deep(.el-card__header) {
  padding: 14px 18px;
}

.dashboard-card :deep(.el-card__body) {
  padding: 16px 18px;
}

.dashboard-card :deep(.el-card__footer) {
  padding: 12px 18px 14px;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.card-title {
  color: var(--app-text, #0f172a);
  font-size: 14px;
  font-weight: 650;
}

.card-endpoint {
  display: block;
  margin-top: 3px;
  color: var(--app-text-muted, #94a3b8);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
}

.health-note,
.health-error {
  margin: 0;
  color: var(--app-text-muted, #64748b);
  font-size: 13px;
  line-height: 1.7;
}

.health-error {
  color: var(--el-color-danger);
}

.card-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.card-footnote {
  color: var(--app-text-muted, #94a3b8);
  font-size: 12px;
}

@media (max-width: 900px) {
  .stat-grid,
  .panel-grid {
    grid-template-columns: 1fr;
  }
}
</style>
