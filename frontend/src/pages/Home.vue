<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { Building2, ChevronDown, ChevronRight, CircleAlert, FileSearch, Filter, Plus, Search, Trash2, X } from '@lucide/vue'
import { account, api, notify, problem, signals, syncSignals } from '../api'
import { dateText } from '../format'
import type { Summary } from '../types'
import Sheet from '../components/Sheet.vue'
import '../styles/home.css'

const list = ref<Summary[]>([])
const selected = ref<Summary | null>(null)
const loading = ref(true)
const removing = ref(false)
const error = ref('')
const removeError = ref('')
const query = ref('')
const state = ref('all')
const order = ref('time')
const mobileFilters = ref(false)
const count = computed(() => list.value.reduce((n, item) => n + item.open, 0))
const shown = computed(() => {
  const keyword = query.value.trim().toLowerCase()
  const rows = list.value.filter(row => {
    if (keyword && ![row.company, row.position, row.city].some(text => text.toLowerCase().includes(keyword))) return false
    switch (state.value) {
      case 'todo': return row.open > 0
      case 'reviewing': return row.reviewing
      case 'unread': return row.unread > 0
      case 'done': return row.open === 0 && row.total > 0
      default: return true
    }
  })
  if (order.value === 'count') rows.sort((a,b) => b.open - a.open)
  if (order.value === 'company') rows.sort((a,b) => a.company.localeCompare(b.company, 'zh-CN'))
  return rows
})
function reset() { query.value = ''; state.value = 'all'; order.value = 'time' }
function status(row: Summary) {
  return row.unread ? '有新回复' : row.reviewing ? '复核中' : row.open ? row.open + ' 项待确认' : row.total ? '暂无待确认' : '待补充材料'
}
function statusClass(row: Summary) {
  return row.unread || row.reviewing ? '' : row.open ? 'warn' : row.total ? 'SAME' : 'MISSING'
}
async function load() {
  try { list.value = await api<Summary[]>('/offers'); error.value = '' }
  catch (e) { error.value = problem(e) }
  finally { loading.value = false }
}
function askRemove(item: Summary) { selected.value = item; removeError.value = '' }
async function remove() {
  if (!selected.value || removing.value) return
  const item = selected.value
  removing.value = true
  try {
    await api('/offers/' + item.id + '?version=' + item.version, 'DELETE')
    list.value = list.value.filter(row => row.id !== item.id)
    selected.value = null
    notify('报告及相关记录已删除')
    void syncSignals().catch(() => {})
  } catch (e) { removeError.value = problem(e); void load() }
  finally { removing.value = false }
}
watch(signals, () => { if (account.value) void load() })
onMounted(load)
</script>

<template>
  <div v-if="loading" class="loading">正在读取报告</div>
  <section v-else-if="error" class="panel empty"><CircleAlert /><p>{{ error }}</p><button class="btn" @click="load">重试</button></section>
  <div v-else class="home">
    <section class="hero-strip">
      <h1>我的核对</h1>
      <p v-if="list.length">{{ list.length }} 份报告<span> · </span>{{ count }} 项待确认</p>
      <p v-else>从第一份招聘材料开始</p>
      <img class="art" src="/inspection.webp" alt="" />
    </section>
    <div v-if="list.length" class="home-tools">
      <div class="input-wrap"><Search />
        <input v-model="query" type="search" placeholder="搜索岗位、公司或城市" aria-label="搜索岗位、公司或城市" />
      </div>
      <button type="button" class="btn filter-switch" :class="{ subtle: state !== 'all' || order !== 'time' }"
        :aria-expanded="mobileFilters" @click="mobileFilters = !mobileFilters">
        <X v-if="mobileFilters" /><Filter v-else />筛选
      </button>
      <div class="filters" :class="{ expanded: mobileFilters }">
        <label><select v-model="state" aria-label="筛选状态">
          <option value="all">全部状态</option><option value="todo">待确认</option><option value="reviewing">复核中</option>
          <option value="unread">有新回复</option><option value="done">暂无待确认</option>
        </select><ChevronDown /></label>
        <label><select v-model="order" aria-label="排序方式">
          <option value="time">最近更新</option><option value="count">待确认项最多</option><option value="company">公司名称</option>
        </select><ChevronDown /></label>
      </div>
    </div>
    <section v-if="!list.length" class="panel empty">
      <FileSearch /><h2>还没有核对报告</h2><p>先录入岗位和一份材料，收到新消息再补充。</p>
      <RouterLink to="/offers/new" class="btn primary"><Plus />新建核对</RouterLink>
    </section>
    <section v-else-if="!shown.length" class="panel empty">
      <Search /><h2>没有找到匹配的报告</h2>
      <button type="button" class="link-btn" @click="reset">清空搜索和筛选</button>
    </section>
    <section v-else class="reports panel" aria-label="核对报告列表">
      <div class="reports-title report-grid"><span>岗位名称</span><span>公司名称</span><span>城市</span><span>核对状态</span><span>更新时间</span><span>操作</span></div>
      <div v-for="row in shown" :key="row.id" class="report-row">
        <RouterLink class="report-grid report-link" :to="'/offers/' + row.id">
          <div class="report-main"><strong>{{ row.position }}</strong>
            <span class="mini-company"><Building2 />{{ row.company }}{{ row.city ? ' · ' + row.city : '' }}</span>
          </div>
          <span class="report-desktop">{{ row.company }}</span>
          <span class="report-desktop">{{ row.city || '—' }}</span>
          <span class="job-state"><span class="pill" :class="statusClass(row)">{{ status(row) }}</span></span>
          <span class="report-desktop muted">{{ dateText(row.updatedAt) }}</span>
          <span class="report-open"><ChevronRight /></span>
        </RouterLink>
        <button type="button" class="icon-btn delete-report" :aria-label="'删除 ' + row.position" title="删除报告" @click="askRemove(row)"><Trash2 /></button>
      </div>
    </section>
    <Sheet v-if="selected" title="删除这份核对报告？" @close="!removing && (selected = null)">
      <div class="reading"><h3>{{ selected.company }} · {{ selected.position }}</h3>
        <p>材料、确认记录和复核消息将一并删除。老师端也会移除相关申请。删除后无法恢复。</p>
        <p v-if="removeError" role="alert" class="error">{{ removeError }}</p>
      </div>
      <template #actions>
        <button type="button" class="btn" :disabled="removing" @click="selected = null">取消</button>
        <button type="button" class="btn danger" :disabled="removing" @click="remove">确认删除</button>
      </template>
    </Sheet>
  </div>
</template>
