<template>
  <section class="po-section">
    <h2>核对记录</h2>
    <p v-if="loading" class="po-blank">读取中…</p>
    <p v-else-if="problem" class="po-blank">
      记录暂不可用
      <button class="po-link" @click="load">重试</button>
    </p>
    <template v-else>
      <div v-for="(r, i) in rows" :key="i" class="po-task">
        <span class="po-tag">V{{ r.version }}</span>
        <div>
          <b>{{ actions[r.action] || r.action }}</b>
          <small>{{ r.stamp }} · 操作人 #{{ r.actor }}</small>
          <p v-if="r.note" class="po-note">{{ r.note }}</p>
        </div>
      </div>
      <div v-if="!rows.length" class="po-blank">暂无核对记录</div>
    </template>
  </section>
</template>
<script setup lang="ts">
import { ref, watch } from 'vue'
import { history, type ReviewEvent } from '@/api/erp/packaging/operations'
const props = defineProps<{ type: string; id: number; revision: number | string }>()
const rows = ref<ReviewEvent[]>([])
const actions: Record<string, string> = {
  submit: '提交审核',
  approve: '审核通过',
  return: '退回补充',
  publish: '发布',
  offline: '下架',
  invalidate: '自动下架',
  replaced: '被新版替换',
  replace: '被新版替换'
}
const problem = ref(false)
const loading = ref(false)
let seq = 0
async function load() {
  const req = ++seq
  problem.value = false
  loading.value = true
  try {
    const data = await history(props.type, props.id)
    if (req === seq) rows.value = data
  } catch {
    if (req === seq) problem.value = true
  } finally {
    if (req === seq) loading.value = false
  }
}
watch(() => [props.id, props.revision], load, { immediate: true })
</script>
