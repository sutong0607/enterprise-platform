<script setup lang="ts">
import { computed, onMounted, watch } from 'vue'
import { useDictStore } from '../stores/dict'

defineOptions({ name: 'DictSelect' })

const props = withDefaults(
  defineProps<{
    dictType: string
    placeholder?: string
    clearable?: boolean
    disabled?: boolean
    filterable?: boolean
    multiple?: boolean
  }>(),
  {
    placeholder: '请选择',
    clearable: true,
    disabled: false,
    filterable: false,
    multiple: false,
  },
)

const model = defineModel<string | number | null | undefined>()
const dict = useDictStore()

const options = computed(() => dict.optionsFor(props.dictType))
const isLoading = computed(() => dict.isLoading(props.dictType))

onMounted(() => {
  void dict.load(props.dictType)
})

watch(
  () => props.dictType,
  (type) => {
    void dict.load(type)
  },
)
</script>

<template>
  <el-select
    v-model="model"
    :placeholder="isLoading ? '加载中…' : placeholder"
    :clearable="clearable"
    :disabled="disabled"
    :filterable="filterable"
    :multiple="multiple"
    :loading="isLoading"
    no-data-text="暂无字典数据"
    :data-dict-type="dictType"
    class="dict-select"
  >
    <el-option
      v-for="item in options"
      :key="item.dictValue"
      :label="item.dictLabel"
      :value="item.dictValue"
    />
  </el-select>
</template>
