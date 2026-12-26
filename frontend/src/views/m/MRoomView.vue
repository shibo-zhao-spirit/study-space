<template>
  <div class="m-page has-actionbar">
    <MNavBar :title="room?.name || '选座预约'" to="/m/home" />

    <div v-if="room" class="room-head">
      <div class="room-line">
        <span class="tag tag-soft">{{ room.building }}<template v-if="room.floor"> · {{ room.floor }} 层</template></span>
        <span class="tag" :style="roomStyle(room.status)">{{ roomStatusText(room.status) }}</span>
        <span class="tag tag-soft mono">{{ shortTime(room.openTime) }}–{{ shortTime(room.closeTime) }}</span>
      </div>
      <p v-if="room.description" class="room-desc">{{ room.description }}</p>
    </div>

    <div v-if="credit && credit.canBook === false" class="alert-card">
      <el-icon :size="16"><WarningFilled /></el-icon>
      <span>{{ credit.message || '信用分不足，暂时不能预约' }}</span>
    </div>

    <!-- 日期 -->
    <div class="m-scroll-x date-row">
      <button
        v-for="item in dateOptions"
        :key="item.value"
        type="button"
        class="m-chip"
        :class="{ 'is-active': date === item.value }"
        @click="selectDate(item.value)"
      >
        <span class="chip-label">{{ item.label }}</span>
        <span class="chip-date">{{ item.date }}</span>
      </button>
    </div>

    <!-- 时段 -->
    <button class="slot-bar" type="button" :disabled="!startOptions.length" @click="openSlotSheet">
      <div class="slot-left">
        <el-icon :size="15"><Clock /></el-icon>
        <span class="slot-text">
          {{ startTime ? `${shortTime(startTime)} – ${shortTime(endTime)}` : '选择时段' }}
        </span>
        <span class="slot-duration">{{ durationMinutes ? durationText(durationMinutes) : '' }}</span>
      </div>
      <span v-if="startOptions.length" class="slot-edit">修改</span>
    </button>

    <p v-if="slotError" class="slot-error">{{ slotError }}</p>

    <!-- 座位图 -->
    <div class="m-card seat-card">
      <div class="seat-head">
        <span class="seat-title">选择座位</span>
        <button class="seat-refresh" type="button" @click="loadFreeSeats">
          <el-icon :size="13"><Refresh /></el-icon>
          刷新
        </button>
      </div>

      <div class="legend">
        <span v-for="key in SEAT_STATUS_ORDER" :key="key" class="legend-item">
          <i class="legend-dot" :style="{ background: SEAT_STATUS[key].color }"></i>
          {{ SEAT_STATUS[key].text }}
        </span>
      </div>

      <div class="screen">讲台 / 前门</div>

      <MSeatGrid
        v-if="layout.seats.length && freeIds"
        :seats="displaySeats"
        :row-count="layout.rowCount"
        :col-count="layout.colCount"
        :selected-id="selected?.id"
        :recommended-ids="recommendations.map(item => item.id)"
        :interactive="canPickSeat"
        @select="onSelect"
      />
      <div v-if="recommendations.length" class="m-recommend-list">
        <button v-for="(item, index) in recommendations" :key="item.id" type="button" @click="selectRecommendation(item)">
          <b>#{{ index + 1 }} {{ item.seatNo }} · {{ item.score }}分</b><span>{{ item.reasons.join('、') }}</span>
        </button>
      </div>
      <p v-if="recommendationError" class="slot-error">{{ recommendationError }}</p>
      <div v-if="room && !layout.seats.length" class="m-empty">该自习室还没有座位</div>
      <div v-else-if="freeIds?.size === 0" class="m-empty">该时段暂无空位，请更换时段</div>

      <div v-if="freeLoading" class="loading-hint">正在查询该时段的空闲座位…</div>
    </div>

    <!-- 底部操作条 -->
    <div class="m-actionbar">
      <div class="bar-inner">
        <div class="bar-info">
          <div class="bar-seat">
            <template v-if="selected">
              已选 <b>{{ selected.seatNo }}</b>
              <span class="bar-type">{{ SEAT_TYPE[selected.seatType]?.text }}</span>
            </template>
            <template v-else>
              <span class="bar-placeholder">还没选座位</span>
            </template>
          </div>
          <div class="bar-time mono">
            {{ date.slice(5) }} {{ shortTime(startTime) }}–{{ shortTime(endTime) }}
          </div>
        </div>
        <button class="m-btn bar-btn" type="button" :disabled="!canSubmit" @click="submitSheet = true">
          {{ submitText }}
        </button>
      </div>
    </div>

    <!-- 时段选择 -->
    <MSheet v-model="slotSheet" title="选择时段">
      <div class="pick-block">
        <div class="pick-label">开始时间</div>
        <div class="pick-scroll">
          <button
            v-for="opt in startOptions"
            :key="`s-${opt.value}`"
            type="button"
            class="pick-chip"
            :class="{ 'is-active': startTime === opt.value }"
            @click="setStart(opt.value)"
          >
            {{ opt.label }}
          </button>
        </div>
      </div>

      <div class="pick-block">
        <div class="pick-label">结束时间</div>
        <div class="pick-scroll">
          <button
            v-for="opt in endOptions"
            :key="`e-${opt.value}`"
            type="button"
            class="pick-chip"
            :class="{ 'is-active': endTime === opt.value }"
            @click="setEnd(opt.value)"
          >
            {{ opt.label }}
          </button>
        </div>
      </div>

      <p class="pick-tip">
        单次 {{ BOOKING_RULE.minDurationMinutes }}–{{ BOOKING_RULE.maxDurationMinutes }} 分钟，30 分钟一档，同一天最多 {{ BOOKING_RULE.dailyLimit }} 次
      </p>

      <template #footer>
        <button class="m-btn is-block" type="button" @click="slotSheet = false">完成</button>
      </template>
    </MSheet>

    <!-- 预约确认 -->
    <MSheet v-model="submitSheet" title="确认预约">
      <div class="confirm-card">
        <div class="confirm-row">
          <span>自习室</span>
          <b>{{ room?.name }}</b>
        </div>
        <div class="confirm-row">
          <span>座位</span>
          <b>{{ selected?.seatNo }}</b>
        </div>
        <div class="confirm-row">
          <span>时段</span>
          <b class="mono">{{ shortTime(startTime) }} – {{ shortTime(endTime) }}</b>
        </div>
        <div class="confirm-row">
          <span>日期</span>
          <b>{{ date }} {{ dayLabel(date) }}</b>
        </div>
        <div class="confirm-row">
          <span>时长</span>
          <b>{{ durationText(durationMinutes) }}</b>
        </div>
      </div>
      <p class="confirm-tip">
        开始前 {{ BOOKING_RULE.checkInEarlyMinutes }} 分钟起可签到，
        超过开始时间 {{ BOOKING_RULE.checkInLateMinutes }} 分钟未签到将记违约并扣信用分。
      </p>
      <template #footer>
        <div class="sheet-actions">
          <button class="m-btn is-ghost" type="button" @click="submitSheet = false">再看看</button>
          <button class="m-btn" type="button" :disabled="submitting" @click="submit">
            {{ submitting ? '提交中…' : '确认预约' }}
          </button>
        </div>
      </template>
    </MSheet>

    <!-- 预约成功 -->
    <MSheet v-model="successSheet" :mask-closable="false">
      <div class="success">
        <div class="success-icon">
          <el-icon :size="26"><Select /></el-icon>
        </div>
        <div class="success-title">预约成功</div>
        <div class="success-sub">{{ successInfo.roomName }} · {{ successInfo.seatNo }}</div>
        <div class="success-time mono">{{ successInfo.timeText }}</div>

        <div class="code-box">
          <div class="code-label">签到码</div>
          <div class="code-value mono">{{ successInfo.checkInCode }}</div>
          <div class="code-tip">开始前后 {{ BOOKING_RULE.checkInEarlyMinutes }} 分钟内签到有效</div>
        </div>
      </div>
      <template #footer>
        <div class="sheet-actions">
          <button class="m-btn is-ghost" type="button" @click="closeSuccess">继续选座</button>
          <button class="m-btn" type="button" @click="goBookings">查看预约</button>
        </div>
      </template>
    </MSheet>
  </div>
