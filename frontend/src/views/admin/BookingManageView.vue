<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">预约管理</h1>
        <p class="page-sub">仅可代取消尚未开始的待签到预约。学生会收到通知，不扣信用分。</p>
      </div>
    </div>
    <section class="card">
      <div class="toolbar">
        <el-input v-model.trim="keyword" placeholder="搜索学号或昵称" :prefix-icon="Search" clearable
          class="search" @keyup.enter="reload" @clear="reload" />
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD" placeholder="预约日期"
          style="width: 164px" @change="reload" />
        <el-select v-model="status" class="filter" placeholder="全部状态" clearable @change="reload">
          <el-option v-for="item in BOOKING_STATUS_TABS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>
      <el-table :data="list" v-loading="loading" row-key="id">
        <el-table-column label="预约号" prop="bookingNo" min-width="120" show-overflow-tooltip />
        <el-table-column label="学生" min-width="152">
          <template #default="{ row }">
            <div>{{ row.userName || '—' }}</div>
            <div class="cell-sub mono">{{ row.userStudentNo }}</div>
          </template>
        </el-table-column>
        <el-table-column label="自习室与座位" min-width="175">
          <template #default="{ row }">
            <div>{{ row.roomName || '自习室已删除' }}</div>
            <div class="cell-sub">{{ row.seatNo }} {{ SEAT_TYPE[row.seatType]?.text }}</div>
          </template>
        </el-table-column>
        <el-table-column label="预约时段" min-width="160">
          <template #default="{ row }">
            <div>{{ fullDate(row.startTime) }}</div>
            <div class="cell-sub mono">{{ clockTime(row.startTime) }} – {{ clockTime(row.endTime) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="状态" min-width="105">
          <template #default="{ row }">
            <span class="tag" :style="{ color: BOOKING_STATUS[row.status]?.color, background: BOOKING_STATUS[row.status]?.bg }">
              {{ row.statusText }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="取消原因" min-width="128" show-overflow-tooltip>
          <template #default="{ row }">{{ row.cancelReason || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" align="right" width="98" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.canCancel && dayjs(row.startTime).valueOf() > now" text type="danger" size="small"
              :loading="cancelling === row.id" @click="cancel(row)">代取消</el-button>
            <span v-else class="faint">—</span>
          </template>
        </el-table-column>
        <template #empty><EmptyState title="没有符合条件的预约" sub="请调整日期、状态或搜索词" /></template>
      </el-table>
      <el-pagination v-if="total > size" v-model:current-page="page" :page-size="size" :total="total"
        layout="total, prev, pager, next" @current-change="load" />
    </section>
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import dayjs from 'dayjs'
import EmptyState from '@/components/EmptyState.vue'
import { adminApi, bookingApi } from '@/api'
import { BOOKING_STATUS, BOOKING_STATUS_TABS, SEAT_TYPE } from '@/utils/constants'
import { clockTime, fullDate, timeRange } from '@/utils/format'

const route = useRoute()
const keyword = ref(String(route.query.keyword || ''))
const date = ref('')
const status = ref('')
const page = ref(1)
const size = 10
const total = ref(0)
const list = ref([])
const loading = ref(false)
const cancelling = ref(null)
const now = ref(Date.now())
let timer
let sequence = 0

onMounted(() => {
  load()
  timer = setInterval(() => { now.value = Date.now() }, 1000)
})
onUnmounted(() => clearInterval(timer))

async function load() {
  const id = ++sequence
  loading.value = true
  try {
    const { data } = await adminApi.bookings({
      page: page.value, size, keyword: keyword.value || undefined,
      date: date.value || undefined, status: status.value || undefined
    })
    if (id !== sequence) return
    list.value = data.list
    total.value = data.total
  } catch {
    if (id === sequence) {
      list.value = []
      total.value = 0
    }
  } finally {
    if (id === sequence) loading.value = false
  }
}

function reload() {
  page.value = 1
  load()
}

function reset() {
  keyword.value = ''
  date.value = ''
  status.value = ''
  reload()
}

async function cancel(row) {
  const info = `${row.userName} · ${row.roomName} ${row.seatNo} · ${timeRange(row.startTime, row.endTime)}`
  let reason
  try {
    const answer = await ElMessageBox.prompt(info, '代取消预约', {
      inputPlaceholder: '填写原因（选填），将通知学生并释放座位',
      confirmButtonText: '确认代取消', cancelButtonText: '返回', type: 'warning',
      inputValidator: value => !value || value.length <= 200 || '原因最多 200 字'
    })
    reason = answer.value?.trim()
  } catch {
    return
  }
  cancelling.value = row.id
  try {
    await bookingApi.cancel(row.id, reason)
    ElMessage.success('已释放座位，未扣除学生信用分')
    if (list.value.length === 1 && page.value > 1 && status.value) page.value--
  } catch {
    // 学生可能刚签到或取消，重新读取当前状态。
  } finally {
    cancelling.value = null
    await load()
  }
}
</script>

<style scoped src="./manage.css"></style>
