import test from 'node:test'
import assert from 'node:assert/strict'
import dayjs from 'dayjs'
import { querySeats } from '../src/api/seatQuery.js'

const room = { id: 1, status: 'OPEN', openTime: '08:00', closeTime: '22:00' }
const date = dayjs().add(1, 'day').format('YYYY-MM-DD')

test('推荐请求失败后仍保留空位，并清空旧选择与错误', async () => {
  const state = { date, sequence: 0, selected: { id: 1 }, slotError: '旧错误', recommendations: [{ id: 1 }] }
  const api = {
    async freeSeats() { return { data: [{ id: 2 }] } },
    async recommendedSeats() { throw new Error('请求失败') }
  }
  await querySeats(state, room, api)
  assert.equal(state.selected, null)
  assert.deepEqual(state.recommendations, [])
  assert.equal(state.slotError, '')
  assert.equal(state.freeIds.has(2), true)
  assert.equal(state.freeLoading, false)
  assert.match(state.recommendationError, /直接选择/)
})

test('切换时段后，旧推荐和旧空位不能覆盖最新选择', async () => {
  const state = { date, sequence: 0 }
  const api = {
    async freeSeats(id, params) { return { data: [{ id: params.startTime }] } },
    async recommendedSeats(id, params) { return { data: [{ id: params.startTime }] } }
  }
  const first = querySeats(state, room, api)
  await Promise.resolve()
  assert.equal(state.freeLoading, false)
  assert.equal(state.freeIds.has('08:00:00'), true)
  state.startTime = '09:00:00'
  const second = querySeats(state, room, api)
  state.startTime = '10:00:00'
  const third = querySeats(state, room, api)
  assert.equal(state.freeIds, null)
  assert.deepEqual(state.recommendations, [])
  await Promise.all([first, second, third])
  assert.deepEqual([...state.freeIds], ['10:00:00'])
  assert.deepEqual(state.recommendations, [{ id: '10:00:00' }])
})
