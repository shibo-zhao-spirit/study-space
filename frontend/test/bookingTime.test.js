import test from 'node:test'
import assert from 'node:assert/strict'
import dayjs from 'dayjs'
import { bookingDates, bookingSlot, checkInWindowChanged } from '../src/utils/bookingTime.js'

const room = { openTime: '08:00', closeTime: '22:00' }
const date = '2026-12-25'

test('签到窗口在起点开放，超过终点才关闭，关闭后不再反复刷新', () => {
  const info = { status: 'PENDING_CHECKIN', windowStart: date + ' 11:45', windowEnd: date + ' 12:15' }
  const begin = dayjs(info.windowStart).valueOf()
  const end = dayjs(info.windowEnd).valueOf()
  assert.equal(checkInWindowChanged(info, begin - 1, begin), true)
  assert.equal(checkInWindowChanged(info, end - 1, end), false)
  assert.equal(checkInWindowChanged(info, end, end + 1), true)
  assert.equal(checkInWindowChanged(info, end + 1, end + 1000), false)
})

test('包含今天和第七天，共八天', () => {
  const dates = bookingDates()
  assert.equal(dates.length, 8)
  assert.equal(dates[0].value, dayjs().format('YYYY-MM-DD'))
  assert.equal(dates[7].value, dayjs().add(7, 'day').format('YYYY-MM-DD'))
})

test('13:56 可选 14:00，恰好 14:00 或已过 1 秒则从 14:30 起选', () => {
  const before = bookingSlot(room, date, '', '', dayjs(date + ' 13:56'))
  const exact = bookingSlot(room, date, '', '', dayjs(date + ' 14:00'))
  const after = bookingSlot(room, date, '', '', dayjs(date + ' 14:00:01'))
  assert.equal(before.startTime, '14:00:00')
  assert.equal(exact.startTime, '14:30:00')
  assert.equal(after.startTime, '14:30:00')
})

test('从开门时刻排档，只显示 60 至 240 分钟的结束选项', () => {
  const morning = { openTime: '08:15', closeTime: '16:00' }
  const slot = bookingSlot(morning, date, '', '', dayjs(date).subtract(1, 'day'))
  assert.equal(slot.startTime, '08:15:00')
  assert.equal(slot.startOptions[1].value, '08:45:00')
  assert.deepEqual(slot.endOptions.map(opt => opt.duration), [60, 90, 120, 150, 180, 210, 240])
  assert.equal(slot.startOptions.at(-1).value, '14:45:00')
})

test('剩余时段只够一小时可选，到最后一个起点时不再可选', () => {
  const available = bookingSlot(room, date, '', '', dayjs(date + ' 20:59'))
  const closed = bookingSlot(room, date, '', '', dayjs(date + ' 21:00'))
  assert.equal(available.startTime, '21:00:00')
  assert.equal(available.endTime, '22:00:00')
  assert.equal(closed.startOptions.length, 0)
  assert.equal(closed.endTime, '')
})
