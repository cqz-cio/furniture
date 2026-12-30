<template>
  <div id="packaging-operations">
    <div class="po-app">
      <div class="po-frame">
        <nav class="po-sidebar" aria-label="餐饮包装站">
          <div class="po-logo">
            <OpsIcon name="box" :size="21" />
            Vanzhome ERP
          </div>
          <div class="po-sidecaption">餐饮包装站</div>
          <button
            v-for="opt in menu"
            :key="opt[0]"
            :aria-current="area === opt[0] ? 'page' : undefined"
            @click="go(opt[0])"
          >
            <OpsIcon :name="opt[2]" />
            {{ opt[1] }}
          </button>
          <div class="po-end">
            <OpsIcon name="shield" />
            {{ localLab ? '本机测试' : '包装业务' }}
          </div>
        </nav>
        <div class="po-flow">
          <div class="po-bar">
            <div class="po-flex">
              <span class="po-sub">客户管理</span>
              <OpsIcon name="caret" :size="12" />
              <span class="po-sub">餐饮包装</span>
              <OpsIcon name="caret" :size="12" />
              <b>{{ title }}</b>
            </div>
            <div class="po-flex">
              <button v-if="mayReport" class="po-link" @click="router.push('/crm/clue')">
                <OpsIcon name="left" :size="14" />
                询盘中心
              </button>
              <ChoiceBar
                v-if="analytics"
                label="统计周期"
                :value="period"
                :options="periods"
                @choose="setPeriod"
              />
              <button :disabled="busy" @click="load()">{{ busy ? '更新中…' : '刷新' }}</button>
            </div>
          </div>
          <main class="po-content" :aria-busy="busy">
            <div class="po-heading">
              <div>
                <h1>{{ area === 'home' ? '包装站运营' : title }}</h1>
                <small>
                  {{ analytics && report ? range + ' · UTC' : '中英文站共用' }}{{ localLab ? ' · 本机测试数据' : '' }}
                </small>
              </div>
              <ChoiceBar
                v-if="analytics"
                label="站点"
                :value="locale"
                :options="langs"
                @choose="setLocale"
              />
            </div>
            <div v-if="error" role="alert" class="po-hint po-error">
              <OpsIcon name="info" />
              {{ error }}
              <button class="po-link" @click="load()">重新加载</button>
            </div>
            <template v-else-if="catalog && review && (!analytics || report)">
              <div v-if="analytics && missing" class="po-hint" role="status">
                <OpsIcon name="info" />
                {{ missing }}访问和邮件数据暂不可用。询盘和成交仍按 ERP 实际记录统计。
              </div>
              <CatalogDesk
                v-if="area === 'catalog'"
                :items="items"
                :pairs="catalog.catalog.pairs"
                :review="review"
                :filter="filter"
                :revision="catalog.catalog.revision"
                :readers="catalog.readers"
                :day="day"
                @reload="reload"
                @files="openFiles"
              />
              <section v-else-if="area === 'media'" class="po-section">
                <MediaLibrary :key="loaded" :state="catalog" />
              </section>
              <LinkDesk v-else-if="area === 'links'" :refresh="loaded" :revision="catalog.catalog.revision" />
              <IssuesDesk v-else-if="area === 'issues'" :refresh="loaded" />
              <InboxDesk v-else-if="area === 'inbox'" :refresh="loaded" />
              <FilesDesk
                v-else-if="area === 'files'"
                :items="items"
                :files="review.files"
                :follow-ups="review.followUps"
                :day="day"
                :publication="review.publicationEnabled"
                :published-ids="catalog.publishedIds"
                :filter="filter"
                :initial-id="target"
                @reload="reload"
              />
              <ReportDesk
                v-else-if="report"
                :area="area"
                :filter="filter"
                :days="Number(period)"
                :locale="locale"
                :report="report"
                :items="items"
                :review="review"
                :sites="sites"
                :complete="!missing"
                @go="go"
                @reload="reload"
              />
            </template>
            <div v-else role="status" class="po-section po-blank">正在读取经营数据…</div>
          </main>
        </div>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
