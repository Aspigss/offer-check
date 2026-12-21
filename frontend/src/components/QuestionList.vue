<script setup lang="ts">
import { computed, ref } from 'vue'
import { Check, Copy } from '@lucide/vue'
import { copyText } from '../format'
import type { Item } from '../types'
import Sheet from './Sheet.vue'

const props = defineProps<{ items: Item[] }>()
const emit = defineEmits<{ close: [] }>()
// Freeze the current list while the student edits it, even if a new review arrives.
const items = props.items.slice()
const chosen = ref(items.map(item => item.key))
const preview = ref<HTMLTextAreaElement>()
const copied = ref('')
const error = ref('')

const template = computed(() => {
  const questions = items.filter(item => chosen.value.includes(item.key)).map((item,index) => {
    const question = item.question
      .replace('您好，想确认一下' + item.label + '。', '')
      .replace(/^您好，(?:想进一步确认，)?/, '')
      .replace('能否写入录用文件？', '')
    return (index + 1) + '. ' + item.label + ' · ' + question
  })
  if (!questions.length) return ''
  return ['您好，想在入职前和您核对以下事项。', ...questions, '方便的话，烦请在录用文件或书面回复里确认。谢谢！'].join('\n\n')
})
const draft = ref(template.value)

function toggle(key: string) {
  if (draft.value !== template.value && !window.confirm('重新选择会替换已编辑的内容，继续吗？')) return
  chosen.value = chosen.value.includes(key)
    ? chosen.value.filter(k => k !== key) : [...chosen.value, key]
  draft.value = template.value
  error.value = ''
  copied.value = ''
}
async function copy() {
  const text = draft.value.trim()
  if (!text) return
  if (await copyText(text)) {
    copied.value = text
    error.value = ''
  } else {
    preview.value?.select()
    error.value = '浏览器未允许自动复制，请手动复制选中的文字。'
  }
}
function close() {
  if (draft.value.trim() !== copied.value && draft.value !== template.value &&
      !window.confirm('修改后的消息尚未复制，确定关闭吗？')) return
  emit('close')
}
</script>
<template>
  <Sheet title="整理追问清单" wide @close="close">
    <div class="reading">
      <p class="muted small">从待确认项中选择要问 HR 的内容。可直接修改下方文字，系统不会代发消息。</p>
      <div class="question-options" role="group" aria-label="选择待确认项">
        <button v-for="item in items" :key="item.key" type="button"
          :aria-pressed="chosen.includes(item.key)" @click="toggle(item.key)">
          <Check v-if="chosen.includes(item.key)" />{{ item.label }}
        </button>
      </div>
      <label class="field">给 HR 的消息
        <textarea ref="preview" v-model="draft" rows="10" :disabled="!chosen.length"
          placeholder="请先选择至少一项" @input="error = ''"></textarea>
      </label>
      <p v-if="error" role="alert" class="error">{{ error }}</p>
    </div>
    <template #actions>
      <button type="button" class="btn" @click="close">关闭清单</button>
      <button type="button" class="btn primary" :disabled="!draft.trim()" aria-live="polite" @click="copy">
        <template v-if="copied && draft.trim() === copied"><Check />已复制</template>
        <template v-else><Copy />复制消息</template>
      </button>
    </template>
  </Sheet>
</template>
<style scoped>
.question-options { display:flex; gap:9px; flex-wrap:wrap }
.question-options button { display:inline-flex; align-items:center; gap:5px; min-height:40px; border:1px solid var(--stroke); border-radius:9px; padding:6px 13px; color:var(--muted); font-weight:550; font-size:15px }
.question-options button[aria-pressed="true"] { background:#edf4ff; border-color:#a9c5ff; color:var(--blue-dark) }
.question-options svg { width:16px }
textarea { max-height:42dvh; line-height:1.65 }
</style>
