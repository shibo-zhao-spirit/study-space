export function formatRate(value) {
  return Number.isFinite(value) ? `${value}%` : '暂无数据'
}

export function roomChartOption(rooms, metric) {
  const showRate = metric === 'utilizationRate'
  const names = []
  const values = []
  for (const room of rooms) {
    const value = showRate ? room.utilizationRate : room.bookingCount
    // 没有开放容量时不画柱，直接在室名旁说明原因，和使用率为零区分开。
    names.push(showRate && value == null ? `${room.roomName}\n暂无数据` : room.roomName)
    values.push(value ?? null)
  }
  return {
    grid: { top: 8, bottom: 8, left: 0, right: 58, containLabel: true },
    tooltip: { trigger: 'axis', valueFormatter: showRate ? formatRate : value => `${value} 单` },
    xAxis: showRate
      ? { type: 'value', min: 0, max: 100, axisLabel: { formatter: '{value}%' } }
      : { type: 'value', min: 0, minInterval: 1 },
    yAxis: {
      type: 'category', inverse: true, data: names,
      axisLabel: { interval: 0, width: 112, overflow: 'truncate', lineHeight: 17 }
    },
    series: [{
      name: showRate ? '系统实际使用率' : '预约量',
      type: 'bar',
      barMaxWidth: 22,
      data: values,
      label: { show: true, position: 'right', formatter: showRate ? '{c}%' : '{c} 单' },
      itemStyle: { color: showRate ? '#13856c' : '#185fa5' }
    }]
  }
}
