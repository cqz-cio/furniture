<template>
  <section class="po-section">
    <div class="po-line">
      <h2>{{ days === 1 ? '今日统计' : days === 7 ? '七日趋势' : '近 30 天趋势' }}</h2>
      <ChoiceBar
        label="趋势指标"
        :value="metric"
        :options="[
          ['pv', '浏览量'],
          ['inq', '询盘数']
        ]"
        @choose="metric = $event"
      />
    </div>
    <figure class="po-chart" ref="chart">
      <svg :viewBox="'0 0 ' + width + ' 185'" role="img" :aria-label="summary">
        <defs>
          <linearGradient id="po-area" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stop-color="var(--po-accent)" stop-opacity=".16" />
            <stop offset="100%" stop-color="var(--po-accent)" stop-opacity=".012" />
          </linearGradient>
        </defs>
        <g v-for="n in 4" :key="n">
          <line
            x1="38"
            :x2="width - 20"
            :y1="16 + (n - 1) * 43"
            :y2="16 + (n - 1) * 43"
            stroke="var(--po-line)"
            stroke-dasharray="3 4"
          />
          <text x="26" :y="20 + (n - 1) * 43" text-anchor="end" class="po-axis">
            {{ fmt((4 - n) * step) }}
          </text>
        </g>
        <template v-if="data.length > 1">
          <path
            :d="'M' + data[0].x + ' 145 L' + path + ' L' + data[data.length - 1].x + ' 145 Z'"
            fill="url(#po-area)"
          />
          <path
            :d="'M' + path"
            stroke="var(--po-accent)"
            stroke-width="2.3"
            stroke-linejoin="round"
            fill="none"
          />
        </template>
        <g v-for="(p, i) in points" :key="p.day" class="po-point">
          <title>
            {{ p.day }} ·
            {{ p.v === null ? '未采集' : fmt(p.v) + (metric === 'pv' ? ' 次' : ' 笔') }}
          </title>
          <text v-if="p.label" :x="p.x" y="168" text-anchor="middle" class="po-axis">
            {{ shortDate(p.day) }}
          </text>
          <text v-if="p.v == null && p.label" :x="p.x" y="140" class="po-axis" text-anchor="middle">
            —
          </text>
          <template v-if="p.v !== null">
            <circle
              :cx="p.x"
              :cy="p.y"
              :r="days > 7 ? 2.7 : 4"
              fill="var(--po-surface)"
              stroke="var(--po-accent)"
              stroke-width="2"
            />
            <text
              :class="i === points.length - 1 ? '' : 'po-dotlabel'"
              :x="p.x"
              :y="p.y - 12"
              text-anchor="middle"
              fill="var(--po-accent)"
              font-size="12"
              font-weight="600"
            >
              {{ fmt(p.v) }}
            </text>
          </template>
          <rect :x="p.x - slot / 2" y="3" :width="slot" height="148" class="po-hot" />
        </g>
      </svg>
    </figure>
    <small v-if="metric === 'pv' && !complete">网站统计暂不可用，请稍后刷新。</small>
    <small v-else-if="metric === 'pv' && partial">
      从 {{ humanTime(since) }} UTC 开始采集，之前的日期以「—」显示。
    </small>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, onBeforeUnmount, onMounted } from 'vue'
import type { Reader, Inquiry } from '@/api/erp/packaging/operations'
import ChoiceBar from './ChoiceBar.vue'
import { fmt, stamp, shortDate, humanTime } from './report'
const props = defineProps<{
  days: number
  start: string
  sites: Reader[]
  list: Inquiry[]
  since: number
  complete: boolean
  partial: boolean
}>()
// No historical page views are inferred for the dates before collection began.
const metric = ref(props.partial || !props.complete ? 'inq' : 'pv')
const width = ref(450)
const chart = ref<HTMLElement>()
let observer: ResizeObserver
onMounted(() => {
  observer = new ResizeObserver((entries) => {
    width.value = Math.max(190, Math.floor(entries[0].contentRect.width))
  })
  if (chart.value) observer.observe(chart.value)
})
onBeforeUnmount(() => observer?.disconnect())
const series = computed(() => {
  const totals = new Map<string, number>()
  if (metric.value === 'pv') {
    for (const t of props.sites.flatMap((s) => s.trend))
      totals.set(t.day, (totals.get(t.day) || 0) + t.pv)
  } else {
    for (const row of props.list) {
      const d = stamp(row.received)
      totals.set(d, (totals.get(d) || 0) + 1)
    }
  }
  return Array.from({ length: props.days }, (_, i) => {
    const d = stamp(Date.parse(props.start) + i * 86400000)
    return {
      day: d,
      v:
        metric.value === 'pv' && (!props.complete || d < stamp(props.since))
          ? null
          : totals.get(d) || 0
    }
  })
})
const step = computed(() => {
  const raw = Math.max(1, ...series.value.map((p) => p.v || 0)) / 3
  const chunk = Math.pow(10, Math.max(0, Math.floor(Math.log10(raw))))
  return Math.max(1, Math.ceil(raw / chunk) * chunk)
})
const slot = computed(() => (props.days === 1 ? 45 : (width.value - 58) / (props.days - 1)))
const points = computed(() =>
  series.value.map((p, i) => {
    const span = Math.ceil(46 / slot.value)
    const label =
      props.days === 1 || i === props.days - 1 || (!(i % span) && props.days - 1 - i >= span)
    return {
      ...p,
      label,
      x: props.days === 1 ? width.value / 2 : 38 + i * slot.value,
      y: 145 - ((p.v || 0) / step.value) * 43
    }
  })
)
const data = computed(() => points.value.filter((p) => p.v !== null))
const path = computed(() => data.value.map((p) => p.x + ' ' + p.y).join(' L'))
const summary = computed(
  () =>
    (metric.value === 'pv' ? '浏览量' : '询盘数') +
    series.value.map((p) => shortDate(p.day) + ' ' + fmt(p.v)).join('，')
)
</script>
