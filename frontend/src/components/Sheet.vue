<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { X } from '@lucide/vue'

defineProps<{ title: string; wide?: boolean }>()
const emit = defineEmits<{ close: [] }>()
const dialog = ref<HTMLDialogElement>()
onMounted(() => { dialog.value?.showModal() })
onBeforeUnmount(() => { dialog.value?.close() })
function outside(e: MouseEvent) {
  if (e.target !== dialog.value || !dialog.value) return
  const box = dialog.value.getBoundingClientRect()
  if (e.clientX < box.left || e.clientX > box.right || e.clientY < box.top || e.clientY > box.bottom) emit('close')
}
</script>
<template>
  <Teleport to="body">
    <dialog ref="dialog" class="sheet" :class="{ wide }" :aria-label="title"
      @cancel.prevent="emit('close')" @click="outside">
      <header class="sheet-title"><h2>{{ title }}</h2>
        <button type="button" class="icon-btn" aria-label="关闭" @click="emit('close')"><X /></button>
      </header>
      <div class="sheet-body"><slot /></div>
      <footer v-if="$slots.actions" class="sheet-actions"><slot name="actions" /></footer>
    </dialog>
  </Teleport>
</template>
