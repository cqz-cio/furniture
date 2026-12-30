<template>
  <div>
    <ChoiceBar
      tabs
      :label="area === 'home' ? '经营分析' : '询盘汇总'"
      :options="tabs"
      :value="tab"
      @choose="choose"
    />
  </div>
  <template v-if="detail">
    <InquiryList
      :title="detail.label"
      :items="detail.rows"
      :touches="detail.touches"
      :goods="items"
      @back="closeDetail"
    />
  </template>
  <template v-else-if="tab === 'overview'">
    <div class="po-grid">
      <button v-for="k in cards" :key="k.name" class="po-section po-kpi" @click="k.click">
        <span class="po-spread">
          {{ k.name }}
          <span class="po-symbol" :class="k.tone"><OpsIcon :name="k.icon" /></span>
        </span>
        <strong>
          {{ k.val }}
          <em v-if="k.unit">{{ k.unit }}</em>
        </strong>
        <span class="po-sub">{{ k.note }}</span>
      </button>
    </div>
    <div class="po-columns">
      <Trend
        :days="days"
        :start="report.start"
        :sites="sites"
        :list="list"
        :since="since"
        :complete="complete"
        :partial="partial"
      />
      <section class="po-section">
        <div class="po-line">
          <h2>渠道询盘</h2>
          <button class="po-link" @click="choose('channel')">
            渠道明细
            <OpsIcon name="right" :size="12" />
          </button>
        </div>
        <Ranks :rows="ranks" @pick="channelDetail" />
        <p v-if="unknown" class="po-note">有 {{ unknown }} 笔询盘未记录来源，单独列示。</p>
      </section>
    </div>
  </template>
  <template v-else-if="tab === 'channel'">
    <section class="po-section">
      <div class="po-line">
        <h2>渠道转化</h2>
        <small>按首次访问归类</small>
      </div>
      <table class="po-table">
        <thead>
          <tr>
            <th>来源</th>
            <th>访客</th>
            <th>已接收询盘</th>
            <th>已首回</th>
            <th>已报价</th>
            <th>成交</th>
            <th>成交额</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="c in paginate(channels)" :key="c.name">
            <td>
              <b>{{ c.name }}</b>
            </td>
            <td data-name="访客">{{ fmt(c.uv) }}</td>
            <td data-name="已接收询盘">{{ c.linked }}</td>
            <td data-name="已首回">{{ c.replies }}</td>
            <td data-name="已报价">{{ c.q }}</td>
            <td data-name="成交">{{ c.w }}</td>
            <td data-name="成交额">{{ c.amount }}</td>
            <td><button class="po-link" @click="channelDetail(c.name)">明细</button></td>
          </tr>
        </tbody>
      </table>
      <div class="po-blank" v-if="!channels.length">当前范围暂无访问和询盘</div>
      <Pages :page="page" :total="channels.length" @change="page = $event" />
      <div class="po-strip">
        <b>合计</b>
        <span>已接收 {{ totals.linked }} 笔</span>
        <span v-if="totals.n > totals.linked">待同步 {{ totals.n - totals.linked }} 笔</span>
        <span>已首回 {{ totals.replies }} 笔</span>
        <span>已报价 {{ totals.q }} 笔</span>
        <span>成交 {{ totals.w }} 笔</span>
        <b>{{ totals.amount }}</b>
      </div>
      <p class="po-note">
        已接收按 ERP 关联成功的询盘去重。首次人工回复和已分享报价每笔各计一次。访客按站点和浏览器会话去重。{{
          partial ? '统计时段包含未采集的日期，暂不计算访客询盘率。' : '同一访客可能提交多笔询盘。'
        }}未记录的来源不归入直接访问。
      </p>
    </section>
    <div class="po-columns">
      <section class="po-section">
        <h2>渠道询盘</h2>
        <Ranks :rows="ranks" @pick="channelDetail" />
      </section>
      <section class="po-section">
        <h2>成交贡献</h2>
        <Ranks :rows="contributions" @pick="channelDetail" />
        <p v-if="contributions.length" class="po-note">按成交笔数排序，金额保留原币种。</p>
      </section>
    </div>
  </template>
  <template v-else-if="tab === 'todo'">
    <div class="po-columns">
      <section class="po-section">
        <div class="po-line">
          <h2>待处理事项</h2>
          <span class="po-chip blue">{{ tasks.length }} 类</span>
        </div>
        <div v-for="k in tasks" :key="k.name" class="po-task">
          <span class="po-symbol" :class="k.tone"><OpsIcon :name="k.icon" /></span>
          <div>
            <b>{{ k.name }} · {{ k.n }}</b>
            <small>{{ k.note }}</small>
          </div>
          <button @click="k.click">
            {{ k.cta }}
            <OpsIcon name="right" :size="13" />
          </button>
        </div>
        <div class="po-blank" v-if="!tasks.length">
          {{ complete ? '当前暂无待办' : '当前暂无已知待办，邮件状态待同步' }}
        </div>
      </section>
      <div class="po-stack">
        <section class="po-section">
          <div class="po-line">
            <h2>业务员跟进</h2>
            <button class="po-link" @click="emit('go', 'sales')">
              团队详情
              <OpsIcon name="right" :size="13" />
            </button>
          </div>
          <div v-for="t in team" :key="t.id" class="po-task">
            <span class="po-tag">{{ t.n }}</span>
            <div>
              <b>{{ t.name }}</b>
              <small>{{ t.q }} 笔已报价 · {{ t.w }} 笔成交</small>
            </div>
            <button class="po-link" @click="open(t.name, t.list)">详情</button>
          </div>
          <div v-if="!team.length" class="po-blank">本期暂无询盘</div>
        </section>
        <section class="po-section po-stack">
          <div class="po-line">
            <h2>本期进展</h2>
            <button class="po-link" @click="open('全部询盘', list)">询盘明细</button>
          </div>
          <dl class="po-property">
            <dt>收到询盘</dt>
            <dd>{{ totals.n }} 笔</dd>
            <dt>已发布报价</dt>
            <dd>{{ totals.q }} 笔 · 合计 {{ totals.published }} 次</dd>
            <dt>已成交</dt>
            <dd>{{ totals.w }} 笔</dd>
            <dt>成交额</dt>
            <dd>{{ totals.amount }}</dd>
          </dl>
        </section>
      </div>
    </div>
    <small>商品和资料按共享库统计。询盘按提交日期、邮件按通知创建日期和所选站点统计。</small>
  </template>
  <template v-else-if="tab === 'team'">
    <section class="po-section">
      <div class="po-line">
        <h2>业务员表现</h2>
        <button class="po-link" @click="choose('list')">
          询盘明细
          <OpsIcon name="right" />
        </button>
      </div>
      <table v-if="team.length" class="po-table">
        <thead>
          <tr>
            <th>负责人</th>
            <th>询盘</th>
            <th>平均首回</th>
            <th>报价率</th>
            <th>成交率</th>
            <th>成交额</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="t in team" :key="t.id">
            <td>
              <b>{{ t.name }}</b>
            </td>
            <td data-name="询盘">{{ t.n }}</td>
            <td data-name="平均首回">{{ t.first }}</td>
            <td data-name="报价率">{{ t.quoted }}</td>
            <td data-name="成交率">{{ t.won }}</td>
            <td data-name="成交额">{{ t.amount }}</td>
            <td><button class="po-link" @click="open(t.name, t.list)">查看询盘</button></td>
          </tr>
        </tbody>
      </table>
      <div v-else class="po-blank">本期暂无询盘</div>
      <p class="po-note">
        按当前负责人归组。平均首回仅统计有人工回复记录的 {{ responded }} 笔询盘，自动回执不计入。
      </p>
    </section>
    <div class="po-columns">
      <section class="po-section">
        <h2>销售进度</h2>
        <div class="po-task">
          <span class="po-symbol amber"><OpsIcon name="docs" /></span>
          <div>
            <b>{{ totals.q }} 笔已报价</b>
            <small>{{ totals.published }} 次报价发布，含修订版</small>
          </div>
          <button @click="open('已报价', quoted)">明细</button>
        </div>
        <div class="po-task">
          <span class="po-symbol green"><OpsIcon name="trend" /></span>
          <div>
            <b>{{ totals.w }} 笔已成交</b>
            <small>合计 {{ totals.amount }}</small>
          </div>
          <button @click="open('已成交', won)">明细</button>
        </div>
      </section>
      <section class="po-section">
        <h2>跟进提醒</h2>
        <div class="po-task">
          <span class="po-symbol"><OpsIcon name="people" /></span>
          <b>{{ unowned.length }} 笔待分派</b>
          <button @click="open('待分派', unowned)">查看</button>
        </div>
        <div class="po-task">
          <span class="po-symbol violet"><OpsIcon name="timer" /></span>
          <b>{{ waiting.length }} 笔待回复</b>
          <button @click="open('待回复', waiting)">查看</button>
        </div>
        <div class="po-actions">
          <button class="po-link" @click="choose('mail')">
            查看邮件通知
            <OpsIcon name="right" />
          </button>
        </div>
      </section>
    </div>
  </template>
  <InquiryList v-else-if="tab === 'list'" root title="全部询盘" :items="list" :goods="items" />
  <MailDesk
    v-else-if="tab === 'mail'"
    :records="mail"
    :only-errors="onlyErrors"
    :list="list"
    :complete="complete"
    @reload="emit('reload')"
    @open="(x) => open(x.reference, [x])"
  />
  <section v-if="!detail && (tab === 'goods' || tab === 'overview')" class="po-section">
    <div class="po-line">
      <h2>{{ brief ? '热门询盘商品' : '商品询盘明细' }}</h2>
      <button class="po-link" @click="brief ? choose('goods') : emit('go', 'catalog')">
        {{ brief ? '全部商品' : '维护商品' }}
        <OpsIcon name="right" :size="12" />
      </button>
    </div>
    <table v-if="shownGoods.length" class="po-table">
      <thead>
        <tr>
          <th>商品 / 货号</th>
          <th class="po-right">浏览量</th>
          <th class="po-right">询盘</th>
          <th class="po-right">已报价</th>
          <th class="po-right">成交</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="r in shownGoods" :key="r.p.id">
          <td><ItemCell :item="r.p" /></td>
          <td data-name="浏览量" class="po-right">{{ fmt(r.pv) }}</td>
          <td data-name="询盘" class="po-right">
            <b>{{ r.n }}</b>
          </td>
          <td data-name="已报价" class="po-right">{{ r.q }}</td>
          <td data-name="成交" class="po-right">{{ r.w }}</td>
          <td><button class="po-link" @click="open(r.p.nameZh, r.list)">查看询盘</button></td>
        </tr>
      </tbody>
    </table>
    <div class="po-blank" v-else>暂无关联商品的询盘</div>
    <Pages v-if="!brief" :page="page" :total="products.length" @change="page = $event" />
    <p class="po-note">
      按关联商品统计。同一询盘含多个商品时，站点只计一笔。{{
        partial ? '浏览量仅含开始采集后的访问。' : ''
      }}
    </p>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, shallowRef, watch } from 'vue'
