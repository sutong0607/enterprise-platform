<script setup lang="ts">
import { onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useTabsStore } from '../stores/tabs'
import AppHeader from './components/AppHeader.vue'
import AppSidebar from './components/AppSidebar.vue'
import AppTabs from './components/AppTabs.vue'

defineOptions({ name: 'DefaultLayout' })

const route = useRoute()
const router = useRouter()
const tabs = useTabsStore()

function recordTab(): void {
  const title = route.meta.title
  if (typeof title === 'string' && title.length > 0) tabs.visit(route.path, title)
}

watch(() => route.path, recordTab, { immediate: true })

onMounted(() => {
  // Tabs are restored from sessionStorage on F5; drop entries whose dynamic route no longer exists.
  tabs.prune((path) => {
    const resolved = router.resolve(path)
    return resolved.name !== 'NotFound' && resolved.matched.length > 0
  })
  recordTab()
})
</script>

<template>
  <div class="app-layout">
    <AppSidebar />
    <div class="app-main">
      <AppHeader />
      <AppTabs />
      <main class="app-content">
        <router-view v-slot="{ Component }">
          <keep-alive :max="20">
            <component :is="Component" v-if="Component" :key="route.path" />
          </keep-alive>
        </router-view>
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-layout {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--app-bg, #f3f5fa);
}

.app-main {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
  height: 100vh;
  overflow: hidden;
}

.app-content {
  flex: 1;
  min-height: 0;
  padding: 18px 22px 26px;
  overflow: auto;
  background: var(--app-bg, #f3f5fa);
}

@media (max-width: 720px) {
  .app-content {
    padding: 14px 12px 22px;
  }
}
</style>
