<template>
  <div :class="tabs ? 'po-tabrow' : 'po-tabs'" role="group" :aria-label="label">
    <button
      v-for="opt in options"
      :key="opt[0]"
      type="button"
      :aria-pressed="value === opt[0]"
      @click="emit('choose', opt[0])"
    >
      {{ opt[1] }}
    </button>
  </div>
</template>
<script setup lang="ts">
defineProps<{ label: string; value: string; options: string[][]; tabs?: boolean }>()
const emit = defineEmits<{ choose: [key: string] }>()
</script>
