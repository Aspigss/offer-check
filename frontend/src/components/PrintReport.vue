<script setup lang="ts">
import { dateText } from '../format'
import { labels, sources, type Report } from '../types'
defineProps<{ report: Report }>()
</script>
<template>
  <section class="print-report">
    <h1>职镜 · 求职承诺核对报告</h1>
    <h2>{{ report.offer.position }} · {{ report.offer.company }} {{ report.offer.city }}</h2>
    <p>第 {{ report.offer.version }} 版 · {{ dateText(report.offer.updatedAt, true) }} 更新</p>
    <p class="muted">仅供求职沟通参考。请结合合同和完整原文核实，分享前请移除个人信息。</p>
    <article v-for="item in report.items" :key="item.key">
      <h3>{{ item.label }} · {{ labels[item.status] }}</h3>
      <p><strong>{{ item.summary }}</strong></p>
      <template v-for="(e, i) in item.evidence" :key="i">
        <p v-if="e.quote">{{ sources[i].name }} · {{ e.quote }}</p>
      </template>
      <p v-if="item.status !== 'SAME'">建议追问 · {{ item.question }}</p>
      <template v-for="note in report.confirmations" :key="note.key">
        <p v-if="note.key === item.key">确认记录 · {{ note.note }}</p>
      </template>
    </article>
    <p v-if="!report.items.length">未找到可核对的明确表述，请补充原文并人工确认。</p>
  </section>
</template>
