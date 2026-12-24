<script setup lang="ts">
import { computed } from 'vue'
import ReportChart from './ReportChart.vue'
import { buildChartOption, formatCell, metricValue } from '../../../utils/reportChart'
import type { WidgetResult } from '../../../types/report'

const props = defineProps<{ result: WidgetResult }>()

const chartOption = computed(() => buildChartOption(props.result.widgetType, props.result))
const metricText = computed(() => metricValue(props.result))
const rows = computed(() => props.result.data?.rows ?? [])
const columns = computed(() => props.result.data?.columns ?? [])
const empty = computed(() => !props.result.data || props.result.data.rows.length === 0)
</script>

<template>
  <div class="report-widget-result" data-testid="widget-result">
    <el-alert
      v-if="result.error"
      :title="result.error"
      type="error"
      :closable="false"
      show-icon
      data-testid="widget-error"
    />
    <template v-else>
      <div v-if="result.widgetType === 'METRIC'" class="metric" data-testid="metric-value">
        {{ metricText }}
      </div>
      <el-table
        v-else-if="result.widgetType === 'TABLE'"
        :data="rows"
        size="small"
        max-height="300"
        border
        data-testid="widget-table"
      >
        <el-table-column
          v-for="column in columns"
          :key="column.name"
          :prop="column.name"
          :label="column.label"
          min-width="110"
          show-overflow-tooltip
        >
          <template #default="{ row }">{{ formatCell(row[column.name]) }}</template>
        </el-table-column>
      </el-table>
      <ReportChart v-else-if="chartOption" :option="chartOption" />
      <div v-else class="empty" data-testid="widget-empty">无数据</div>
      <div v-if="empty && result.widgetType !== 'METRIC'" class="empty-note">暂无数据</div>
    </template>
  </div>
</template>

<style scoped>
.report-widget-result {
  min-height: 80px;
}
.metric {
  font-size: 34px;
  font-weight: 700;
  line-height: 1.2;
  color: var(--el-color-primary);
  text-align: center;
  padding: 14px 0;
}
.empty {
  color: var(--el-text-color-secondary);
  text-align: center;
  padding: 28px 0;
}
.empty-note {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  text-align: center;
  padding-top: 6px;
}
</style>
