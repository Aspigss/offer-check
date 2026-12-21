<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Building2, Check, ChevronLeft, ChevronRight, FileSearch, ListChecks, Mail, Pencil, Printer, Send, Trash2 } from '@lucide/vue'
import { account, api, config, notify, problem, signals, syncSignals } from '../api'
import { dateText } from '../format'
import { labels, sources, type Report, type Item } from '../types'
import Sheet from '../components/Sheet.vue'
import EvidencePane from '../components/EvidencePane.vue'
import PrintReport from '../components/PrintReport.vue'
import ShareReview from '../components/ShareReview.vue'
import QuestionList from '../components/QuestionList.vue'
import '../styles/report.css'

const id = Number(useRoute().params.id)
const router = useRouter()
const path = '/offers/' + id
const report = ref<Report>()
const loadError = ref('')
const error = ref('')
const busy = ref(false)
const panel = ref<''|'note'|'detail'|'remove'|'share'|'reopen'|'questions'>('')
const selected = ref('')
const onlyOpen = ref(false)
const note = ref('')
const compact = window.matchMedia('(max-width: 960px)')
const details = computed(() => report.value?.offer)
const all = computed(() => report.value?.items || [])
const confirmed = computed(() => new Map(report.value?.confirmations.map(c => [c.key,c])))
const todo = computed(() => all.value.filter(i => i.status !== 'SAME' && !confirmed.value.has(i.key)))
const grouped = computed(() => (['DIFF','FEE','MISSING'] as const).map(status => ({
  status, count:todo.value.filter(i => i.status === status).length
})).filter(g => g.count))
const rows = computed(() => onlyOpen.value ? todo.value : all.value)
const current = computed(() => rows.value.find(item => item.key === selected.value) || rows.value[0])
const pending = computed(() => report.value?.reviews.find(r => !r.reply))
const unread = computed(() => report.value?.reviews.find(r => r.reply && !r.readAt))
const result = computed(() => pending.value || unread.value)
const confirmation = computed(() => confirmed.value.get(current.value?.key))
const reportLink = computed(() => '/reviews?id=' + result.value?.id)
let readSequence = 0
async function load() {
  const seq = ++readSequence
  try {
    const value = await api<Report>(path)
    if (seq !== readSequence) return
    report.value = value
    loadError.value = ''
    if (!selected.value) selected.value = todo.value[0]?.key || value.items[0]?.key || ''
  } catch (e) { if (seq === readSequence) loadError.value = problem(e) }
}
function widthChanged() { if (!compact.matches && panel.value === 'detail') panel.value = '' }
onMounted(() => { void load(); compact.addEventListener('change',widthChanged) })
onBeforeUnmount(() => { compact.removeEventListener('change',widthChanged) })
watch(signals, () => { if (account.value && report.value && !busy.value) void load() })
function choose(item: Item) {
  selected.value = item.key
  if (compact.matches) panel.value = 'detail'
}
function record() {
  note.value = confirmation.value?.note || ''
  error.value = ''
  panel.value = 'note'
}
function dismiss() {
  if (busy.value) return
  panel.value = compact.matches && ['note','reopen'].includes(panel.value) ? 'detail' : ''
  error.value = ''
}
async function mutate(action: 'note' | 'reopen' | 'remove') {
  if (!details.value || busy.value) return
  error.value = ''
  if (action === 'note' && !note.value.trim()) { error.value = '请写下核实结果或 HR 的答复'; return }
  const version = details.value.version
  busy.value = true
  readSequence++
  try {
    if (action === 'remove') {
      await api(path + '?version=' + version, 'DELETE')
      panel.value = ''
      await router.replace('/offers')
      notify('报告及相关记录已删除')
      void syncSignals().catch(() => {})
      return
    }
    const url = path + '/confirmations/' + current.value.key
    report.value = action === 'note'
      ? await api<Report>(url, 'PUT', { note:note.value, version })
      : await api<Report>(url + '?version=' + version, 'DELETE')
    panel.value = ''
    if (onlyOpen.value && !todo.value.length) onlyOpen.value = false
    notify(action === 'note' ? '已记录确认结果' : '已恢复为待确认')
  } catch (e) { error.value = problem(e) }
  finally { busy.value = false }
}
async function sent() {
  panel.value = ''
  notify('已提交，老师回复后会出现在复核消息中')
  await load()
  void syncSignals().catch(() => {})
}
function print() { window.print() }
</script>

