import { describe, expect, it } from 'vitest'
import { buildChartOption, metricValue, toNumber } from '../../../utils/reportChart'
import type { WidgetResult } from '../../../types/report'

function result(
  widgetType: 'LINE' | 'BAR' | 'PIE' | 'METRIC',
  fieldMap: Record<string, unknown>,
  rows: Record<string, unknown>[],
): WidgetResult {
  return {
    widgetId: 'w1',
    title: '测试组件',
    widgetType,
    fieldMap,
    options: { showLegend: true, smooth: true },
    error: null,
    data: {
      dataSource: 'primary',
      columns: [
        { name: 'stage', label: '阶段', type: 'STRING' },
        { name: 'amount', label: '金额', type: 'NUMBER' },
        { name: 'count', label: '数量', type: 'NUMBER' },
      ],
      rows,
      truncated: false,
      rowCount: rows.length,
      maxRows: 1000,
      durationMs: 1,
      cached: false,
    },
  }
}

describe('reportChart option builders', () => {
  it('builds a LINE option with x field, multiple y fields and summed duplicate x values', () => {
    const rows = [
      { stage: '初始', amount: 10, count: 1 },
      { stage: '初始', amount: 5, count: 2 },
      { stage: '谈判', amount: 8, count: 1 },
    ]
    const option = buildChartOption(
      'LINE',
      result('LINE', { xField: 'stage', yFields: ['amount', 'count'] }, rows),
    ) as {
      series: { name: string; type: string; data: number[] }[]
      xAxis: { data: string[] }
    }
    expect(option.xAxis.data).toEqual(['初始', '谈判'])
    expect(option.series.map((item) => item.name)).toEqual(['金额', '数量'])
    expect(option.series[0].type).toBe('line')
    expect(option.series[0].data).toEqual([15, 8])
    expect(option.series[1].data).toEqual([3, 1])
  })

  it('builds a BAR option with seriesField and a PIE option with name/value fields', () => {
    const rows = [
      { stage: '初始', amount: 10, count: 1 },
      { stage: '谈判', amount: 8, count: 1 },
    ]
    const bar = buildChartOption(
      'BAR',
      result('BAR', { xField: 'stage', yFields: 'amount', seriesField: 'stage' }, rows),
    ) as {
      series: { name: string; type: string; data: number[] }[]
    }
    expect(bar.series).toHaveLength(2)
    expect(bar.series[0].type).toBe('bar')
    expect(bar.series[0].name).toContain('初始')
    expect(bar.series[0].data).toEqual([10, 0])

    const pie = buildChartOption(
      'PIE',
      result('PIE', { nameField: 'stage', valueField: 'amount' }, rows),
    ) as {
      series: { type: string; data: { name: string; value: number }[] }[]
    }
    expect(pie.series[0].type).toBe('pie')
    expect(pie.series[0].data).toEqual([
      { name: '初始', value: 10 },
      { name: '谈判', value: 8 },
    ])
    expect(buildChartOption('METRIC', result('METRIC', {}, rows))).toBeNull()
  })

  it('reads the metric card value from valueField and falls back to the first cell', () => {
    const rows = [{ total: 12, owner_sum: 3 }]
    const metric = result('METRIC', { valueField: 'total' }, rows)
    expect(metricValue(metric)).toBe('12')
    expect(metricValue(result('METRIC', {}, [{ other: 'abc' }]))).toBe('abc')
    expect(metricValue(result('METRIC', {}, []))).toBe('-')
    expect(toNumber('12.5')).toBe(12.5)
    expect(toNumber('abc')).toBeNull()
  })
})
