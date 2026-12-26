<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">数据概览</h1>
        <p class="page-sub">近 {{ displayedDays }} 天的预约与使用情况（含今天）</p>
      </div>
      <div class="actions">
        <el-select v-model="days" aria-label="统计周期" :disabled="loading" style="width:120px" @change="loadAll">
          <el-option v-for="period in [7, 30, 90]" :key="period" :value="period" :label="`近 ${period} 天`" />
        </el-select>
        <el-button :loading="loading" @click="loadAll">刷新数据</el-button>
      </div>
    </div>

    <div v-if="stats" v-loading="loading">
      <div class="grid metrics">
        <StatCard label="预约总数" :value="stats.overview.totalBookings" unit="单" tone="primary"
                  :hint="`含取消单，日均 ${stats.overview.avgDailyBookings} 单`" />
        <StatCard label="签到率" :value="formatRate(stats.overview.checkInRate)" tone="success"
                  hint="仅统计已过签到截止的未取消订单" />
        <StatCard label="取消率" :value="formatRate(stats.overview.cancelRate)" hint="取消单数占全部预约的比例" />
        <StatCard label="违约记录" :value="stats.overview.violationCount" unit="条" tone="danger"
                  hint="按发生时间统计，排除已撤销记录" />
        <StatCard label="系统实际使用率" :value="formatRate(stats.overview.utilizationRate)" tone="primary"
                  hint="占用座位分钟 ÷ 开放座位分钟" />
      </div>

      <div class="grid grid-2 charts">
        <section class="card card-pad">
          <div class="chart-head"><h2 class="section-title">预约与签到趋势</h2></div>
          <div ref="trendEl" class="chart" />
        </section>
        <section class="card card-pad">
          <div class="chart-head">
            <h2 class="section-title">自习室对比</h2>
            <el-radio-group v-model="metric" size="small" aria-label="对比指标" @change="renderRooms">
              <el-radio-button value="bookingCount">预约量</el-radio-button>
              <el-radio-button value="utilizationRate">系统实际使用率</el-radio-button>
            </el-radio-group>
          </div>
          <div v-show="stats.roomUtilization.length" class="room-scroll">
            <div ref="roomEl" class="chart" :style="{ height: Math.max(320, stats.roomUtilization.length * 45 + 50) + 'px' }" />
          </div>
          <el-empty v-if="!stats.roomUtilization.length" description="暂无数据" />
        </section>
      </div>
      <p class="page-sub note">
        系统实际使用率按签到记录估算，今天只计算已开放的时间。历史容量按当前自习室状态、座位布局和开放时间估算。
      </p>
    </div>
    <el-empty v-else :description="loading ? '正在加载统计数据' : '加载失败，请刷新数据'" />
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import * as echarts from 'echarts'
import StatCard from '@/components/StatCard.vue'
import { adminApi } from '@/api'
import { formatRate, roomChartOption } from './statistics.js'

const days = ref(30)
const displayedDays = ref(30)
const metric = ref('bookingCount')
const loading = ref(false)
const stats = ref(null)
const trendEl = ref(null)
const roomEl = ref(null)
let trendChart, roomChart, observer

onMounted(loadAll)
onBeforeUnmount(() => {
  observer?.disconnect()
  trendChart?.dispose()
  roomChart?.dispose()
})

async function loadAll() {
  loading.value = true
  try {
    const res = await adminApi.statistics({ days: days.value })
    stats.value = res.data
    displayedDays.value = days.value
  } catch {
    // 请求层已显示错误，保留上次成功的数据和对应周期。
    days.value = displayedDays.value
    return
  } finally {
    loading.value = false
  }
  await nextTick()
  if (!trendEl.value) return
  renderTrend()
  renderRooms()
  observer ||= new ResizeObserver(resizeCharts)
  observer.observe(trendEl.value)
  observer.observe(roomEl.value)
}

function renderTrend() {
  const trend = stats.value.dailyTrend
  trendChart ||= echarts.init(trendEl.value)
  trendChart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['预约', '签到'] },
    grid: { left: 12, right: 18, bottom: 12, containLabel: true },
    xAxis: { type: 'category', data: trend.map(day => day.date.slice(5)) },
    yAxis: { type: 'value', minInterval: 1 },
    series: [
      { name: '预约', type: 'line', data: trend.map(day => day.bookings) },
      { name: '签到', type: 'line', data: trend.map(day => day.checkIns) }
    ]
  })
}

function renderRooms() {
  const rooms = stats.value.roomUtilization
  if (!rooms.length || !roomEl.value) return
  roomChart ||= echarts.init(roomEl.value)
  // 切回预约量时清除百分比坐标轴和 100 的上限。
  roomChart.setOption(roomChartOption(rooms, metric.value), { notMerge: true })
}

function resizeCharts() {
  trendChart?.resize()
  roomChart?.resize()
}
</script>

<style scoped>
.actions, .chart-head { display: flex; align-items: center; gap: 12px; }
.metrics { grid-template-columns: repeat(5, minmax(0, 1fr)); }
.charts { margin-top: 18px; }
.chart-head { justify-content: space-between; flex-wrap: wrap; min-height: 28px; margin-bottom: 14px; }
.chart { height: 320px; }
.room-scroll { max-height: 320px; overflow-y: auto; }
.note { margin-top: 16px; line-height: 1.7; }
@media (max-width: 1150px) {
  .metrics { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .charts { grid-template-columns: minmax(0, 1fr); }
}
@media (max-width: 720px) {
  .metrics { grid-template-columns: minmax(0, 1fr); }
}
</style>