<template>
  <section v-if="loadError" class="panel empty"><p>{{ loadError }}</p><RouterLink class="btn" to="/offers">返回我的核对</RouterLink></section>
  <div v-else-if="!report || !details" class="loading">正在核对原文</div>
  <div v-else>
    <section class="report-screen">
      <RouterLink class="back" to="/offers"><ChevronLeft />返回我的核对</RouterLink>
      <div class="title-row report-heading">
        <div class="heading-content">
          <h1>{{ details.position }}</h1>
          <p class="report-meta"><Building2 />{{ details.company }}<span v-if="details.city">·</span>{{ details.city }}
            <span class="report-date">·　{{ dateText(details.updatedAt) }}更新</span>
          </p>
        </div>
        <div class="report-actions">
          <RouterLink class="btn" :to="path + '/edit'"><Pencil />编辑材料</RouterLink>
          <RouterLink v-if="result" class="btn primary" :to="reportLink"><Mail />{{ pending ? '查看复核进度' : '查看新回复' }}</RouterLink>
          <button v-else type="button" class="btn primary" @click="panel='share'" :disabled="!config.reviewerAvailable">
            <Send />{{ config.reviewerAvailable ? '申请复核' : '暂未开通复核' }}
          </button>
        </div>
      </div>
      <section class="hero-strip summary-strip">
        <h2 v-if="todo.length">有 <strong>{{ todo.length }}</strong> 项承诺值得再确认</h2>
        <h2 v-else-if="confirmed.size">待确认的项目已记录</h2>
        <h2 v-else-if="all.length">暂无需要追问的差异</h2>
        <h2 v-else>还需要更明确的原文</h2>
        <ul v-if="grouped.length" class="group-counts">
          <li v-for="g in grouped" :key="g.status"><span :class="['dot',g.status]"></span>{{ g.count }} 项{{ labels[g.status] }}</li>
        </ul>
        <p v-else>{{ all.length ? '请保留书面回复，并核对签约文件' : '补充薪资、工作地点或试用期等条款' }}</p>
        <img class="art" src="/inspection.webp" alt="" />
      </section>
      <div v-if="all.length" class="comparison">
        <section class="panel compare-panel">
          <div class="compare-title"><h2>承诺对照</h2>
            <div class="tabs">
              <button type="button" :class="{active:!onlyOpen}" :aria-pressed="!onlyOpen" @click="onlyOpen = false">全部 {{ all.length }}</button>
              <button type="button" :class="{active:onlyOpen}" :aria-pressed="onlyOpen" @click="onlyOpen = true">待确认 {{ todo.length }}</button>
            </div>
          </div>
          <div v-if="!rows.length" class="empty"><Check /><h3>当前没有待确认项</h3><button type="button" class="link-btn" @click="onlyOpen = false">查看全部</button></div>
          <template v-else>
            <div class="comparison-head comparison-grid">
              <span>核对项</span><span v-for="s in sources" :key="s.key">{{ s.name }}</span>
            </div>
            <button v-for="row in rows" :key="row.key" type="button" class="comparison-line comparison-grid"
              :class="{ selected: current?.key === row.key }" :aria-pressed="current?.key === row.key" @click="choose(row)">
              <span class="comparison-label">
                <span :class="['dot',confirmed.has(row.key) ? 'SAME' : row.status]">
                  <Check v-if="confirmed.has(row.key) || row.status === 'SAME'" />
                </span>
                <span>{{ row.label }}<small v-if="confirmed.has(row.key)">已记录</small></span>
              </span>
              <span v-for="(e,i) in row.evidence" :key="i" class="comparison-cell" :class="{ unknown:!e.quote || e.value === '未明确' }">
                <span class="sr">{{ sources[i].name }}</span>{{ e.value }}
              </span>
              <span class="mobile-state pill" :class="confirmed.has(row.key) ? 'SAME' : row.status">{{ confirmed.has(row.key) ? '已记录' : row.status === 'SAME' && row.key === 'fee' ? '免收表述' : labels[row.status] }}</span>
              <ChevronRight class="line-chevron" />
            </button>
          </template>
          <button v-if="todo.length" type="button" class="btn subtle full question-list" @click="panel = 'questions'">
            <ListChecks />整理追问清单
          </button>
        </section>
        <aside v-if="current" class="panel inspector" aria-live="polite">
          <EvidencePane :key="current.key" :item="current" :offer="details" :confirmation="confirmation" @record="record" @reopen="panel = 'reopen'" />
        </aside>
      </div>
      <div v-else class="panel empty"><FileSearch /><h3>暂未识别到可核对的条款</h3>
        <p>可尝试补充“固定底薪 8000 元”这样的具体原句。无法识别的内容请手动核实。</p>
        <RouterLink :to="path + '/edit'" class="btn"><Pencil />补充材料</RouterLink>
      </div>
      <div class="report-footer">
        <p>仅对已识别的表述进行比较，结果供沟通参考。请以完整书面材料为准。</p>
        <div class="row">
          <button v-if="all.length" type="button" class="text-btn" @click="print"><Printer />打印或存为 PDF</button>
          <button type="button" class="text-btn remove" @click="panel='remove'"><Trash2 />删除报告</button>
        </div>
      </div>
    </section>
    <PrintReport :report="report" />
    <QuestionList v-if="panel === 'questions'" :items="todo" @close="dismiss" />
    <Sheet v-if="panel === 'detail' && current" :title="current.label" @close="dismiss">
      <EvidencePane mobile :item="current" :offer="details" :confirmation="confirmation" @record="record" @reopen="panel='reopen'" />
    </Sheet>
    <ShareReview v-if="panel === 'share'" :report="report" :item-key="current?.key || all[0]?.key || ''" @close="dismiss" @sent="sent" />
    <Sheet v-if="panel === 'note' && current" :title="'记录确认结果 · ' + current.label" @close="dismiss">
      <div class="reading">
        <p class="notice">{{ current.question }}</p>
        <label class="field">书面答复或核实结果<textarea v-model="note" rows="5" maxlength="600" placeholder="记录对方的答复、确认日期或需要保留的凭证"></textarea></label>
        <p class="muted small">保存后本项将移出待确认清单，原始证据保持不变。</p>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
      </div>
      <template #actions><button class="btn" @click="dismiss">取消</button>
        <button class="btn primary" :disabled="busy" @click="mutate('note')">保存记录</button>
      </template>
    </Sheet>
    <Sheet v-if="panel === 'remove' || panel === 'reopen'" :title="panel === 'remove' ? '删除核对报告？' : '重新标为待确认？'" @close="dismiss">
      <p>{{ panel === 'remove' ? '原始材料、确认记录和复核消息将一并删除，无法恢复。' : '这会移除本项确认记录，原始证据仍然保留。' }}</p>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <template #actions><button class="btn" @click="dismiss">取消</button>
        <button class="btn danger" :disabled="busy" @click="mutate(panel === 'remove' ? 'remove' : 'reopen')">{{ panel === 'remove' ? '确认删除' : '移除记录' }}</button>
      </template>
    </Sheet>
  </div>
</template>
