<script setup lang="ts">
import { RouterLink, RouterView } from 'vue-router'
</script>

<template>
  <div class="app-shell">
    <header class="app-header">
      <RouterLink class="brand" to="/" aria-label="Enterprise Platform 首页">
        <span class="brand-mark" aria-hidden="true">E</span>
        <span class="brand-text">Enterprise Platform</span>
      </RouterLink>
      <el-tag size="small" effect="plain" round>Stage 0 · 骨架</el-tag>
    </header>

    <main class="app-main">
      <RouterView />
    </main>

    <footer class="app-footer">
      <span>Enterprise Platform</span>
      <span>Stage 0 · 仓库与骨架</span>
    </footer>
  </div>
</template>

<style scoped>
.app-shell {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  max-width: 1120px;
  margin: 0 auto;
  padding: 0 24px;
}

.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 76px;
}

.brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  color: #111827;
  font-size: 15px;
  font-weight: 650;
  letter-spacing: 0.01em;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  color: #fff;
  font-size: 14px;
  font-weight: 700;
  background: linear-gradient(135deg, #1d4ed8, #0f172a);
  box-shadow: 0 6px 16px rgba(29, 78, 216, 0.22);
}

.app-main {
  flex: 1;
  padding: 20px 0 48px;
}

.app-footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 16px;
  padding: 18px 0 28px;
  color: #94a3b8;
  font-size: 12px;
  border-top: 1px solid rgba(148, 163, 184, 0.2);
}

@media (max-width: 640px) {
  .app-shell {
    padding: 0 16px;
  }

  .app-header {
    height: 68px;
  }

  .brand-text {
    display: none;
  }
}
</style>
