<template>
  <section class="po-section">
    <div class="po-line">
      <div class="po-flex">
        <button v-if="!root" class="po-link" @click="emit('back')">
          <OpsIcon name="left" />
          返回
        </button>
        <h2>{{ title }}</h2>
        <span class="po-chip blue">{{ items.length }} 笔</span>
      </div>
      <input
        v-model.trim="query"
        type="search"
        aria-label="按询盘编号查找"
        placeholder="查找询盘编号"
      />
    </div>
    <template v-if="touches?.length">
      <details class="po-note" :open="touches.length <= 3">
        <summary>首次来源与落地页 · {{ touches.length }} 组</summary>
        <div v-for="(x, i) in touches" :key="i" class="po-strip">
          <span>来源 {{ x.source || title }}</span>
          <span>媒介 {{ x.medium || '—' }}</span>
          <span>推广活动 {{ x.campaign || '—' }}</span>
          <span>落地页 {{ x.landing || '未记录' }}</span>
        </div>
      </details>
    </template>
    <div class="po-strip">
      <span>已报价 {{ total.q }} 笔</span>
      <span>成交 {{ total.w }} 笔</span>
      <span>成交额 {{ total.amount }}</span>
      <span class="po-sub">共 {{ total.published }} 次报价发布，含修订版</span>
    </div>
    <table v-if="results.length" class="po-table">
      <thead>
        <tr>
          <th>询盘编号</th>
          <th>类型</th>
          <th>负责人</th>
          <th>进度</th>
          <th>成交额</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="x in results.slice(page * 5, page * 5 + 5)" :key="x.id">
          <td>
            <div>
              <b>{{ x.reference }}</b>
              <small>{{ siteName(x.locale) }} · {{ humanTime(x.received) }}</small>
            </div>
          </td>
          <td data-name="类型">{{ labels[x.purpose] || x.purpose }}</td>
          <td data-name="负责人">{{ owner(x) }}</td>
          <td data-name="进度">
            <span :class="['po-chip', statusClass(progress(x))]">{{ progress(x) }}</span>
          </td>
          <td data-name="成交额">{{ money([x]) }}</td>
          <td><button class="po-link" @click="selected = x">详情</button></td>
        </tr>
      </tbody>
    </table>
    <div v-else class="po-blank">没有匹配的询盘</div>
    <Pages :total="results.length" :page="page" @change="page = $event" />
  </section>
  <section v-if="selected" ref="box" class="po-section po-stack" tabindex="-1">
    <div class="po-line">
      <h2>{{ selected.reference }}</h2>
      <div class="po-flex">
        <button @click="selected = undefined">收起详情</button>
        <button
          class="po-primary"
          @click="router.push({ name: 'CrmClueDetail', params: { id: selected.id } })"
        >
          在询盘中心处理
          <OpsIcon name="right" />
        </button>
      </div>
    </div>
    <div class="po-columns">
      <dl class="po-property">
        <dt>提交时间</dt>
        <dd>{{ humanTime(selected.received) }} UTC · {{ siteName(selected.locale) }}</dd>
        <dt>负责人</dt>
        <dd>{{ owner(selected) }}</dd>
        <dt>当前进度</dt>
        <dd>{{ progress(selected) }}</dd>
        <dt>首次回复</dt>
        <dd>{{ summarize([selected]).first }}</dd>
        <dt>报价发布</dt>
        <dd>{{ selected.publications }} 次</dd>
        <dt>成交额</dt>
        <dd>{{ money([selected]) }}</dd>
      </dl>
      <div class="po-stack">
        <h3>关联商品</h3>
        <ItemCell v-for="p in included" :key="p.id" :item="p" />
        <small v-if="!included.length">本笔询盘没有可关联的目录商品。</small>
      </div>
    </div>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import type { Inquiry, Attribution } from '@/api/erp/packaging/operations'
import type { Item } from '@/api/erp/packaging'
import {
  labels,
  owner,
  humanTime,
  siteName,
  progress,
  statusClass,
  money,
  summarize
} from './report'
import Pages from './Pages.vue'
import ItemCell from './ItemCell.vue'
import OpsIcon from './OpsIcon.vue'
const props = defineProps<{
  title: string
  items: Inquiry[]
  goods: Item[]
  touches?: Attribution[]
  root?: boolean
}>()
const emit = defineEmits<{ back: [] }>()
const router = useRouter()
const query = ref('')
const page = ref(0)
const selected = ref<Inquiry>()
const box = ref<HTMLElement>()
const results = computed(() =>
  props.items.filter((x) => x.reference.toLowerCase().includes(query.value.toLowerCase()))
)
const included = computed(() => props.goods.filter((x) => selected.value?.items.includes(x.key)))
const total = computed(() => summarize(results.value))
watch(results, () => {
  page.value = 0
  selected.value = undefined
})
watch(page, () => {
  selected.value = undefined
})
watch(
  selected,
  (item) => {
    if (item) {
      box.value?.focus({ preventScroll: true })
      box.value?.scrollIntoView({ block: 'nearest' })
    }
  },
  { flush: 'post' }
)
</script>
