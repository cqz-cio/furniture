<template>
  <div class="po-mini">
    <img
      v-if="!unavailable && imageUrl(item.image)"
      class="po-photo"
      :src="imageUrl(item.image)"
      alt=""
      @error="unavailable = true"
    />
    <span v-else class="po-symbol"><OpsIcon name="box" /></span>
    <div>
      <b>{{ item.nameZh }}</b>
      <small>{{ showMaterial ? item.materialZh : item.sku || '货号待补录' }}</small>
    </div>
  </div>
</template>
<script setup lang="ts">
import { inject, ref } from 'vue'
import type { Item } from '@/api/erp/packaging'
import OpsIcon from './OpsIcon.vue'
const imageUrl = inject<(key: string) => string>('packagingImages', () => '')
defineProps<{ item: Item; showMaterial?: boolean }>()
const unavailable = ref(false)
</script>
