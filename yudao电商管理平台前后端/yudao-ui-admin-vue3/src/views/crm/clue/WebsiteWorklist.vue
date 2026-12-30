<template>
  <ContentWrap class="desk">
    <div class="desk-head">
      <h3>{{ supervisor ? '团队跟进' : '我的跟进' }}</h3>
      <small>按当前数据范围统计 · 每分钟刷新</small>
      <el-button class="reload" text :loading="loading" @click="refresh">刷新待办</el-button>
    </div>
    <el-alert v-if="failed" title="暂时无法读取待办，请刷新重试" type="warning" :closable="false" />
    <div v-else>
      <div class="filters">
        <button
          type="button"
          v-for="group in groups"
          :key="group.key"
          :class="[group.tone, { active: selected === group.key }]"
          :aria-pressed="selected === group.key"
          @click="toggle(group.key)"
        >
          {{ group.title }} <b>{{ group.items.length }}</b>
        </button>
      </div>
      <div v-if="activeGroup" class="roll">
        <small v-if="!activeGroup.items.length">暂无{{ activeGroup.title }}的询盘</small>
        <div v-for="t in activeGroup.items" :key="t.id" class="task">
          <el-button link type="primary" :disabled="!t.ready" @click="emit('open', t.id)">{{
            t.reference
          }}</el-button>
          <span>{{ purposeLabels[t.purpose] }}</span
          ><span>{{ t.owner || '待分派' }}</span>
          <small>{{
            t.ready
              ? t.outcome === 'won'
                ? '已成交'
                : t.outcome === 'lost'
                  ? '未成交'
                  : stages[t.status]
              : '等待原件同步'
          }}</small>
          <span class="due">{{
            selected === 'expiring'
              ? '有效期至 ' + t.validUntil + ' UTC'
              : t.nextAt
                ? '跟进 ' + time(t.nextAt)
                : t.awaitingReply
                  ? '买家正在等回复'
                  : ''
          }}</span>
        </div>
      </div>
    </div>
    <div v-if="supervisor && testData !== false" class="health">
      <b>网站投递</b>
      <span v-if="!sources.length" class="warn">{{
        loading ? '正在核对…' : '未能核对投递状态'
      }}</span>
      <template v-for="site in sources" :key="site.locale">
        <div v-if="site.online && site.data" class="site">
          <b>{{ language(site.locale) }}</b>
          <span>收到 {{ site.data.total }}</span>
          <span>ERP 已确认 {{ site.data.received }}</span>
          <span>原件同步 {{ site.data.connected }}</span>
          <b v-if="site.data.mailIssues" class="warn">客户邮件异常 {{ site.data.mailIssues }}</b>
          <b v-if="site.data.paused" class="warn">已暂停</b>
          <b v-if="site.data.failed" class="warn">异常 {{ site.data.failed }}</b>
          <b v-else-if="site.data.total !== site.data.connected" class="warn">同步中</b>
          <b v-else-if="!site.data.paused" class="ok">已对齐</b>
        </div>
        <b v-else class="warn">{{ language(site.locale) }} · 无法连接</b>
      </template>
    </div>
    <div v-if="alerts.length" class="abnormal">
      <div v-for="a in alerts" :key="a.locale + a.reference + a.kind + a.token" class="task">
        <strong>{{ language(a.locale) }} · {{ a.reference }}</strong>
        <span
        >{{ a.kind === 'mail' ? '客户邮件' : a.kind === 'delivery' ? '接收待确认' : '消息同步异常' }} · {{ reason(a.code) }}</span
        >
        <el-button
          type="warning"
          size="small"
          plain
          :loading="sending === a.reference"
          :disabled="!a.retryable || !!sending"
          @click="retry(a)"
        >{{ a.retryable ? '重新投递' : '等待核查' }}</el-button
        >
      </div>
    </div>
  </ContentWrap>
</template>

