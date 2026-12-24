import type { DatasetRunResult, ReportWidgetType, WidgetResult } from '../types/report'

/** Convert a result cell into a finite number (null when not numeric). */
export function toNumber(value: unknown): number | null {
  if (typeof value === 'number') return Number.isFinite(value) ? value : null
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value)
    return Number.isFinite(parsed) ? parsed : null
  }
  return null
}

export function asStringList(value: unknown): string[] {
  if (Array.isArray(value)) return value.map((item) => String(item)).filter((item) => item !== '')
  if (typeof value === 'string') {
    return value
      .split(',')
      .map((item) => item.trim())
      .filter((item) => item !== '')
  }
  return []
}

function fieldName(fieldMap: Record<string, unknown>, key: string): string {
  const value = fieldMap[key]
  return typeof value === 'string' ? value.trim() : ''
}

function unique(values: unknown[]): string[] {
  const out: string[] = []
  const seen = new Set<string>()
  for (const value of values) {
    const key = String(value ?? '')
    if (!seen.has(key)) {
      seen.add(key)
      out.push(key)
    }
  }
  return out
}

function columnLabel(data: DatasetRunResult, name: string): string {
  return data.columns.find((column) => column.name === name)?.label ?? name
}

function numericColumns(data: DatasetRunResult): string[] {
  return data.columns.filter((column) => column.type === 'NUMBER').map((column) => column.name)
}

function stringColumns(data: DatasetRunResult): string[] {
  return data.columns.filter((column) => column.type !== 'NUMBER').map((column) => column.name)
}

function sumByX(data: DatasetRunResult, xField: string, yField: string): (string | number)[] {
  const totals = new Map<string, number>()
  for (const row of data.rows) {
    const x = String(row[xField] ?? '')
    totals.set(x, (totals.get(x) ?? 0) + (toNumber(row[yField]) ?? 0))
  }
  return unique(data.rows.map((row) => row[xField])).map((x) => totals.get(x) ?? 0)
}

/**
 * Build a plain ECharts option for LINE/BAR/PIE widgets from dataset rows + field mapping.
 * METRIC/TABLE return null (rendered by the widget result component).
 */
export function buildChartOption(
  widgetType: ReportWidgetType,
  result: WidgetResult,
): Record<string, unknown> | null {
  const data = result.data
  if (!data || data.rows.length === 0) return null
  if (widgetType !== 'LINE' && widgetType !== 'BAR' && widgetType !== 'PIE') return null
  const fieldMap = result.fieldMap ?? {}
  const options = result.options ?? {}
  const showLegend = options.showLegend !== false
  const smooth = options.smooth !== false
  const stack = options.stack === true

  if (widgetType === 'PIE') {
    const nameField =
      fieldName(fieldMap, 'nameField') || stringColumns(data)[0] || data.columns[0]?.name
    const valueField =
      fieldName(fieldMap, 'valueField') ||
      numericColumns(data)[0] ||
      data.columns.find((column) => column.name !== nameField)?.name
    if (!nameField || !valueField) return null
    const pieData = data.rows
      .map((row) => ({
        name: String(row[nameField] ?? '-'),
        value: toNumber(row[valueField]) ?? 0,
      }))
      .filter((item) => item.value !== 0 || item.name !== '-')
    return {
      tooltip: { trigger: 'item' },
      legend: { show: showLegend, type: 'scroll', bottom: 0 },
      series: [
        {
          type: 'pie',
          radius: ['42%', '68%'],
          center: ['50%', '46%'],
          data: pieData,
          label: { show: true, formatter: '{b}: {c}' },
        },
      ],
    }
  }

  const xField = fieldName(fieldMap, 'xField') || data.columns[0]?.name || ''
  if (!xField) return null
  let yFields = asStringList(fieldMap.yFields)
  if (yFields.length === 0) {
    yFields = numericColumns(data).filter((name) => name !== xField)
  }
  if (yFields.length === 0) {
    yFields = data.columns.map((column) => column.name).filter((name) => name !== xField)
  }
  const xValues = unique(data.rows.map((row) => row[xField]))
  const seriesField = fieldName(fieldMap, 'seriesField')
  const chartType = widgetType === 'LINE' ? 'line' : 'bar'
  const series: Record<string, unknown>[] = []
  if (seriesField) {
    const seriesNames = unique(data.rows.map((row) => row[seriesField]))
    for (const seriesName of seriesNames) {
      for (const yField of yFields) {
        const filtered = data.rows.filter((row) => String(row[seriesField] ?? '') === seriesName)
        const dataForSeries: (string | number)[] = xValues.map((x) => {
          let total = 0
          let found = false
          for (const row of filtered) {
            if (String(row[xField] ?? '') === x) {
              found = true
              total += toNumber(row[yField]) ?? 0
            }
          }
          return found ? total : 0
        })
        series.push({
          name: `${seriesName} · ${columnLabel(data, yField)}`,
          type: chartType,
          smooth: chartType === 'line' ? smooth : undefined,
          stack: stack ? 'total' : undefined,
          emphasis: { focus: 'series' },
          data: dataForSeries,
        })
      }
    }
  } else {
    for (const yField of yFields) {
      series.push({
        name: columnLabel(data, yField),
        type: chartType,
        smooth: chartType === 'line' ? smooth : undefined,
        stack: stack ? 'total' : undefined,
        emphasis: { focus: 'series' },
        data: sumByX(data, xField, yField),
      })
    }
  }
  return {
    tooltip: { trigger: 'axis' },
    legend: { show: showLegend, type: 'scroll', top: 0 },
    grid: { left: 12, right: 16, top: showLegend ? 40 : 16, bottom: 8, containLabel: true },
    xAxis: {
      type: 'category',
      data: xValues,
      axisLabel: { hideOverlap: true, interval: 'auto' },
    },
    yAxis: { type: 'value' },
    series,
  }
}

/** Text shown on a METRIC card: valueField / metricField of the first row, else first cell. */
export function metricValue(result: WidgetResult): string {
  const data = result.data
  if (!data || data.rows.length === 0) return '-'
  const fieldMap = result.fieldMap ?? {}
  const preferred =
    fieldName(fieldMap, 'valueField') ||
    fieldName(fieldMap, 'metricField') ||
    numericColumns(data)[0] ||
    data.columns[0]?.name
  let value = preferred ? data.rows[0][preferred] : undefined
  if (value === undefined || value === null) {
    value = Object.values(data.rows[0])[0]
  }
  return formatMetric(value)
}

export function formatMetric(value: unknown): string {
  if (value === null || value === undefined || value === '') return '-'
  const num = toNumber(value)
  if (num !== null) {
    return num.toLocaleString('zh-CN', { maximumFractionDigits: 4 })
  }
  return String(value)
}

export function formatCell(value: unknown): string {
  if (value === null || value === undefined) return ''
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}
