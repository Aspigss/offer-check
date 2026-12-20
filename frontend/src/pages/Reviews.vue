<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowUpRight, Check, ChevronLeft, CircleAlert, Clock3, MessagesSquare, MessageSquareMore, Send, Undo2 } from '@lucide/vue'
import { account, api, notify, problem, signals, syncSignals } from '../api'
import { dateText, numberId } from '../format'
import type { Review } from '../types'
import Sheet from '../components/Sheet.vue'
import '../styles/reviews.css'

const route = useRoute()
const router = useRouter()
const student = account.value?.role === 'STUDENT'
const list = ref<Review[]>([])
const chosen = ref(Number(route.query.id) || 0)
const tab = ref<'open' | 'closed'>('open')
const loading = ref(true)
const showDetail = ref(!!chosen.value)
const error = ref('')
const actionError = ref('')
const busy = ref(false)
const compose = ref<Record<number,string>>({})
const remove = ref<Review | null>(null)
const open = computed(() => list.value.filter(row => !row.reply))
const done = computed(() => list.value.filter(row => row.reply).sort((a,b) => b.repliedAt! - a.repliedAt!))
const visible = computed(() => tab.value === 'open' ? open.value : done.value)
const current = computed(() => visible.value.find(row => row.id === chosen.value) || visible.value[0])
const label = computed(() => student ? '复核中' : '待处理')
const hasUnread = computed(() => done.value.some(row => !row.readAt))
let index = 0
async function load(initial = false) {
  const round = ++index
  try {
    const data = await api<Review[]>('/reviews')
    if (round !== index) return
    error.value = ''
    const was = current.value
    const found = data.find(row => row.id === (initial ? chosen.value : was?.id))
    list.value = data
    for (const id of Object.keys(compose.value)) {
      if (!data.some(row => row.id === Number(id) && !row.reply)) delete compose.value[Number(id)]
    }
    if (remove.value && !data.some(row => row.id === remove.value!.id)) remove.value = null
    if (initial) {
      tab.value = found ? (found.reply ? 'closed' : 'open') : ((!open.value.length || (student && hasUnread.value)) ? 'closed' : 'open')
      if (!data.length) tab.value = 'open'
    } else if (found && was && found.reply && !was.reply && student) {
      tab.value = 'closed'
      chosen.value = found.id
      notify('收到了老师的复核意见')
    } else if (!data.length || !visible.value.length) {
      tab.value = open.value.length || !done.value.length ? 'open' : 'closed'
    }
    if (was && !found) {
      showDetail.value = false
      actionError.value = ''
    }
    if (current.value) chosen.value = current.value.id
  } catch (e) {
    if (round === index) {
      error.value = problem(e)
      list.value = []
    }
  } finally { if (round === index) loading.value = false }
}
function change(next: 'open' | 'closed') {
  tab.value = next
  chosen.value = visible.value[0]?.id || 0
  showDetail.value = false
  actionError.value = ''
}
function select(r: Review) {
  chosen.value = r.id
  showDetail.value = true
  actionError.value = ''
}
async function send() {
  const item = current.value
  if (!item || busy.value) return
  const reply = (compose.value[item.id] || '').trim()
  if (!reply) { actionError.value = '请先写下复核意见'; return }
  busy.value = true
  try {
    await api('/reviews/' + item.id + '/reply','POST',{ reply })
    delete compose.value[item.id]
    actionError.value = ''
    notify('已发送回复，学生端将收到消息')
    await load()
    tab.value = 'closed'
    chosen.value = item.id
    void syncSignals().catch(() => {})
  } catch (e) { actionError.value = problem(e); await load() }
  finally { busy.value = false }
}
async function withdraw() {
  if (!remove.value || busy.value) return
  busy.value = true
  try {
    await api('/reviews/' + remove.value.id, 'DELETE')
    remove.value = null
    notify('分享已移除，原始报告仍保留')
    await load()
    void syncSignals().catch(() => {})
  } catch (e) { actionError.value = problem(e) }
  finally { busy.value = false }
}
async function markRead(item: Review) {
  if (!item || item.readAt || busy.value) return
  try {
    await api('/reviews/' + item.id + '/read','POST')
    item.readAt = Date.now()
    void syncSignals().catch(() => {})
  } catch (e) { actionError.value = problem(e) }
}
function detailsBack() {
  showDetail.value = false
  if (route.query.id) void router.replace('/reviews')
}
onMounted(() => { void load(true) })
watch(signals, () => { if (account.value && !busy.value && !loading.value) void load() })
</script>
<template>
  <div class="reviews" :class="{ showing:showDetail && current }">
    <div class="review-title title-row">
      <h1>{{ student ? '复核消息' : '复核工作台' }}</h1>
      <button v-if="showDetail" type="button" class="back mobile-back" @click="detailsBack"><ChevronLeft />返回列表</button>
    </div>
    <div v-if="loading" class="loading">正在同步消息</div>
    <div v-else-if="error" class="panel empty"><CircleAlert /><p>{{ error }}</p><button type="button" class="btn" @click="load(true)">重试</button></div>
    <div v-else-if="!list.length" class="panel empty no-requests">
      <MessagesSquare /><h2>{{ student ? '还没有复核消息' : '暂时没有复核申请' }}</h2>
      <p>{{ student ? '在核对报告中选择“申请复核”，提交希望老师查看的片段。' : '学生提交申请后，这里会自动显示他们主动分享的片段和问题。' }}</p>
      <RouterLink v-if="student" class="btn" to="/offers">查看我的核对</RouterLink>
    </div>
    <div v-else class="inbox">
      <section class="panel queue">
        <div class="tabs">
          <button type="button" :class="{active:tab==='open'}" @click="change('open')">{{ label }}（{{ open.length }}）</button>
          <button type="button" :class="{active:tab==='closed'}" @click="change('closed')">已回复（{{ done.length }}）<span v-if="student && hasUnread" class="dot DIFF"></span></button>
        </div>
        <div v-if="!visible.length" class="empty"><p>暂无{{ tab === 'open' ? label : '已回复' }}的申请</p></div>
        <button v-for="item in visible" :key="item.id" type="button" class="queue-row" :class="{ active:current?.id === item.id }" @click="select(item)">
          <MessageSquareMore />
          <span class="queue-body">
            <span class="queue-label">
              <strong>{{ student ? item.position : '复核申请 ' + numberId(item.id) }}</strong>
              <span v-if="student && item.reply && !item.readAt" class="pill">新回复</span>
            </span>
            <span class="queue-question">{{ item.question }}</span>
            <small>{{ dateText(item.repliedAt || item.submittedAt,true) }}</small>
          </span>
        </button>
      </section>
      <section v-if="current" class="panel request-detail">
        <div class="request-head">
          <h2><MessageSquareMore />复核申请 {{ numberId(current.id) }}</h2>
          <span :class="['pill',current.reply ? 'SAME' : 'warn']">{{ current.reply ? '已回复' : label }}</span>
        </div>
        <div class="request-caption">
          <span><Clock3 />{{ dateText(current.submittedAt,true) }} 提交</span>
          <span v-if="student">报告第 {{ current.version }} 版</span>
          <span v-else>仅显示学生分享的内容</span>
        </div>
        <div v-if="student" class="review-role">
          <strong>{{ current.company }} · {{ current.position }}</strong>
          <RouterLink :to="'/offers/' + current.offerId" class="link-btn">查看报告<ArrowUpRight /></RouterLink>
        </div>
        <div class="shared-text">
          <h3>复核问题</h3><p>{{ current.question }}</p>
          <h3>分享片段</h3><p>{{ current.excerpt }}</p>
        </div>
        <template v-if="current.reply">
          <div class="teacher-reply">
            <h3>老师的复核意见</h3>
            <p>{{ current.reply }}</p>
            <span class="small muted">{{ dateText(current.repliedAt!,true) }} 回复</span>
          </div>
        </template>
        <p v-else-if="student" class="notice">已提交给老师，回复后将在这里显示。你可以随时撤回这次分享。</p>
        <form v-else @submit.prevent="send">
          <label class="field">复核意见
            <textarea :key="current.id" v-model="compose[current.id]" rows="5" maxlength="2000"
              placeholder="结合原文写下需要确认的条款，以及建议向 HR 索取的书面说明…" required></textarea>
          </label>
          <div class="request-actions"><button type="submit" class="btn primary" :disabled="busy"><Send />发送回复</button></div>
        </form>
        <div v-if="student" class="request-actions">
          <button class="text-btn remove" @click="remove = current; actionError=''"><Undo2 />{{ current.reply ? '删除本次分享' : '撤回申请' }}</button>
          <button v-if="current.reply && !current.readAt" class="btn compact" @click="markRead(current)"><Check />标为已读</button>
        </div>
        <p v-if="actionError" role="alert" class="error">{{ actionError }}</p>
      </section>
      <section v-else class="panel empty inbox-placeholder"><MessagesSquare /><p>选择一条申请查看详情</p></section>
    </div>
    <Sheet v-if="remove" :title="remove.reply ? '删除本次分享？' : '撤回复核申请？'" @close="!busy && (remove=null)">
      <p>会同时移除两端的分享片段、复核问题和相关回复。你的核对报告不受影响。</p>
      <p v-if="actionError" role="alert" class="error">{{ actionError }}</p>
      <template #actions>
        <button type="button" class="btn" :disabled="busy" @click="remove=null">取消</button>
        <button type="button" class="btn danger" :disabled="busy" @click="withdraw">{{ remove.reply ? '确认删除' : '确认撤回' }}</button>
      </template>
    </Sheet>
  </div>
</template>