import type {
  Attribution,
  Inquiry,
  Reader,
  Report,
  ReviewState
} from '@/api/erp/packaging/operations'
import type { Item } from '@/api/erp/packaging'
import OpsIcon from './OpsIcon.vue'
import ItemCell from './ItemCell.vue'
import ChoiceBar from './ChoiceBar.vue'
import Pages from './Pages.vue'
import Ranks from './Ranks.vue'
import Trend from './Trend.vue'
import InquiryList from './InquiryList.vue'
import MailDesk from './MailDesk.vue'
import {
  channelRows,
  fileState,
  fmt,
  isRetry,
  owner,
  pct,
  pending,
  productRows,
  summarize,
  unassigned
} from './report'
const props = defineProps<{
  area: string
  filter: string
  days: number
  locale: string
  report: Report
  items: Item[]
  review: ReviewState
  sites: Reader[]
  complete: boolean
}>()
const emit = defineEmits<{ go: [area: string, filter?: string, id?: number]; reload: [] }>()
const tabs = computed(() =>
  props.area === 'home'
    ? [
        ['overview', '经营总览'],
        ['todo', '运营待办'],
        ['channel', '渠道明细'],
        ['goods', '商品表现']
      ]
    : [
        ['team', '业务员表现'],
        ['list', '询盘明细'],
        ['mail', '邮件通知']
      ]
)
const tab = ref(tabs.value[0][0])
const page = ref(0)
const onlyErrors = ref(false)
const detail = shallowRef<{ label: string; rows: Inquiry[]; touches?: Attribution[] }>()
const scroll = () => document.getElementById('packaging-operations')?.scrollTo(0, 0)
function choose(key: string, failed = false) {
  tab.value = key
  page.value = 0
  onlyErrors.value = failed
  detail.value = undefined
  scroll()
}
watch([() => props.area, () => props.filter], () =>
  props.filter === 'retry' ? choose('mail', true) : choose(tabs.value[0][0])
)
watch([() => props.locale, () => props.report], () => choose(tab.value, onlyErrors.value))
const paginate = <T,>(a: T[]) => a.slice(page.value * 5, page.value * 5 + 5)
function closeDetail() {
  detail.value = undefined
}
function open(label: string, rows: Inquiry[], touches?: Attribution[]) {
  detail.value = { label, rows, touches }
  scroll()
}
function channelDetail(name: string) {
  const match = channels.value.find((c) => c.name === name)
  if (match) open(name, match.list, [...match.touches.values()])
}
const list = computed(() =>
  props.report.inquiries.filter((x) => props.locale === 'all' || x.locale === props.locale)
)
const totals = computed(() => summarize(list.value))
const unowned = computed(() => list.value.filter(unassigned))
const waiting = computed(() => list.value.filter(pending))
const quoted = computed(() => list.value.filter((x) => x.publications))
const won = computed(() => list.value.filter((x) => x.outcome === 'won'))
const responded = computed(() => list.value.filter((x) => x.firstReplyMs != null).length)
const team = computed(() => {
  const groups = new Map<number, Inquiry[]>()
  for (const x of list.value) {
    if (!groups.has(x.ownerId)) groups.set(x.ownerId, [])
    groups.get(x.ownerId)!.push(x)
  }
  return [...groups.entries()]
    .map(([id, rows]) => ({ id, name: owner(rows[0]), list: rows, ...summarize(rows) }))
    .sort((a, b) => Number(!a.id) - Number(!b.id) || b.n - a.n)
})
const channels = computed(() =>
  channelRows(props.sites, list.value, props.complete, tab.value === 'channel' && props.locale === 'all')
)
const ranks = computed(() => channels.value.filter((x) => x.n).slice(0, 4))
const unknown = computed(() => channels.value.filter((x) => x.unknown).reduce((n, x) => n + x.n, 0))
const contributions = computed(() =>
  channels.value
    .filter((c) => c.w)
    .map((c) => ({ name: c.name, n: c.w, suffix: c.w + ' 笔 · ' + c.amount }))
    .sort((a, b) => b.n - a.n)
    .slice(0, 4)
)
const products = computed(() => productRows(props.sites, list.value, props.items, props.complete))
const brief = computed(() => tab.value === 'overview')
const shownGoods = computed(() =>
  brief.value ? products.value.filter((x) => x.n).slice(0, 3) : paginate(products.value)
)
const since = computed(() => Math.max(0, ...props.sites.map((s) => s.since * 1000)))
const partial = computed(() => since.value > Date.parse(props.report.start))
const mail = computed(() =>
  props.sites
    .flatMap((s) => s.mail.map((m) => ({ ...m, locale: s.locale })))
    .sort((a, b) => b.created - a.created)
)
const failed = computed(() => mail.value.filter(isRetry))

