<template>
  <svg
    :width="size || 16"
    :height="size || 16"
    aria-hidden="true"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.7"
    stroke-linecap="round"
    stroke-linejoin="round"
  >
    <path :d="icons[name]" />
  </svg>
</template>
<script setup lang="ts">
import { icons } from './icons'
defineProps<{ name: string; size?: number }>()
</script>