import { previewImage } from '../packaging/previewOrigin'
import { computed, onMounted, provide, ref, shallowRef } from 'vue'
import { checkPermi } from '@/utils/permission'
import { useRouter } from 'vue-router'
import { getCatalog, type CatalogState } from '@/api/erp/packaging'
import { overview, reviews, type Report, type ReviewState } from '@/api/erp/packaging/operations'
import OpsIcon from './OpsIcon.vue'
import ChoiceBar from './ChoiceBar.vue'
import CatalogDesk from './CatalogDesk.vue'
import MediaLibrary from '../packaging/MediaLibrary.vue'
import LinkDesk from './LinkDesk.vue'
import IssuesDesk from './IssuesDesk.vue'
import InboxDesk from './InboxDesk.vue'
import FilesDesk from './FilesDesk.vue'
import ReportDesk from './ReportDesk.vue'
import { shortDate, siteName } from './report'
import './operations.css'
defineOptions({ name: 'CrmPackagingOps' })
const router = useRouter()
const localLab = import.meta.env.VITE_PACKAGING_LAB === 'true'
const mayReport = checkPermi(['crm:clue:query']) && checkPermi(['crm:inquiry:assign'])
const menu = [
  ['home', '经营分析', 'chart'],
  ['catalog', '包装商品库', 'box'],
  ...((!localLab || import.meta.env.VITE_PACKAGING_PUBLICATION === 'true')
    ? [
        ['media', '商品素材库', 'image'],
        ['links', '链接检查', 'check'],
        ['issues', '运营待办', 'timer'],
        ...(mayReport ? [['inbox', '邮件核对', 'mail']] : [])
      ]
    : []),
  ['files', '资料中心', 'docs'],
  ['sales', '询盘汇总', 'people']
].filter(([key]) => mayReport || (key !== 'home' && key !== 'sales'))
const periods = [
  ['1', '今天'],
  ['7', '近 7 天'],
  ['30', '近 30 天']
]
const langs = [
  ['all', '全部'],
  ['zh-CN', '中文站'],
  ['en', '英文站']
]
const area = ref(mayReport ? 'home' : 'catalog')
const filter = ref('all')
const target = ref(0)
const locale = ref('all')
const period = ref('7')
const busy = ref(false)
const error = ref('')
const title = computed(() => menu.find((m) => m[0] === area.value)?.[1])
const analytics = computed(() => ['home', 'sales'].includes(area.value))
const catalog = shallowRef<CatalogState>()
const report = shallowRef<Report>()
const review = shallowRef<ReviewState>()
const day = computed(() => report.value?.end || new Date().toISOString().slice(0, 10))
provide('packagingImages', (key: string) =>
  catalog.value?.publicationEnabled
    ? catalog.value.imagePreviews[key] || ''
    : previewImage(key)
)
const items = computed(() => catalog.value?.catalog.items || [])
const included = computed(() =>
  ['zh-CN', 'en'].filter((l) => locale.value === 'all' || locale.value === l)
)
const sites = computed(() =>
  (report.value?.sites || []).filter((s) => included.value.includes(s.locale) && !s.offline)
)
const missing = computed(() =>
  included.value
    .filter((l) => !sites.value.some((s) => s.locale === l))
    .map(siteName)
    .join('、')
)
const range = computed(
  () =>
    report.value &&
    (period.value === '1'
      ? report.value.end
      : shortDate(report.value.start) + ' – ' + shortDate(report.value.end))
)
function go(key: string, by = 'all', id = 0) {
  area.value = key
  filter.value = by
  target.value = id
  document.getElementById('packaging-operations')?.scrollTo(0, 0)
}
function openFiles(id: number) {
  go('files', 'all', id)
}
function setLocale(value: string) {
  locale.value = value
}
function setPeriod(value: string) {
  if (period.value !== value) load(value)
}
const loaded = ref(0)
let sequence = 0
async function load(next = period.value) {
  const current = ++sequence
  busy.value = true
  error.value = ''
  try {
    const [stats, products, state] = await Promise.all([
      mayReport ? overview(Number(next)) : undefined,
      getCatalog(),
      reviews()
    ])
    if (current !== sequence) return
    period.value = next
    catalog.value = products
    report.value = stats
    review.value = state
    loaded.value++
  } catch {
    if (current === sequence) error.value = '未能读取运营数据，请检查当前账号权限或 ERP 服务。'
  } finally {
    if (current === sequence) busy.value = false
  }
}
function reload() {
  load()
}
onMounted(reload)
</script>
