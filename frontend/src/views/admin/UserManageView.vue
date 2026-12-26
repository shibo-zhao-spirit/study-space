<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">用户管理</h1>
        <p class="page-sub">禁用学生账号前，请先处理待签到和使用中的预约。禁用后将立即退出登录。</p>
      </div>
    </div>
    <section class="card">
      <div class="toolbar">
        <el-input v-model.trim="keyword" placeholder="搜索学号或昵称" :prefix-icon="Search" clearable
          class="search" @keyup.enter="reload" @clear="reload" />
        <el-select v-model="status" class="filter" clearable placeholder="全部状态" @change="reload">
          <el-option label="已启用" :value="1" />
          <el-option label="已禁用" :value="0" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>
      <el-table :data="list" v-loading="loading" row-key="id">
        <el-table-column label="用户" min-width="165">
          <template #default="{ row }">
            <div>{{ row.nickname }}</div>
            <div class="cell-sub mono">{{ row.studentNo }}</div>
          </template>
        </el-table-column>
        <el-table-column label="角色" min-width="92">
          <template #default="{ row }">{{ row.role === 'ADMIN' ? '管理员' : '学生' }}</template>
        </el-table-column>
        <el-table-column label="信用分" min-width="215">
          <template #default="{ row }">
            <span class="num">{{ row.creditScore }}</span>
            <div v-if="row.banUntil" class="cell-sub">禁约至 {{ row.banUntil }}</div>
          </template>
        </el-table-column>
        <el-table-column label="账号状态" min-width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '已启用' : '已禁用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" align="right" width="240" fixed="right">
          <template #default="{ row }">
            <el-button text type="primary" size="small" :loading="reading === row.id" @click="showCredit(row)">信用详情</el-button>
            <template v-if="row.role === 'STUDENT' && row.id !== store.user?.id">
              <el-button text type="primary" size="small"
                @click="router.push({ path: '/admin/bookings', query: { keyword: row.studentNo } })">查预约</el-button>
              <el-button text :type="row.status === 1 ? 'danger' : 'primary'" size="small"
                :loading="changing === row.id" @click="changeStatus(row)">{{ row.status === 1 ? '禁用' : '启用' }}</el-button>
            </template>
          </template>
        </el-table-column>
        <template #empty><EmptyState title="没有符合条件的用户" sub="请调整账号状态或搜索词" /></template>
      </el-table>
      <el-pagination v-if="total > size" v-model:current-page="page" :page-size="size" :total="total"
        layout="total, prev, pager, next" @current-change="load" />
    </section>
    <el-dialog v-model="visible" :title="title" width="640px">
      <template v-if="credit">
        <strong>当前信用分 {{ credit.creditScore }} 分</strong>
        <p>{{ credit.message }}</p>
        <p>近期有效违约 {{ credit.recentViolationCount }} 次</p>
        <el-table :data="credit.recentViolations" max-height="320" empty-text="近期没有违约记录">
          <el-table-column label="发生时间" prop="happenTime" width="176" />
          <el-table-column label="类型" prop="typeText" width="110" />
          <el-table-column label="扣分" prop="deductScore" width="64" />
          <el-table-column label="原因" prop="reason" />
        </el-table>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import EmptyState from '@/components/EmptyState.vue'
import { useUserStore } from '@/stores/user'
import { adminApi } from '@/api'

const router = useRouter()
const store = useUserStore()
const keyword = ref('')
const status = ref()
const page = ref(1)
const size = 10
const total = ref(0)
const list = ref([])
const loading = ref(false)
const changing = ref(null)
const reading = ref(null)
const credit = ref(null)
const visible = ref(false)
const title = ref('')
let sequence = 0

onMounted(load)

async function load() {
  const id = ++sequence
  loading.value = true
  try {
    const { data } = await adminApi.users({
      page: page.value, size, keyword: keyword.value || undefined, status: status.value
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
  status.value = undefined
  reload()
}

async function showCredit(row) {
  if (reading.value) return
  reading.value = row.id
  try {
    const { data } = await adminApi.credit(row.id)
    credit.value = data
    title.value = row.nickname + ' · ' + row.studentNo
    visible.value = true
  } catch {
    visible.value = false
  } finally {
    reading.value = null
  }
}

async function changeStatus(row) {
  const disable = row.status === 1
  const action = disable ? '禁用' : '启用'
  const hint = disable ? '该学生将立即退出登录。' : '该学生可重新登录，信用禁约期限不变。'
  try {
    await ElMessageBox.confirm(
      `确认${action} ${row.nickname}（${row.studentNo}）？${hint}`, action + '账号',
      { type: 'warning', confirmButtonText: action, cancelButtonText: '返回' }
    )
  } catch {
    return
  }
  changing.value = row.id
  try {
    await adminApi.updateUserStatus(row.id, disable ? 0 : 1)
    ElMessage.success('账号已' + action)
    if (list.value.length === 1 && page.value > 1 && status.value === row.status) page.value--
  } catch {
    // 服务器已提示拒绝原因，刷新列表核对账号状态。
  } finally {
    changing.value = null
    await load()
  }
}
</script>

<style scoped src="./manage.css"></style>
