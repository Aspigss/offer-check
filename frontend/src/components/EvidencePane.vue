<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Check, ChevronDown, Copy, FileText, Megaphone, MessageCircleMore, MessageSquareMore, NotebookPen, RotateCcw } from '@lucide/vue'
import { labels, sources, type Confirmation, type Item } from '../types'
import { copyText, dateText } from '../format'
const props = defineProps<{ item: Item; confirmation?: Confirmation; mobile?: boolean }>()
const emit = defineEmits<{ record: []; reopen: [] }>()
const copied = ref(false)
const failed = ref(false)
const icons = [Megaphone, MessageSquareMore, FileText]
const entries = computed(() => props.item.evidence.map((e,i) => {
  const n = e.quote.indexOf(e.highlight)
  return { ...e, index:i, name:sources[i].name, icon:icons[i], start:e.quote.slice(0,n),
    end:e.quote.slice(n + e.highlight.length), direct:e.value !== '未明确' }
}).filter(e => e.quote))
const visible = computed(() => entries.value.filter(e => e.direct || props.item.status !== 'DIFF'))
const extra = computed(() => entries.value.filter(e => !e.direct && props.item.status === 'DIFF'))
watch(() => props.item.key, () => { copied.value = false; failed.value = false })
async function copy() {
  copied.value = await copyText(props.item.question)
  failed.value = !copied.value
  window.setTimeout(() => { copied.value = false }, 2600)
}
</script>
<template>
  <div class="evidence">
    <div class="evidence-head">
      <h2 v-if="!mobile">{{ item.label }}</h2>
      <span class="pill" :class="item.status">{{ item.status === 'SAME' && item.key === 'fee' ? '免收表述' : labels[item.status] }}</span>
    </div>
    <h3>{{ item.summary }}</h3>
    <div class="citations">
      <div v-for="e in visible" :key="e.index" class="citation">
        <component :is="e.icon" />
        <div><h4>{{ e.name }}</h4><p>“{{ e.start }}<mark>{{ e.highlight }}</mark>{{ e.end }}”</p></div>
      </div>
      <details v-for="e in extra" :key="e.index" class="extra-citation">
        <summary>{{ e.name }}未明确固定底薪，查看原文<ChevronDown /></summary>
        <p>“{{ e.quote }}”</p>
      </details>
    </div>
    <div class="follow-up">
      <div class="question-title"><h3><MessageCircleMore />建议追问</h3>
        <button class="text-btn" type="button" @click="copy"><Check v-if="copied" /><Copy v-else />{{ copied ? '已复制' : '复制' }}</button>
      </div>
      <p>{{ item.question }}</p>
      <p v-if="failed" role="status" class="error">浏览器未允许复制，请手动选择上方文字。</p>
    </div>
    <section v-if="confirmation" class="confirmation-card">
      <h4><Check />已记录 · {{ dateText(confirmation.updatedAt) }}</h4>
      <p>{{ confirmation.note }}</p>
      <div class="row">
        <button type="button" class="link-btn" @click="emit('record')">修改记录</button>
        <button type="button" class="text-btn" @click="emit('reopen')"><RotateCcw />重新待确认</button>
      </div>
    </section>
    <button v-else-if="item.status !== 'SAME'" class="btn full record-btn" :class="mobile ? 'primary' : 'subtle'" type="button" @click="emit('record')">
      <NotebookPen />记录确认结果
    </button>
  </div>
</template>