</template>

<script setup>
import { useUserStore } from '@/stores/user'
import { computed, nextTick, onMounted, reactive, ref, toRefs } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { bookingDates, shortTime } from '@/utils/bookingTime'
import { querySeats } from '@/api/seatQuery'
import { Clock, Refresh, Select, WarningFilled } from '@element-plus/icons-vue'
import MNavBar from '@/components/m/MNavBar.vue'
import MSheet from '@/components/m/MSheet.vue'
import MSeatGrid from '@/components/m/MSeatGrid.vue'
import { bookingApi, roomApi } from '@/api'
import { BOOKING_RULE, ROOM_STATUS, SEAT_STATUS, SEAT_STATUS_ORDER, SEAT_TYPE } from '@/utils/constants'
import { dayLabel, durationText, timeRange } from '@/utils/format'

const route = useRoute()
const router = useRouter()

const roomId = computed(() => Number(route.params.id))
const room = ref(null)
const layout = ref({ rowCount: 0, colCount: 0, seats: [] })
const store = useUserStore()
const credit = ref(null)

const dateOptions = bookingDates()
const query = reactive({
  sequence: 0, date: dateOptions[0].value, startTime: '', endTime: '', durationMinutes: 0,
  startOptions: [], endOptions: [], freeIds: null, recommendations: [], selected: null,
  slotError: '', recommendationError: '', freeLoading: false
})
const { date, startTime, endTime, durationMinutes, startOptions, endOptions,
  freeIds, recommendations, selected, slotError, recommendationError, freeLoading } = toRefs(query)
