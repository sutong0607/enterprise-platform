<script setup lang="ts">
import { computed, onMounted, watch } from 'vue'
import { useDictStore } from '../stores/dict'

defineOptions({ name: 'DictTag' })

type TagType = 'primary' | 'success' | 'warning' | 'danger' | 'info'
const ALLOWED_TYPES: TagType[] = ['primary', 'success', 'warning', 'danger', 'info']

const props = withDefaults(
  defineProps<{
    dictType: string
    value: string | number | null | undefined
    size?: 'small' | 'default' | 'large'
  }>(),
  { size: 'small' },
)

const dict = useDictStore()
const option = computed(() =>
  dict.optionsFor(props.dictType).find((item) => String(item.dictValue) === String(props.value)),
)
const empty = computed(
  () => props.value === null || props.value === undefined || props.value === '',
)
const label = computed(() => option.value?.dictLabel ?? String(props.value ?? ''))
const tagType = computed<TagType>(() => {
  const raw = option.value?.listClass ?? option.value?.cssClass ?? ''
  return (ALLOWED_TYPES as string[]).includes(raw) ? (raw as TagType) : 'info'
})

function load(): void {
  if (props.dictType) void dict.load(props.dictType)
}

onMounted(load)
watch(() => props.dictType, load)
</script>

<template>
  <span v-if="empty" class="dict-tag-empty">—</span>
  <el-tag v-else :type="tagType" :size="size" effect="light" class="dict-tag">
    {{ label }}
  </el-tag>
</template>

<style scoped>
.dict-tag-empty {
  color: var(--app-text-muted, #94a3b8);
}
</style>
