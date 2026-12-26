import test from 'node:test'
import assert from 'node:assert/strict'
import * as echarts from 'echarts'
import { formatRate, roomChartOption } from '../src/views/admin/statistics.js'

const rooms = [
  { roomName: '一室', bookingCount: 150, utilizationRate: 20.5 },
  { roomName: '二室', bookingCount: 3, utilizationRate: null },
  { roomName: '三室', bookingCount: 0, utilizationRate: 0 }
]

test('概览保留真实的零和后端百分数，零分母显示暂无数据', () => {
  const values = [null, undefined, 0, 20, 66.7, 100]

  const labels = values.map(formatRate)

  assert.deepEqual(labels, ['暂无数据', '暂无数据', '0%', '20%', '66.7%', '100%'])
})

test('切换自习室指标时分别取订单数和使用率，保留无容量的空值', () => {
  const counts = roomChartOption(rooms, 'bookingCount')
  const rates = roomChartOption(rooms, 'utilizationRate')

  assert.deepEqual(counts.series[0].data, [150, 3, 0])
  assert.equal(counts.tooltip.valueFormatter(150), '150 单')
  assert.equal(counts.xAxis.max, undefined)
  assert.deepEqual(rates.series[0].data, [20.5, null, 0])
  assert.equal(rates.xAxis.max, 100)
  assert.equal(rates.tooltip.valueFormatter(20.5), '20.5%')
  assert.equal(rates.tooltip.valueFormatter(null), '暂无数据')
})

test('同一张图从使用率切回预约量，清除百分号和空值提示', () => {
  const chart = echarts.init(null, null, { renderer: 'svg', ssr: true, width: 480, height: 320 })
  try {
    chart.setOption(roomChartOption(rooms, 'utilizationRate'), { notMerge: true })
    const rates = chart.renderToSVGString()
    chart.setOption(roomChartOption(rooms, 'bookingCount'), { notMerge: true })
    const counts = chart.renderToSVGString()

    assert.match(rates, />20\.5%<\/text>/)
    assert.match(rates, />暂无数据<\/text>/)
    assert.doesNotMatch(rates, /null%|NaN%|2050%/)
    assert.match(counts, />150 单<\/text>/)
    assert.doesNotMatch(counts, />[^<]*%<\/text>|暂无数据/)
  } finally {
    chart.dispose()
  }
})