const cards = computed(() => {
  const t = totals.value
  const visits = props.sites.flatMap((s) => s.traffic).reduce((v, m) => v + m.visitors, 0)
  const views = props.sites.flatMap((s) => s.trend).reduce((v, m) => v + m.pv, 0)
  const usd = won.value.length && won.value.every((x) => x.currency === 'USD')
  return [
    {
      name: '网站访客',
      val: fmt(props.complete ? visits : null),
      icon: 'people',
      tone: '',
      unit: '',
      note: props.complete ? '浏览量 ' + fmt(views) + ' 次' : '等待网站恢复',
      click: () => choose('channel')
    },
    {
      name: '询盘数',
      val: fmt(t.n),
      icon: 'mail',
      tone: 'violet',
      unit: '笔',
      note:
        partial.value || !props.complete
          ? '待分派 ' + unowned.value.length + ' 笔'
          : '访客询盘率 ' + pct(t.n, visits),
      click: () => open('全部询盘', list.value)
    },
    {
      name: '已报价',
      val: fmt(t.q),
      icon: 'docs',
      tone: 'amber',
      unit: '笔',
      note: '报价率 ' + t.quoted,
      click: () => open('已报价', quoted.value)
    },
    {
      name: usd ? '成交额 · USD' : '成交额',
      val: t.amount,
      icon: 'trend',
      tone: 'green',
      unit: '',
      note: '成交 ' + t.w + ' 笔 · ' + t.won,
      click: () => open('已成交', won.value)
    }
  ]
})
const tasks = computed(() => {
  const docs = props.review.files
  const follow = (props.review.followUps || []).filter((task) =>
    task.type === 'item' || props.locale === 'all' ||
    docs.some((f) => f.id === task.id && (f.locale === 'all' || f.locale === props.locale))
  )
  const pendingFiles = docs.filter((f) => fileState(f, props.report.end) === '待审核')
  const expiring = docs.filter((f) => fileState(f, props.report.end) === '临近到期')
  const expired = docs.filter((f) => fileState(f, props.report.end) === '已到期')
  const rights = props.review.evidence
  const need = props.items.filter(
    (p) => !rights.some((e) => e.productId === p.id && ['pending', 'approved'].includes(e.state))
  )
  const review = rights.filter((e) => e.state === 'pending')
  return [
    ...['file', 'item'].map((type) => {
      const openTasks = follow.filter((task) => task.type === type)
      const overdue = openTasks.filter((task) => task.due < props.report.end).length
      const submitted = openTasks.filter((task) => task.action === 'submit').length
      return {
        n: openTasks.length,
        name: type === 'file' ? '资料跟进' : '商品跟进',
        note: '待复核 ' + submitted + ' 项 · 已逾期 ' + overdue + ' 项',
        cta: '查看跟进',
        icon: 'timer',
        tone: overdue ? 'amber' : 'green',
        click: () => emit('go', type === 'file' ? 'files' : 'catalog', 'follow')
      }
    }),
    {
      n: failed.value.length,
      name: '客户邮件待重试',
      note: '重试邮件不会重复发布报价',
      cta: '查看通知',
      icon: 'mail',
      tone: 'amber',
      click: () => emit('go', 'sales', 'retry')
    },
    {
      n: unowned.value.length,
      name: '询盘待分派',
      note: '查看尚无负责人的销售线索',
      cta: '查看询盘',
      icon: 'people',
      tone: '',
      click: () => open('待分派', unowned.value)
    },
    {
      n: waiting.value.length,
      name: '业务员待回复',
      note: '尚未回复或有客户追问',
      cta: '查看名单',
      icon: 'timer',
      tone: 'violet',
      click: () => open('待回复', waiting.value)
    },
    {
      n: expiring.length,
      name: '资料即将到期',
      note: '有效期剩余不超过 7 天',
      cta: '核对资料',
      icon: 'timer',
      tone: 'amber',
      click: () => emit('go', 'files', 'soon')
    },
    {
      n: expired.length,
      name: '资料已到期',
      note: '网站停止展示，请核对是否续版',
      cta: '查看资料',
      icon: 'docs',
      tone: 'amber',
      click: () => emit('go', 'files', 'expired')
    },
    {
      n: pendingFiles.length,
      name: '资料待审核',
      note: '审核通过后仍需单独发布',
      cta: '去审核',
      icon: 'docs',
      tone: 'green',
      click: () => emit('go', 'files', 'pending')
    },
    {
      n: review.length,
      name: '商品待审核',
      note: '核对已提交的凭证编号',
      cta: '去审核',
      icon: 'approve',
      tone: 'green',
      click: () => emit('go', 'catalog', 'pending')
    },
    {
      n: need.length,
      name: '商品凭证待补',
      note: '目录图授权与供货记录需分别核实',
      cta: '去核对',
      icon: 'image',
      tone: '',
      click: () => emit('go', 'catalog', 'photo')
    },
    {
      n: props.items.filter((p) => !p.sku).length,
      name: '商品缺货号',
      note: '先在商品维护页补录实际货号',
      cta: '查看商品',
      icon: 'box',
      tone: 'amber',
      click: () => emit('go', 'catalog', 'sku')
    }
  ].filter((k) => k.n)
})
</script>
