<template>
  <section class="po-section po-stack">
    <div class="po-line">
      <h2>站点待办</h2>
      <button class="po-primary" :disabled="busy" @click="load(true)">
        {{ scanning ? '正在核对两站…' : '检查两站' }}
      </button>
    </div>
    <p class="po-note"
    >检查中英文站的链接与翻译。主管还可检查询盘同步和邮件投递。处理完成后，须由另一人复核。</p
    >
    <div v-if="error" class="po-hint" role="alert">{{ error }}</div>
    <template v-if="data">
      <div v-for="item in data.warnings" :key="item" class="po-hint" role="status">{{ item }}</div>
      <div class="po-tabrow">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          :disabled="busy"
          :aria-pressed="tab.key === filter"
          @click="setFilter(tab.key)"
        >
          {{ tab.label }} · {{ tab.count }}
        </button>
      </div>
      <div v-if="!shown.length" class="po-blank"
      >此处暂无待办。可点击「检查两站」获取最新情况。</div
      >
      <table v-else class="po-table">
        <thead
        ><tr
        ><th>站点与问题</th><th>负责人</th><th>截止日</th><th>进度</th><th>操作</th></tr
        ></thead
        >
        <tbody>
          <tr v-for="row in shown" :key="row.id" :class="{ 'po-selected': chosen?.id === row.id }">
            <td data-name="问题">
              <strong>{{ siteName(row.locale) }} · {{ kinds[row.kind] }} · #{{ row.id }}</strong>
              <div class="pk-summary">{{ row.title }}</div>
            </td>
            <td data-name="负责人">{{ row.name || '待指派' }}</td>
            <td data-name="截止日"
            ><span :class="{ 'po-chip red': overdue(row) }">{{ row.due || '待定' }}</span></td
            >
            <td data-name="进度">
              <span
                class="po-chip"
                :class="row.stage === 'closed' ? 'teal' : row.stage === 'review' ? 'amber' : ''"
              >
                {{ stages[row.stage] }}
              </span>
            </td>
            <td data-name="操作">
              <button class="po-link" :disabled="busy" @click="select(row)">{{
                row.stage === 'closed' ? '查看记录' : '查看与处理'
              }}</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="chosen" ref="panel" class="po-flatter po-stack" tabindex="-1">
        <div class="po-line">
          <h3>{{ siteName(chosen.locale) }} · {{ kinds[chosen.kind] }}</h3>
          <button :disabled="busy" class="po-link" @click="chosen = undefined">收起</button>
        </div>
        <p class="pk-summary">{{ chosen.title }}</p>
        <p class="po-note">
          最近检查 {{ chosen.checked }} UTC ·
          {{ chosen.present ? '上次检查仍有异常' : '上次检查未发现异常' }}
          <a
            v-if="['link', 'translation'].includes(chosen.kind) && wordpressUrl"
            :href="wordpressUrl"
            target="_blank"
            rel="noopener noreferrer"
          >前往 WordPress 修改原文 ↗</a
          >
        </p>
        <form v-if="options.length" class="pk-fix" @submit.prevent="save">
          <label
          >处理方式
            <el-select v-model="action" aria-label="处理方式" :disabled="busy">
              <el-option v-for="op in options" :key="op" :value="op" :label="actions[op]" />
            </el-select>
          </label>
          <label v-if="action === 'assign'"
          >负责人
            <el-select v-model="owner" aria-label="负责人" :disabled="busy">
              <el-option v-for="u in data.users" :key="u.id" :value="u.id" :label="u.name" />
            </el-select>
          </label>
          <label v-if="assigning"
          >截止日
            <el-date-picker
              v-model="due"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="选择日期"
              :disabled="busy"
            />
          </label>
          <label class="pk-wide"
          >处理说明
            <el-input
              v-model="note"
              :maxlength="220"
              :disabled="busy"
              placeholder="填写处理依据，请勿记录客户个人信息"
            />
          </label>
          <button type="submit" class="po-primary" :disabled="busy || !valid">{{
            actions[action]
          }}</button>
        </form>
        <div v-if="feedback" class="po-hint" role="status">{{ feedback }}</div>
        <h3>处理记录</h3>
        <p v-for="(step, i) in history" :key="i" class="pk-summary">
          <b>{{ actions[step.action] || step.action }}</b> · {{ step.actor }} · {{ step.time }} UTC
          <br />{{ step.note }}
        </p>
      </div>
    </template>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, watch, nextTick } from 'vue'
import {
  board,
  inspect,
  historyOf,
  updateIssue,
  type Board,
  type Step,
  type Ticket
} from '@/api/erp/packaging/queue'
import { wordpressUrl } from '../packaging/previewOrigin'
import { siteName } from './report'

