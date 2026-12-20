<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, BriefcaseBusiness, Building2, Check, ChevronLeft, FileInput, MapPin, Paperclip, ShieldCheck, Sparkles, X } from '@lucide/vue'
import Sheet from '../components/Sheet.vue'
import { account, api, config, notify, problem, syncSignals } from '../api'
import { redact } from '../format'
import { readLocalFile } from '../readers'
import { sources, type Draft, type MaterialKey, type Report } from '../types'
import '../styles/editor.css'

const route = useRoute()
const router = useRouter()
const id = Number(route.params.id) || 0
const back = id ? '/offers/' + id : '/offers'
const loading = ref(!!id)
const loadError = ref('')
const error = ref('')
const form = reactive<Draft>({ company: '', position: '', city: '', ad: '', chat: '', letter: '' })
const original = ref(JSON.stringify(form))
const saved = ref(false)
const busy = ref(false)
const shareWarning = ref(false)
const filePicker = ref<HTMLInputElement>()
const active = ref<MaterialKey>('ad')
const draft = ref('')
const fileMessage = ref('')
const preview = ref<'read' | 'redact' | ''>('')
const progress = ref('')
let reader: AbortController | null = null
const label = computed(() => sources.find(s => s.key === active.value)!.name)
const filled = computed(() => sources.filter(s => form[s.key].trim()).length)
const dirty = computed(() => !saved.value && (JSON.stringify(form) !== original.value || !!preview.value || !!progress.value))
const confirmWarning = computed(() => {
  if (!shareWarning.value) return false
  const previous: Draft = JSON.parse(original.value)
  return sources.some(s => previous[s.key].trim() !== form[s.key].trim())
})
const hints: Record<MaterialKey,string> = {
  ad: '粘贴招聘广告原文，例如薪资区间、工作地点和福利说明…',
  chat: '粘贴 HR 对底薪、试用期或入职条件的具体回复，建议保留上下文…',
  letter: '粘贴录用通知里有关薪酬、入职时间和工作安排的条款…'
}
function warn(e: BeforeUnloadEvent) {
  if (dirty.value) { e.preventDefault(); e.returnValue = true }
}
onBeforeRouteLeave(() => !account.value || !dirty.value || window.confirm('材料尚未保存，确定离开吗？'))
onMounted(async () => {
  window.addEventListener('beforeunload', warn)
  if (!id) return
  try {
    const current = await api<Report>('/offers/' + id)
    const { company, position, city, ad, chat, letter, version } = current.offer
    Object.assign(form, { company, position, city, ad, chat, letter, version })
    active.value = sources.find(source => form[source.key])?.key ?? 'ad'
    original.value = JSON.stringify(form)
    shareWarning.value = !!current.confirmations.length || current.reviews.some(r => !r.reply)
  } catch (e) { loadError.value = problem(e) }
  finally { loading.value = false }
})
onBeforeUnmount(() => { stopReading(); window.removeEventListener('beforeunload', warn) })
function stopReading() { reader?.abort(); reader = null; progress.value = '' }
async function importFile(file?: File) {
  if (!file || busy.value || progress.value) return
  error.value = ''
  const controller = new AbortController()
  reader = controller
  progress.value = '正在读取文件…'
  try {
    const result = await readLocalFile(file, text => { if (reader === controller) progress.value = text }, controller.signal)
    if (reader !== controller) return
    draft.value = result
    preview.value = 'read'
    fileMessage.value = '文件在浏览器本地读取。请检查工资、金额和否定词，修正识别错误后再写入。'
  } catch (e) {
    if (controller.signal.aborted) return
    error.value = /[\u4e00-\u9fff]/.test(problem(e)) ? problem(e) : '未能读取文件，请确认格式，或改为直接粘贴文字'
  } finally { if (reader === controller) { reader = null; progress.value = '' } }
}
function picked() {
  if (!filePicker.value) return
  const file = filePicker.value.files?.[0]
  filePicker.value.value = ''
  void importFile(file)
}
function paste(e: ClipboardEvent) {
  const file = e.clipboardData?.files?.[0]
  if (file) { e.preventDefault(); void importFile(file) }
}
function mask() {
  if (!form[active.value].trim()) { notify('先在当前材料里添加文字'); return }
  draft.value = redact(form[active.value])
  preview.value = 'redact'
  fileMessage.value = draft.value === form[active.value]
    ? '未识别到常见的联系方式或证件号。请手动检查姓名、地址和公司机密。'
    : '已预览对电话、邮箱、部分证件号和社交账号的遮盖。姓名、地址和其他隐私请手动修改。'
}
function closePreview() { preview.value = ''; draft.value = '' }
function insert(append: boolean) {
  const text = [append ? form[active.value].trim() : '', draft.value.trim()].filter(Boolean).join('\n')
  if (text.length > 10000) { error.value = '每份材料最多 10,000 个字符，请精简'; return }
  form[active.value] = text
  error.value = ''
  closePreview()
}
async function save() {
  if (busy.value || progress.value) return
  error.value = ''
  if (!form.company.trim() || !form.position.trim()) { error.value = '请填写公司和岗位名称'; return }
  if (!filled.value) { error.value = '请至少填写一份招聘广告、HR 沟通或录用通知'; return }
  if (confirmWarning.value && !window.confirm('更改原文会清除旧确认记录并撤回待处理的申请。继续保存吗？')) return
  busy.value = true
  try {
    const result = await api<Report>(id ? '/offers/' + id : '/offers', id ? 'PUT' : 'POST', form)
    saved.value = true
    void syncSignals().catch(() => {})
    await router.replace('/offers/' + result.offer.id)
    notify(id ? '已保存，核对结果已更新' : '已生成核对报告')
  } catch (e) { error.value = problem(e) }
  finally { busy.value = false }
}
</script>
<template>
  <div v-if="loading" class="loading">正在读取材料</div>
  <section v-else-if="loadError" class="panel empty"><p>{{ loadError }}</p><RouterLink class="btn" to="/offers">返回我的核对</RouterLink></section>
  <div v-else class="editor">
    <RouterLink class="back" :to="back"><ChevronLeft />{{ id ? '返回核对报告' : '返回我的核对' }}</RouterLink>
    <h1>{{ id ? '编辑材料' : '新建核对' }}</h1>
    <form class="panel editor-form" @submit.prevent="save">
      <div class="metadata">
        <label class="field"><span>公司名称<span class="required">*</span></span>
          <span class="input-wrap"><Building2 /><input v-model="form.company" placeholder="公司名称或代称" maxlength="80" required /></span>
        </label>
        <label class="field"><span>岗位名称<span class="required">*</span></span>
          <span class="input-wrap"><BriefcaseBusiness /><input v-model="form.position" placeholder="请输入岗位名称" maxlength="80" required /></span>
        </label>
        <label class="field"><span>城市</span>
          <span class="input-wrap"><MapPin /><input v-model="form.city" placeholder="可选" maxlength="40" /></span>
        </label>
      </div>
      <div class="source-tabs tabs">
        <button v-for="s in sources" :key="s.key" type="button" :disabled="!!progress" :class="{active:active === s.key}"
          :aria-pressed="active === s.key" @click="active = s.key; error = ''">
          {{ s.name }}<Check v-if="form[s.key].trim()" aria-label="已填写" />
        </button>
        <span class="muted small">已填 {{ filled }} / 3 份</span>
      </div>
      <div class="paper-input" @dragover.prevent @drop.prevent="importFile($event.dataTransfer?.files[0])">
        <textarea :key="active" v-model="form[active]" :aria-label="label + '原文'" :placeholder="hints[active]" :disabled="busy"
          rows="9" maxlength="10000" spellcheck="false" @paste="paste"></textarea>
        <span class="char-count">{{ form[active].length.toLocaleString() }} / 10,000</span>
      </div>
      <div v-if="progress" class="progress-msg" role="status"><FileInput />{{ progress }}<button type="button" class="text-btn" @click="stopReading"><X />取消</button></div>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <p v-if="confirmWarning" class="note-warning">原文变更后将清除旧确认记录，并撤回尚未处理的复核申请。</p>
      <div class="editor-actions">
        <input ref="filePicker" type="file" hidden accept=".pdf,.txt,.png,.jpg,.jpeg,.webp" aria-label="选择材料文件" @change="picked" />
        <button type="button" class="btn" :disabled="busy || !!progress" @click="filePicker?.click()"><Paperclip />导入文件</button>
        <button type="button" class="btn" :disabled="busy || !!progress" @click="mask"><ShieldCheck />隐私遮盖</button>
        <button type="submit" class="btn primary" :disabled="busy || !!progress"><Sparkles />{{ busy ? '正在核对…' : id ? '保存并重新核对' : '生成核对报告' }}</button>
      </div>
    </form>
    <div class="editor-hint">
      <p>支持粘贴或拖入截图、PDF 和 TXT，单个文件不超过 12 MB，PDF 最多 12 页。只提交编辑后的文字，请先核实识别结果并移除隐私。</p>
      <p v-if="config.demo && account?.login.startsWith('demo-')">当前使用共享演示账号，请只输入虚构材料。</p>
    </div>
    <Sheet v-if="preview" :title="(preview === 'read' ? '导入预览' : '隐私遮盖') + ' · ' + label" wide @close="closePreview">
      <div class="reading">
        <p class="small muted">{{ fileMessage }}</p>
        <label class="field">确认材料内容<textarea v-model="draft" rows="9" aria-label="预览文字"></textarea></label>
        <p v-if="draft.length > 10000" class="error">请精简至 10,000 字符以内，当前 {{ draft.length }} 字符。</p>
        <p v-if="error" class="error">{{ error }}</p>
        <p v-if="preview === 'read' && form[active].trim()" class="muted small">当前材料已有内容。选择追加或用预览文字替换原文。</p>
      </div>
      <template #actions>
        <button v-if="preview === 'read' && form[active].trim()" type="button" class="btn" :disabled="draft.length > 10000 || !draft.trim()" @click="insert(false)">替换原文</button>
        <button v-else type="button" class="btn" @click="closePreview"><ArrowLeft />返回</button>
        <button type="button" class="btn primary" :disabled="draft.length > 10000 || !draft.trim()" @click="insert(preview === 'read')">
          {{ preview === 'redact' ? '应用遮盖' : form[active].trim() ? '追加到末尾' : '写入材料' }}
        </button>
      </template>
    </Sheet>
  </div>
</template>
