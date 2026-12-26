import { bookingSlot } from '../utils/bookingTime.js'
import dayjs from 'dayjs'

export async function querySeats(state, room, roomApi) {
  if (!room) return
  const sequence = ++state.sequence
  state.selected = null
  state.freeIds = null
  state.recommendations = []
  state.slotError = ''
  state.recommendationError = ''
  state.freeLoading = false
  Object.assign(state, bookingSlot(room, state.date, state.startTime, state.endTime))
  if (!state.startTime) {
    state.slotError = dayjs().isSame(state.date, 'day') ? '今天没有可预约时段' : '当天没有可预约时段'
    return
  }
  if (room.status !== 'OPEN') {
    state.slotError = '该自习室当前不开放预约'
    return
  }

  const params = { date: state.date, startTime: state.startTime, endTime: state.endTime }
  state.freeLoading = true
  try {
    const res = await roomApi.freeSeats(room.id, params)
    if (sequence !== state.sequence) return
    state.freeIds = new Set(res.data.map(seat => seat.id))
  } catch (error) {
    if (sequence === state.sequence) state.slotError = error.message || '该时段查询失败'
    return
  } finally {
    if (sequence === state.sequence) state.freeLoading = false
  }

  // 空位返回后即可手选。较早请求的结果不能覆盖后来选定的时段。
  if (!state.freeIds.size) return
  try {
    const res = await roomApi.recommendedSeats(room.id, { ...params, limit: 5 })
    if (sequence === state.sequence) state.recommendations = res.data.filter(item => state.freeIds.has(item.id))
  } catch {
    if (sequence === state.sequence) state.recommendationError = '推荐暂不可用，请直接选择空闲座位'
  }
}
