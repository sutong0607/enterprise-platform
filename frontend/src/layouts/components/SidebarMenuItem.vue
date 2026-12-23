<script setup lang="ts">
import { computed } from 'vue'
import { joinRoutePath } from '../../router/menuRoutes'
import type { MenuNode } from '../../types/auth'
import { resolveMenuIcon } from './menuIcons'

defineOptions({ name: 'SidebarMenuItem' })

const props = defineProps<{ node: MenuNode; parentPath?: string }>()

const visibleChildren = computed(() =>
  (props.node.children ?? []).filter((child) => child.menuType !== 'F' && child.visible !== 0),
)
const fullPath = computed(() => joinRoutePath(props.parentPath ?? '', props.node.routePath))
const isDirectory = computed(() => props.node.menuType === 'M')
const icon = computed(() => resolveMenuIcon(props.node.icon))
</script>

<template>
  <el-sub-menu v-if="isDirectory && visibleChildren.length" :index="`dir:${node.id}`">
    <template #title>
      <el-icon v-if="icon"><component :is="icon" /></el-icon>
      <span>{{ node.menuName }}</span>
    </template>
    <SidebarMenuItem
      v-for="child in visibleChildren"
      :key="child.id"
      :node="child"
      :parent-path="fullPath"
    />
  </el-sub-menu>

  <el-menu-item v-else-if="node.menuType === 'C' && node.routePath" :index="fullPath">
    <el-icon v-if="icon"><component :is="icon" /></el-icon>
    <template #title>{{ node.menuName }}</template>
  </el-menu-item>
</template>