const slotSheet = ref(false)
const submitSheet = ref(false)
const successSheet = ref(false)
const submitting = ref(false)
const successInfo = ref({})

const canBook = computed(() => credit.value?.canBook !== false)
const canPickSeat = computed(() => room.value?.status === 'OPEN' && canBook.value && freeIds.value !== null)

/** 用该时段的空闲集合覆盖座位状态，看到的就是"这个时段"的占用 */
const displaySeats = computed(() =>
  (layout.value.seats || []).map((seat) => {
    if (seat.status === 'DISABLED') return seat
    if (!freeIds.value) return seat
    return { ...seat, status: freeIds.value.has(seat.id) ? 'FREE' : 'BOOKED' }
  })
)

const canSubmit = computed(
  () =>
    selected.value && freeIds.value?.has(selected.value.id) &&
    canPickSeat.value &&
    !slotError.value &&
    !submitting.value
)

const submitText = computed(() => {
  if (room.value?.status !== 'OPEN') return '暂不可预约'
  if (!canBook.value) return '信用分不足'
  if (!selected.value) return '请先选座'
  if (durationMinutes.value < BOOKING_RULE.minDurationMinutes) return '时长不足'
  return '预约'
})

onMounted(load)

async function load() {
  try {
    const [roomRes, seatRes, creditRes] = await Promise.all([
      roomApi.detail(roomId.value),
      roomApi.seats(roomId.value),
      store.fetchCredit().catch(() => null)
    ])
    room.value = roomRes.data
    layout.value = seatRes.data
    credit.value = creditRes
    loadFreeSeats()
  } catch (e) {
    router.replace('/m/home')
  }
}

function loadFreeSeats() {
  return querySeats(query, room.value, roomApi)
}

function selectDate(value) {
  date.value = value
  loadFreeSeats()
}

