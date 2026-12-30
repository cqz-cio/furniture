<template>
  <div v-if="total > size" class="po-pager">
    <small>
      第 {{ page * size + 1 }}–{{ Math.min(total, (page + 1) * size) }} 条，共 {{ total }} 条
    </small>
    <div class="po-flex">
      <button :disabled="!page" @click="emit('change', page - 1)">
        <OpsIcon name="left" />
        上一页
      </button>
      <button :disabled="(page + 1) * size >= total" @click="emit('change', page + 1)">
        下一页
        <OpsIcon name="right" />
      </button>
    </div>
  </div>
</template>
<script setup lang="ts">
import OpsIcon from './OpsIcon.vue'
withDefaults(defineProps<{ total: number; page: number; size?: number }>(), { size: 5 })
const emit = defineEmits<{ change: [page: number] }>()
</script>
