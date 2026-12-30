<template>
  <div class="po-ranks">
    <button v-for="(r, i) in rows" :key="r.name" class="po-rank" @click="emit('pick', r.name)">
      <span>{{ r.name }}</span>
      <span>{{ r.suffix || fmt(r.n) + ' 笔' }}</span>
      <span class="po-track">
        <i :style="{ width: (100 * r.n) / max + '%', background: colors[i % colors.length] }"></i>
      </span>
    </button>
    <div v-if="!rows.length" class="po-blank">所选范围暂无数据</div>
  </div>
</template>
<script setup lang="ts">
import { computed } from 'vue'
import { fmt } from './report'
const props = defineProps<{ rows: { name: string; n: number; suffix?: string }[] }>()
const emit = defineEmits<{ pick: [name: string] }>()
const max = computed(() => Math.max(1, ...props.rows.map((r) => r.n)))
const colors = ['var(--po-accent)', 'var(--po-teal)', 'var(--po-violet)', 'var(--po-warn)']
</script>
