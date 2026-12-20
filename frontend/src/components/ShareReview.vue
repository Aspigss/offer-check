<script setup lang="ts">
import { computed, ref } from 'vue'
import { Send, ShieldCheck } from '@lucide/vue'
import Sheet from './Sheet.vue'
import { sources, type Report } from '../types'
import { api, problem } from '../api'
import { redact } from '../format'

const props = defineProps<{ report: Report; itemKey: string }>()
const emit = defineEmits<{ close: []; sent: [] }>()
const key = ref(props.itemKey)
const pending = ref(false)
const error = ref('')
const data = computed(() => props.report.items.find(i => i.key === key.value))
function clean(text: string) {
  let output = redact(text)
  const { company, position } = props.report.offer
  if (company.length >= 2) output = output.split(company).join('[公司]')
  if (position.length >= 2) output = output.split(position).join('[岗位]')
  return output
}
function template() {
  if (!data.value) return ''
  return clean(data.value.evidence.map((e,i) => e.quote ? sources[i].name + '：' + e.quote : '').filter(Boolean).join('\n'))
}
const excerpt = ref(template())
const question = ref(data.value ? '关于' + data.value.label + '，这几处表述需要怎么核实？' : '')
function change(event: Event) {
  const node = event.target as HTMLSelectElement
  if (excerpt.value !== template() && !window.confirm('切换核对项会替换已编辑的分享片段，确定切换吗？')) {
    node.value = key.value
    return
  }
  key.value = node.value
  excerpt.value = template()
  question.value = '关于' + (data.value?.label || '本次求职') + '，这几处表述需要怎么核实？'
}
async function submit() {
  if (!excerpt.value.trim() || !question.value.trim()) { error.value = '请填写分享片段和复核问题'; return }
  if (pending.value) return
  pending.value = true
  error.value = ''
  try {
    const filtered = clean(excerpt.value), ask = clean(question.value)
    if (filtered !== excerpt.value || ask !== question.value) {
      excerpt.value = filtered
      question.value = ask
      error.value = '已遮盖检测到的个人或岗位信息，请检查后再次提交'
      return
    }
    await api('/reviews', 'POST', { offerId:props.report.offer.id, version:props.report.offer.version,
      excerpt:filtered, question:ask })
    emit('sent')
  } catch (e) { error.value = problem(e) }
  finally { pending.value = false }
}
</script>
<template>
  <Sheet title="申请老师复核" wide @close="!pending && emit('close')">
    <div class="reading share-fields">
      <p class="notice"><ShieldCheck /> 老师只能看到下方的分享片段和问题。请再次检查并删去姓名、地址等隐私。申请可在复核消息中撤回。</p>
      <label v-if="report.items.length" class="field">选择核对项
        <select :value="key" @change="change"><option v-for="item in report.items" :key="item.key" :value="item.key">{{ item.label }}</option></select>
      </label>
      <label class="field">分享片段
        <textarea v-model="excerpt" rows="5" maxlength="3000" placeholder="仅填写希望老师看到的原句"></textarea>
      </label>
      <label class="field">复核问题
        <textarea v-model="question" rows="3" maxlength="600" placeholder="想让老师帮你核实什么？"></textarea>
      </label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
    </div>
    <template #actions>
      <button type="button" class="btn" :disabled="pending" @click="emit('close')">取消</button>
      <button type="button" class="btn primary" :disabled="pending" @click="submit"><Send />{{ pending ? '提交中…' : '确认提交' }}</button>
    </template>
  </Sheet>
</template>