function selectRecommendation(item) {
  const seat = displaySeats.value.find((value) => value.id === item.id)
  if (canPickSeat.value && seat?.status === 'FREE') onSelect(seat)
}

function openSlotSheet() {
  slotSheet.value = true
  // 默认时段可能落在很靠后的位置，抽屉一开就把它滚到可视区中间
  nextTick(() => {
    document.querySelectorAll('.pick-scroll').forEach((box) => {
      const active = box.querySelector('.pick-chip.is-active')
      if (active) {
        box.scrollLeft = active.offsetLeft - box.clientWidth / 2 + active.clientWidth / 2
      }
    })
  })
}

function setStart(value) {
  startTime.value = value
  loadFreeSeats()
}

function setEnd(value) {
  endTime.value = value
  loadFreeSeats()
}

function onSelect(seat) {
  selected.value = seat
}

async function submit() {
  if (!canSubmit.value) return
  submitting.value = true
  try {
    const res = await bookingApi.create({
      seatId: selected.value.id,
      startTime: `${date.value} ${startTime.value}`,
      endTime: `${date.value} ${endTime.value}`
    })
    successInfo.value = {
      roomName: res.data.roomName,
      seatNo: res.data.seatNo,
      timeText: timeRange(res.data.startTime, res.data.endTime),
      checkInCode: res.data.checkInCode
    }
    submitSheet.value = false
    successSheet.value = true
    selected.value = null
    await loadFreeSeats()
  } catch (e) {
    submitSheet.value = false
    await loadFreeSeats()
  } finally {
    submitting.value = false
  }
}

function closeSuccess() {
  successSheet.value = false
}

function goBookings() {
  successSheet.value = false
  router.replace('/m/bookings')
}

function roomStatusText(code) {
  return ROOM_STATUS[code]?.text || code
}

function roomStyle(code) {
  const meta = ROOM_STATUS[code]
  return meta ? `background:${meta.bg};color:${meta.color}` : ''
}
</script>

<style scoped>
.m-recommend-list { display:grid; gap:7px; margin-top:12px; }
.m-recommend-list button { display:flex; flex-direction:column; gap:3px; padding:9px 10px; border:1px solid #f3d7a4; border-radius:9px; background:#fffbeb; color:inherit; text-align:left; }
.m-recommend-list span { color:var(--ink-500); font-size:11px; }
.room-head {
  margin-bottom: 12px;
}

.room-line {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.tag-soft {
  background: #f1f5f9;
  color: var(--ink-500);
}

.room-desc {
  margin-top: 8px;
  font-size: 12.5px;
  color: var(--ink-500);
  line-height: 1.6;
}

.alert-card {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  padding: 11px 14px;
  border: 1px solid #f2cccc;
  border-radius: 12px;
  background: var(--seat-inuse-bg);
  color: #8d2424;
  font-size: 12.5px;
}

/* ---------- 日期 ---------- */
.date-row {
  margin-bottom: 10px;
}

.chip-label {
  font-size: 12px;
  font-weight: 500;
}

.chip-date {
  font-size: 10.5px;
  opacity: 0.72;
}

/* ---------- 时段 ---------- */
.slot-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  height: 46px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: #fff;
  color: var(--ink-900);
  font-family: inherit;
  cursor: pointer;
}

.slot-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  color: var(--ink-700);
}

.slot-text {
  font-size: 14.5px;
  font-weight: 600;
}

.slot-duration {
  font-size: 12px;
  color: var(--ink-400);
}

.slot-edit {
  font-size: 12.5px;
  color: var(--brand-600);
}

.slot-error {
  margin-top: 8px;
  font-size: 12px;
  color: var(--seat-inuse);
}

/* ---------- 座位 ---------- */
.seat-card {
  margin-top: 12px;
}

.seat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.seat-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--ink-900);
}

.seat-refresh {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--ink-400);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.legend {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 12px;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
  color: var(--ink-500);
}

.legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 3px;
}

.screen {
  margin: 0 auto 12px;
  padding: 4px 0;
  width: 62%;
  border-radius: 6px;
  background: #f2f6fa;
  color: var(--ink-300);
  font-size: 10.5px;
  text-align: center;
  letter-spacing: 1px;
}

.loading-hint {
  margin-top: 10px;
  font-size: 11.5px;
  color: var(--ink-400);
  text-align: center;
}

/* ---------- 底部操作条 ---------- */
.bar-inner {
  display: flex;
  align-items: center;
  gap: 12px;
}

.bar-info {
  flex: 1;
  min-width: 0;
}

.bar-seat {
  display: flex;
  align-items: baseline;
  gap: 6px;
  font-size: 13px;
  color: var(--ink-700);
}

.bar-seat b {
  font-size: 15px;
  color: var(--brand-600);
}

.bar-type {
  font-size: 11px;
  color: var(--ink-400);
}

.bar-placeholder {
  color: var(--ink-400);
}

.bar-time {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--ink-400);
}

.bar-btn {
  flex: 0 0 auto;
  min-width: 108px;
}

/* ---------- 抽屉内容 ---------- */
.pick-block + .pick-block {
  margin-top: 16px;
}

.pick-label {
  margin-bottom: 8px;
  font-size: 12.5px;
  color: var(--ink-500);
}

.pick-scroll {
  display: flex;
  gap: 8px;
  margin: 0 -20px;
  padding: 0 20px 4px;
  overflow-x: auto;
  scrollbar-width: none;
}

.pick-scroll::-webkit-scrollbar {
  display: none;
}

.pick-chip {
  flex: 0 0 auto;
  height: 38px;
  min-width: 64px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fff;
  color: var(--ink-700);
  font-size: 13.5px;
  font-family: inherit;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
}

.pick-chip.is-active {
  border-color: var(--brand-600);
  background: var(--brand-600);
  color: #fff;
  font-weight: 600;
}

.pick-tip {
  margin-top: 14px;
  font-size: 11.5px;
  color: var(--ink-400);
  line-height: 1.6;
}

.confirm-card {
  padding: 4px 0;
}

.confirm-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 9px 0;
  font-size: 13.5px;
  color: var(--ink-500);
}

.confirm-row + .confirm-row {
  border-top: 1px solid var(--line-soft);
}

.confirm-row b {
  color: var(--ink-900);
  font-weight: 600;
}

.confirm-tip {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: 10px;
  background: #f6f9fc;
  color: var(--ink-500);
  font-size: 11.5px;
  line-height: 1.6;
}

.sheet-actions {
  display: flex;
  gap: 10px;
}

.sheet-actions .m-btn {
  flex: 1;
}

/* ---------- 成功 ---------- */
.success {
  text-align: center;
  padding-top: 4px;
}

.success-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 56px;
  margin: 0 auto;
  border-radius: 50%;
  background: var(--seat-free-bg);
  color: var(--seat-free);
}

.success-title {
  margin-top: 12px;
  font-size: 18px;
  font-weight: 650;
  color: var(--ink-900);
}

.success-sub {
  margin-top: 4px;
  font-size: 13px;
  color: var(--ink-500);
}

.success-time {
  margin-top: 2px;
  font-size: 12.5px;
  color: var(--ink-400);
}

.code-box {
  margin-top: 16px;
  padding: 14px 12px;
  border: 1px dashed #bfe6d8;
  border-radius: 14px;
  background: #f5fcf9;
}

.code-label {
  font-size: 11.5px;
  color: var(--ink-500);
}

.code-value {
  margin-top: 4px;
  font-size: 30px;
  font-weight: 700;
  letter-spacing: 6px;
  color: var(--seat-free);
}

.code-tip {
  margin-top: 4px;
  font-size: 11px;
  color: var(--ink-400);
}
</style>