<script setup lang="ts">
import { ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import { purposeLabels, tasks, deliveries, retryDelivery } from '@/api/crm/clue/websiteCase'
import type { SalesTask, DeliveryStatus, DeliveryAlert } from '@/api/crm/clue/websiteCase'
import { stages, time } from './detail/websiteCaseFields'
const props = defineProps<{ testData?: boolean; stamp: number }>()
const emit = defineEmits<{ open: [id: number] }>()
const message = useMessage()
const supervisor = checkPermi(['crm:inquiry:assign'])
const loading = ref(false)
const sending = ref('')
const failed = ref(false)
const sources = ref<DeliveryStatus[]>([])
const rows = ref<SalesTask[]>([])
const now = ref(Date.now())
const selected = ref('')
const language = (lang: string) => (lang === 'zh-CN' ? '中文站' : '英文站')
const reason = (code: string) => {
  if (code?.startsWith('limit_')) return '字段长度需要核实'
  if (code?.startsWith('http_') || code?.startsWith('crm_')) return 'ERP 暂未接收 · ' + code
  return (
    (
      {
        mail_address: '请核实收件邮箱',
        mail_transport: '邮件服务连接失败',
        mail_refused: '邮件未被接收',
        mail_stalled: '投递等待超时，请核查服务',
        bad_response: '未收到有效回执',
        transport: '连接中断',
        delivery_stalled: '队列延迟，请检查网站同步服务',
        exchange_stalled: '同步延迟，请检查网站同步服务',
        missing_submission: '投递记录缺失，请核对原件',
        missing_cursor: '同步记录缺失，请核对原件',
        invalid_snapshot: '原件内容需核查',
        invalid_exchange: '回传内容需核查',
        connection: '服务暂时不可用',
        unsupported_purpose: '需核实询盘类型',
        network: '连接中断'
      } as Record<string, string>
    )[code] || code
  )
}
const alerts = computed(() => sources.value.flatMap((s) => s.data?.alerts || []))
const groups = computed(() => {
  const n = now.value
  const end = new Date(n)
  end.setHours(23, 59, 59, 999)
  const soon = new Date(n + 3 * 86400000).toISOString().slice(0, 10)
  const list = rows.value
  return [
    { key: 'unassigned', title: '待分派', items: list.filter((t) => t.unassigned), tone: 'amber' },
    {
      key: 'initial',
      title: '待首回',
      items: list.filter((t) => t.initial && !t.unassigned),
      tone: ''
    },
    { key: 'reply', title: '买家追问', items: list.filter((t) => t.awaitingReply), tone: 'amber' },
    {
      key: 'late',
      title: '已逾期',
      items: list.filter((t) => t.nextAt && t.nextAt <= n),
      tone: 'amber'
    },
    {
      key: 'today',
      title: '今日跟进',
      items: list.filter((t) => t.nextAt && t.nextAt > n && t.nextAt <= end.getTime()),
      tone: ''
    },
    {
      key: 'future',
      title: '后续计划',
      items: list.filter((t) => t.nextAt && t.nextAt > end.getTime()),
      tone: ''
    },
    {
      key: 'expiring',
      title: '报价临期或已过期',
      items: list.filter((t) => t.validUntil && t.validUntil <= soon),
      tone: 'amber'
    },
    { key: 'won', title: '已成交', items: list.filter((t) => t.outcome === 'won'), tone: 'green' },
    { key: 'lost', title: '未成交', items: list.filter((t) => t.outcome === 'lost'), tone: '' }
  ].filter((g) => g.key !== 'unassigned' || supervisor)
})
const activeGroup = computed(() => groups.value.find((g) => g.key === selected.value))
const toggle = (v: string) => {
  selected.value = selected.value === v ? '' : v
}
let rev = 0
let afterRetry: ReturnType<typeof setTimeout> | undefined
let timer: ReturnType<typeof setInterval> | undefined
async function refresh() {
  const id = ++rev
  const range = props.testData
  loading.value = true
  const [a, b] = await Promise.allSettled([
    tasks(range),
    supervisor && range !== false ? deliveries() : Promise.resolve([])
  ])
  if (id !== rev) return
  rows.value = a.status === 'fulfilled' ? a.value : []
  failed.value = a.status === 'rejected'
  sources.value = b.status === 'fulfilled' ? b.value : []
  loading.value = false
  now.value = Date.now()
}
async function retry(a: DeliveryAlert) {
  if (sending.value) return
  try {
    await ElMessageBox.confirm(
      a.kind === 'mail'
        ? '重新发送 ' + a.reference + ' 的客户通知，仍投递至原邮箱。'
        : '使用原询盘编号 ' + a.reference + ' 重新投递，继续使用原有记录。',
      '确认补送',
      { confirmButtonText: '确认补送', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  sending.value = a.reference
  try {
    await retryDelivery(a)
    message.success('已加入补送队列，请等待接收和同步计数更新。')
    clearTimeout(afterRetry)
    afterRetry = setTimeout(refresh, 4500)
  } finally {
    sending.value = ''
    await refresh()
  }
}
const schedule = () => {
  if (!timer)
    timer = setInterval(() => {
      if (!document.hidden && !loading.value) refresh()
    }, 60000)
}
const stop = () => {
  clearTimeout(afterRetry)
  clearInterval(timer)
  timer = undefined
}
watch(() => [props.stamp, props.testData], refresh)
onMounted(schedule)
onActivated(schedule)
onDeactivated(stop)
onBeforeUnmount(stop)
</script>

<style scoped>
.desk {
  font-size: 14px;
}
.desk-head,
.filters,
.task,
.health,
.site {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
h3 {
  font-size: 16px;
  margin: 0;
}
small {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.reload,
.due,
.task .el-button--warning {
  margin-left: auto;
}
.filters {
  margin: 10px 0 4px;
  gap: 8px;
}
.filters button {
  cursor: pointer;
  border-radius: 7px;
  padding: 9px 12px;
  display: flex;
  gap: 10px;
  align-items: center;
  background: var(--el-fill-color-light);
  border: 1px solid transparent;
  color: var(--el-text-color-regular);
}
.filters button b {
  font-size: 16px;
  font-variant-numeric: tabular-nums;
}
.filters button.active,
.filters button:hover {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
}
.amber b,
.warn {
  color: var(--el-color-warning-dark-2);
}
.green b,
.ok {
  color: var(--el-color-success-dark-2);
}
.roll,
.abnormal {
  max-height: 240px;
  overflow: auto;
  margin-top: 12px;
}
.task {
  padding: 8px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.health {
  padding-top: 14px;
  margin-top: 14px;
  border-top: 1px solid var(--el-border-color-lighter);
  gap: 12px 22px;
}
.site {
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.abnormal {
  background: var(--el-color-warning-light-9);
  border-radius: 6px;
}
</style>
