import dayjs from 'dayjs'
import { BOOKING_RULE, SLOT_MINUTES } from './constants.js'
import { dayLabel, nextDays } from './format.js'

export function bookingDates() {
  return nextDays(BOOKING_RULE.advanceDays + 1).map(value => ({
    value,
    label: dayLabel(value),
    date: dayjs(value).format('MM/DD')
  }))
}

export function shortTime(value) {
  return value ? value.slice(0, 5) : '—'
}

export function checkInWindowChanged(info, previous, current) {
  if (info?.status !== 'PENDING_CHECKIN') return false
  const start = dayjs(info.windowStart).valueOf()
  const end = dayjs(info.windowEnd).valueOf()
  // 窗口两端都可签到，越过截止时刻才重新查询关闭状态。
  return (previous < start && current >= start) || (previous <= end && current > end)
}

function option(time) {
  return { value: time.format('HH:mm:ss'), label: time.format('HH:mm') }
}

export function bookingSlot(room, date, startTime, endTime, now = dayjs()) {
  const { minDurationMinutes, maxDurationMinutes } = BOOKING_RULE
  const open = dayjs(`${date} ${room.openTime}`)
  const close = dayjs(`${date} ${room.closeTime}`)
  const starts = []
  const ends = []
  // 从开门时刻排档，当前恰好整点时也必须选下一档。
  for (let time = open; !time.add(minDurationMinutes, 'minute').isAfter(close); time = time.add(SLOT_MINUTES, 'minute')) {
    if (time.isAfter(now)) starts.push(option(time))
  }
  if (!starts.length) {
    return { startOptions: [], endOptions: [], startTime: '', endTime: '', durationMinutes: 0 }
  }

  const start = starts.find(item => item.value === startTime) || starts[0]
  const from = dayjs(`${date} ${start.value}`)
  for (let duration = minDurationMinutes; duration <= maxDurationMinutes; duration += SLOT_MINUTES) {
    const time = from.add(duration, 'minute')
    if (time.isAfter(close)) break
    ends.push({ ...option(time), duration })
  }
  const end = ends.find(item => item.value === endTime) || ends.find(item => item.duration === 120) || ends.at(-1)
  return {
    startOptions: starts,
    endOptions: ends,
    startTime: start.value,
    endTime: end.value,
    durationMinutes: end.duration
  }
}