const props = defineProps<{ refresh: number | string }>()
const stages: Record<string, string> = {
  open: '待分派',
  doing: '处理中',
  review: '待复核',
  closed: '已关闭'
}
const kinds: Record<string, string> = {
  link: '失效链接',
  translation: '缺少翻译',
  content: '内容检查异常',
  offline: '站点失联',
  pause: '服务暂停',
  inbox: '来信核对',
  delivery: '询盘同步',
  exchange: '回复或报价同步',
  mail: '邮件投递'
}
const actions: Record<string, string> = {
  detect: '发现问题',
  reopen: '重新打开',
  claim: '认领',
  assign: '指派或改派',
  submit: '提交复核',
  return: '退回处理',
  verify: '复查并关闭'
}
const data = ref<Board>()
const chosen = ref<Ticket>()
const panel = ref<HTMLElement>()
const history = ref<Step[]>([])
const busy = ref(false)
const scanning = ref(false)
const error = ref('')
const feedback = ref('')
const filter = ref('active')
const action = ref('')
const owner = ref<number>()
const note = ref('')
const due = ref('')
const assigning = computed(() => ['assign', 'claim'].includes(action.value))
const valid = computed(
  () =>
    action.value &&
    note.value.trim() &&
    (!assigning.value || due.value) &&
    (action.value !== 'assign' || owner.value)
)
const overdue = (r: Ticket) =>
  Boolean(r.stage !== 'closed' && r.due && r.due < new Date().toISOString().slice(0, 10))
const rows = (key: string) =>
  (data.value?.rows || []).filter((r) => {
    if (key === 'active') return r.stage !== 'closed'
    if (key === 'mine') return r.mine && r.stage !== 'closed'
    if (key === 'late') return overdue(r)
    return r.stage === key
  })
const tabs = computed(() =>
  [
    ['active', '待处理'],
    ['mine', '我负责的'],
    ['review', '待复核'],
    ['late', '已逾期'],
    ['closed', '已关闭']
  ].map(([key, label]) => ({ key, label, count: rows(key).length }))
)
const shown = computed(() => rows(filter.value))
const options = computed(() => {
  const t = chosen.value
  const b = data.value
  if (!t || !b || t.stage === 'closed') return []
  const result: string[] = []
  if (t.stage === 'review' && !t.mine && b.mayVerify) {
    if (b.supervisor || ['link', 'translation', 'content'].includes(t.kind)) result.push('verify')
    result.push('return')
  }
  if (t.stage === 'doing' && t.mine && b.mayClaim) result.push('submit')
  if (b.supervisor) result.push('assign')
  if (!t.owner && b.mayClaim) result.push('claim')
  return result
})
function setFilter(key: string) {
  filter.value = key
  chosen.value = undefined
}
async function load(scan = false) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  scanning.value = scan
  try {
    data.value = await (scan ? inspect() : board())
    chosen.value = undefined
  } catch {
    error.value = '这次读取未完成，请刷新后核对。'
  } finally {
    busy.value = false
    scanning.value = false
  }
}
function show(t?: Ticket) {
  chosen.value = t
  history.value = []
  note.value = ''
  owner.value = t?.owner
  due.value = t?.due || ''
  action.value = options.value[0] || ''
}
async function select(t: Ticket) {
  if (busy.value) return
  busy.value = true
  feedback.value = ''
  show(t)
  await nextTick()
  panel.value?.scrollIntoView({ block: 'nearest' })
  try {
    history.value = await historyOf(t.id)
  } catch {
    feedback.value = '处理记录暂不可用'
  } finally {
    busy.value = false
  }
}
async function save() {
  const t = chosen.value
  if (!t || !valid.value || busy.value) return
  busy.value = true
  feedback.value = ''
  try {
    data.value = await updateIssue({
      id: t.id,
      revision: t.revision,
      action: action.value,
      note: note.value.trim(),
      owner: action.value === 'assign' ? owner.value : undefined,
      due: assigning.value ? due.value : undefined
    })
    const changed = data.value.rows.find((r) => r.id === t.id)
    show(changed)
    feedback.value = changed ? '已保存 · ' + stages[changed.stage] : ''
    history.value = await historyOf(t.id)
  } catch {
    feedback.value = '请核对检查结果与最新状态，再继续处理。'
  } finally {
    busy.value = false
  }
}
watch(
  () => props.refresh,
  () => load(),
  { immediate: true }
)
</script>
<style scoped>
.pk-summary {
  max-width: 50em;
  overflow-wrap: anywhere;
}
.pk-fix {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: flex-end;
}
.pk-fix label {
  display: grid;
  gap: 6px;
  min-width: 150px;
}
.pk-wide {
  flex: 1 1 280px;
}
</style>
