<template>
  <section v-if="offer" class="offer">
    <div v-for="row in offer.items" :key="row.lineId" class="offer-row">
      <div>{{ row.title }}</div>
      <span
      >{{ row.quantity.toLocaleString() }} {{ row.unit === 'carton' ? '箱' : '件' }} ×
        {{ row.unitPrice }}</span
      >
      <strong>{{ row.amount }}</strong>
    </div>
    <div class="sum"
    ><span>项目小计</span><b>{{ currency }} {{ offer.subtotal }}</b></div
    >
  </section>
</template>
<script setup lang="ts">
import type { Offer } from '@/api/crm/clue/websiteCase'
defineProps<{ offer?: Offer; currency?: string }>()
</script>
<style scoped>
.offer {
  margin-block: 12px;
  border-radius: 8px;
  border: 1px solid var(--el-border-color-lighter);
  overflow: hidden;
  font-variant-numeric: tabular-nums;
}
.offer-row,
.sum {
  display: grid;
  grid-template-columns: 1fr auto;
  gap: 5px 8px;
  padding: 10px 12px;
}
.offer-row + .offer-row {
  border-top: 1px solid var(--el-border-color-lighter);
}
.offer-row div {
  grid-column: 1 / -1;
  font-size: 13px;
  overflow-wrap: anywhere;
}
.offer-row span {
  color: var(--el-text-color-secondary);
}
.sum {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}
</style>
