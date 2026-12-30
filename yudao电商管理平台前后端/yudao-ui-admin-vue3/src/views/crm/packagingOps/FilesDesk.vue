<template>
  <template v-if="formOpen">
    <div class="po-line">
      <button class="po-link" :disabled="busy" @click="formOpen = false">
        <OpsIcon name="left" />
        取消并返回
      </button>
    </div>
    <form class="po-section po-stack" @submit.prevent="upload">
      <h2>{{ prior ? '提交新版本' : '新增资料' }}</h2>
      <div class="po-columns">
        <label class="po-field">
          资料类型
          <select v-model="kind" :disabled="!!prior">
            <option v-for="(value, kindCode) of kinds" :key="kindCode" :value="kindCode">
              {{ value }}
            </option>
          </select>
        </label>
        <label class="po-field">
          适用站点
          <select v-model="locale" :disabled="!!prior">
            <option value="all">中英文站</option>
            <option value="zh-CN">中文站</option>
            <option value="en">英文站</option>
          </select>
        </label>
      </div>
      <label v-if="kind !== 'certificate'" class="po-field">
        关联商品与规格版本
        <select v-model="key" :disabled="!!prior" required>
          <option value="" disabled>选择商品</option>
          <option v-for="p in items" :key="p.id" :value="p.key">
            {{ p.nameZh }} · {{ p.sku || '货号待补' }} · V{{ p.version }}
          </option>
        </select>
      </label>
      <label v-if="locale !== 'en'" class="po-field">
        中文资料名
        <input v-model.trim="zh" maxlength="140" required />
      </label>
      <label v-if="locale !== 'zh-CN'" class="po-field">
        英文资料名
        <input v-model.trim="en" maxlength="180" required />
      </label>
      <div class="po-columns">
        <label class="po-field">
          PDF 文件
          <input type="file" accept="application/pdf,.pdf" @change="pick" required />
        </label>
        <label class="po-field">
          有效期至（UTC）
          <input type="date" :min="day" v-model="due" required />
        </label>
      </div>
      <div class="po-hint">
        <OpsIcon name="info" />
        每份 PDF 不超过 8 MB、30
        页，审核副本按页转换为图片。仅发布通过审核的版本，续版发布前原有效版本仍可下载。
      </div>
      <div class="po-actions">
        <button
          class="po-primary"
          type="submit"
          :disabled="busy || !file || (kind !== 'certificate' && !product)"
        >
          {{ busy ? '正在处理…' : '提交审核' }}
        </button>
      </div>
    </form>
  </template>
  <template v-else-if="selected">
    <div class="po-line">
      <button class="po-link" @click="current = 0">
        <OpsIcon name="left" />
        返回资料中心
      </button>
      <button v-if="mayEdit && renewable" @click="start(selected)">提交新版本</button>
    </div>
    <div class="po-columns">
      <div class="po-stack">
        <section class="po-section po-stack">
          <div class="po-line">
            <h2>{{ title(selected) }}</h2>
            <span :class="['po-chip', statusClass(status)]">{{ status }}</span>
          </div>
          <div class="po-flatter po-mini">
            <span class="po-symbol"><OpsIcon name="docs" /></span>
            <div>
              <b>PDF · V{{ selected.version }}</b>
              <small>{{ Math.ceil(selected.size / 1024) }} KB · {{ kinds[selected.kind] }}</small>
            </div>
            <button
              class="po-link"
              style="margin-left: auto"
              :disabled="busy"
              @click="copy(selected)"
            >
              下载审核副本
            </button>
          </div>
          <dl class="po-property">
            <dt>关联对象</dt>
            <dd>{{ subject(selected) }}</dd>
            <dt v-if="selected.titleZh">中文资料名</dt>
            <dd v-if="selected.titleZh">{{ selected.titleZh }}</dd>
            <dt v-if="selected.titleEn">英文资料名</dt>
            <dd v-if="selected.titleEn">{{ selected.titleEn }}</dd>
            <dt>适用站点</dt>
            <dd>{{ siteName(selected.locale) }}</dd>
            <dt>有效期至</dt>
            <dd>{{ selected.due }} UTC</dd>
            <dt>网站展示</dt>
            <dd>{{ visible(selected, day) && productOnline(selected) ? '展示中' : '不展示' }}</dd>
          </dl>
          <div v-if="visible(selected, day) && productOnline(selected)" class="po-actions">
            <template v-for="web in links" :key="web.lang">
              <a v-if="web.url" :href="web.url" target="_blank" rel="noopener noreferrer">
                {{ siteName(web.lang) }}查看
                <OpsIcon name="right" :size="13" />
              </a>
              <small v-else>{{ siteName(web.lang) }}地址未配置</small>
            </template>
          </div>
          <p v-if="selected.reason" class="po-flatter">处理说明 · {{ selected.reason }}</p>
        </section>
        <section class="po-section">
          <h2>版本记录</h2>
          <div v-for="f in versions" :key="f.id" class="po-task">
            <span class="po-tag">V{{ f.version }}</span>
            <div>
              <b>{{ fileState(f, day) }}</b>
              <small>{{ title(f) }}</small>
            </div>
            <button :disabled="selected.id === f.id" @click="view(f)">
              {{ selected.id === f.id ? '当前查看' : '查看' }}
            </button>
          </div>
        </section>
      </div>
      <div class="po-stack">
        <section class="po-section po-stack">
          <h2>审核与发布</h2>
          <div class="po-hint" :class="{ good: visible(selected, day) }">
            <OpsIcon name="info" />
            {{ hint }}
          </div>
          <label class="po-field" v-if="showActions">
            处理说明
            <input v-model.trim="note" maxlength="300" placeholder="退回时必填" />
          </label>
          <div class="po-actions" v-if="showActions">
            <button
              v-if="canHandle && valid && (selected.state === 'pending' ? mayVerify : mayPublish && productOnline(selected))"
              class="po-primary"
              :disabled="busy"
              @click="change(selected, selected.state === 'pending' ? 'approve' : 'publish')"
            >
              {{ selected.state === 'pending' ? '审核通过' : '发布到网站' }}
            </button>
            <button v-if="mayVerify && canHandle" :disabled="busy || !note" @click="change(selected, 'return')">
              退回补充
            </button>
            <button
              v-if="selected.state === 'published'"
              :disabled="busy"
              @click="change(selected, 'offline')"
            >
              下架
            </button>
          </div>
        </section>
        <ReviewFollowUp
          :key="selected.id" type="file" :id="selected.id" :version="selected.version" :day="day"
          @reload="emit('reload')"
        />
        <HistoryList type="file" :id="selected.id" :revision="selected.state" />
      </div>
    </div>
  </template>
  <template v-else>
    <section class="po-section">
      <div class="po-line">
        <h2>商品与企业资料</h2>
        <button v-if="mayEdit" class="po-primary" @click="start()">新增资料</button>
      </div>
      <p class="po-note">
        资料版本独立于商品规格版本。审核通过后仍需单独发布，过期或商品版本变化时网站自动隐藏。
      </p>
      <div class="po-strip">
        <ChoiceBar label="资料筛选" :options="choices" :value="mode" @choose="mode = $event" />
      </div>
      <table class="po-table" v-if="filtered.length">
        <thead>
          <tr>
            <th>文件与版本</th>
            <th>适用站点</th>
            <th>有效期至</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="f in filtered.slice(page * 5, page * 5 + 5)" :key="f.id">
            <td>
              <div class="po-mini">
                <span class="po-symbol"><OpsIcon name="docs" /></span>
                <div>
                  <b>{{ title(f) }} · V{{ f.version }}</b>
                  <small>{{ subject(f) }}</small>
                </div>
              </div>
            </td>
            <td data-name="适用站点">{{ siteName(f.locale) }}</td>
            <td data-name="有效期至">{{ f.due }}</td>
            <td data-name="状态">
              <span :class="['po-chip', statusClass(fileState(f, day))]">
                {{ fileState(f, day) }}
              </span>
            </td>
            <td>
              <small v-if="follow.has(f.id)">
                {{ follow.get(f.id)?.name || '负责人 #' + follow.get(f.id)?.owner }} · 截止 {{ follow.get(f.id)?.due }}
              </small>
              <button class="po-link" @click="view(f)">
                {{ f.state === 'pending' ? '审核' : '管理' }}
                <OpsIcon name="caret" :size="13" />
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="po-blank">
        {{ files.length ? '当前条件下没有资料' : '暂无资料，请先上传需要审核的 PDF。' }}
      </div>
      <Pages :total="filtered.length" :page="page" @change="page = $event" />
    </section>
  </template>
</template>
<script setup lang="ts">
import { storefrontUrl } from '../packaging/previewOrigin'
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { Item } from '@/api/erp/packaging'
import { reviewCopy, submitFile, transition, type FollowUp, type ReviewFile } from '@/api/erp/packaging/operations'
import { fileState, siteName, statusClass, visible } from './report'
import { checkPermi } from '@/utils/permission'
import ReviewFollowUp from './ReviewFollowUp.vue'
import HistoryList from './HistoryList.vue'
import ChoiceBar from './ChoiceBar.vue'
import Pages from './Pages.vue'
import OpsIcon from './OpsIcon.vue'
const props = defineProps<{
  files: ReviewFile[]
  followUps?: FollowUp[]
  items: Item[]
  day: string
  filter: string
  initialId: number
  publication: boolean
  publishedIds: number[]
}>()
const emit = defineEmits<{ reload: [] }>()
const current = ref(props.initialId)
const mode = ref(props.filter)
const page = ref(0)
const busy = ref(false)
const note = ref('')
const kinds: Record<string, string> = {
  spec: '产品规格书',
  test: '检测报告',
  certificate: '企业资料'
}
const selected = computed(() => props.files.find((f) => f.id === current.value))
const status = computed(() => (selected.value ? fileState(selected.value, props.day) : ''))
const versions = computed(() => props.files.filter((f) => f.series === selected.value?.series))
const canHandle = computed(
  () => selected.value?.latest && ['pending', 'approved'].includes(selected.value.state)
)
const mayEdit = checkPermi(['erp:packaging:update'])
const mayVerify = checkPermi(['erp:packaging:verify'])
const mayPublish = props.publication ? checkPermi(['erp:packaging:publish']) : mayVerify
const productOnline = (f: ReviewFile) =>
  !props.publication || !f.item || props.items.some((p) => p.key === f.item && props.publishedIds.includes(p.id))
const showActions = computed(() =>
  (canHandle.value && (mayVerify || (selected.value?.state === 'approved' && mayPublish && productOnline(selected.value)))) ||
  (mayPublish && selected.value?.state === 'published'))
const valid = computed(() => selected.value?.current && selected.value.due >= props.day)
const renewable = computed(() => selected.value?.latest && (!canHandle.value || !valid.value))
const title = (f: ReviewFile) => f.titleZh || f.titleEn
const subject = (f: ReviewFile) =>
  f.item
    ? (props.items.find((x) => x.key === f.item)?.nameZh || f.item) + ' · 规格 V' + f.specVersion
    : '公司与品质'
const links = computed(() => {
  const f = selected.value
  const product = props.items.find((x) => x.key === f?.item)
  const path = product ? '/products/' + product.slug + '/' : '/company-quality/'
  return ['zh-CN', 'en']
    .filter((l) => f?.locale === 'all' || f?.locale === l)
    .map((lang) => ({ lang, url: storefrontUrl(lang, props.publication, path) }))
})
const hint = computed(() => {
  if (!selected.value) return ''
  if (!valid.value) return '资料已到期或商品版本已变化，网站已停止展示。请核对有效版本。'
  if (!productOnline(selected.value)) return '对应商品尚未发布或已经下架，网站不展示这份资料。'
  if (visible(selected.value, props.day)) return '已按适用站点展示。下架后原下载链接将失效。'
  if (canHandle.value)
    return selected.value.state === 'pending'
      ? '请核对审核副本、适用范围和有效期。审核通过后仍需单独发布。'
      : '审核已通过。发布时将替换同一资料的旧版。'
  return selected.value.latest ? '此版本未展示。需要更新时请提交新版本。' : '历史版本仅供查阅。'
})
function match(f: ReviewFile, m: string) {
  const state = fileState(f, props.day)
  if (m === 'follow') return !!follow.value.get(f.id)
  if (m === 'all') return f.latest || visible(f, props.day) || !!follow.value.get(f.id)
  if (m === 'live') return visible(f, props.day) && productOnline(f)
  return (
    state ===
    (
      { pending: '待审核', soon: '临近到期', expired: '已到期', approved: '审核通过' } as Record<
        string,
        string
      >
    )[m]
  )
}
const follow = computed(() =>
  new Map((props.followUps || []).filter((t) => t.type === 'file').map((t) => [t.id, t]))
)
const choices = computed(() =>
  [
    ['all', '全部'],
    ['pending', '待审核'],
    ['approved', '待发布'],
    ['soon', '临期'],
    ['follow', '跟进中'],
    ['expired', '已到期'],
    ['live', '展示中']
  ].map(([k, v]) => [k, v + ' ' + props.files.filter((f) => match(f, k)).length])
)
const filtered = computed(() => props.files.filter((f) => match(f, mode.value)))
watch(
  () => props.filter,
  (v) => {
    mode.value = v
    current.value = 0
  }
)
watch(
  () => props.initialId,
  (v) => (current.value = v)
)
watch(mode, () => (page.value = 0))
watch(filtered, (v) => {
  if (page.value * 5 >= v.length) page.value = 0
})
function view(f: ReviewFile) {
  current.value = f.id
  note.value = ''
}
const formOpen = ref(false)
const prior = ref<ReviewFile>()
const locale = ref('all'),
  due = ref(''),
  zh = ref(''),
  en = ref(''),
  key = ref(''),
  kind = ref('spec')
const product = computed(() => props.items.find((x) => x.key === key.value))
const file = ref<File>()
function start(f?: ReviewFile) {
  prior.value = f
  locale.value = f?.locale || 'all'
  key.value = f?.item || ''
  zh.value = f?.titleZh || ''
  en.value = f?.titleEn || ''
  kind.value = f?.kind || 'spec'
  due.value = ''
  file.value = undefined
  formOpen.value = true
}
function pick(e: Event) {
  const input = e.target as HTMLInputElement
  const chosen = input.files?.[0]
  file.value = undefined
  if (!chosen) return
  if (!/\.pdf$/i.test(chosen.name) || chosen.size === 0 || chosen.size > 8 * 1024 * 1024) {
    ElMessage.warning('请上传不超过 8 MB 的 PDF 文件')
    input.value = ''
    return
  }
  file.value = chosen
}
async function upload() {
  if (!file.value || busy.value) return
  const data = new FormData()
  const p = kind.value === 'certificate' ? undefined : product.value
  data.append('file', file.value)
  if (prior.value) data.append('previous', String(prior.value.id))
  for (const [k, v] of Object.entries({
    kind: kind.value,
    item: p?.key || '',
    specVersion: String(p?.version || 0),
    titleZh: locale.value === 'en' ? '' : zh.value,
    titleEn: locale.value === 'zh-CN' ? '' : en.value,
    locale: locale.value,
    due: due.value
  }))
    data.append(k, v)
  busy.value = true
  try {
    current.value = await submitFile(data)
    formOpen.value = false
    mode.value = 'all'
    file.value = undefined
    note.value = ''
    ElMessage.success('已提交审核，网站尚未展示')
    emit('reload')
  } catch {
    ElMessage.warning('提交未确认，请先刷新资料列表再尝试')
  } finally {
    busy.value = false
  }
}
async function copy(f: ReviewFile) {
  busy.value = true
  try {
    const blob = await reviewCopy(f.id)
    if (!(blob instanceof Blob) || !blob.type.startsWith('application/pdf')) throw new Error()
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    a.download = 'review-' + f.id + '-v' + f.version + '.pdf'
    a.click()
    window.setTimeout(() => URL.revokeObjectURL(a.href), 30000)
  } catch {
    ElMessage.error('未能获取审核副本')
  } finally {
    busy.value = false
  }
}
async function change(f: ReviewFile, action: string) {
  if (busy.value) return
  const messages: Record<string, string> = {
    approve: '确认已核对有效期、适用商品及资料内容？通过后还需单独发布。',
    publish: '确认在' + siteName(f.locale) + '展示这份资料？同系列旧版将停止下载。',
    return: '将这份资料退回补充，并保存退回原因？',
    offline: '下架后网站及原下载链接将无法访问此文件。'
  }
  if (
    !(await ElMessageBox.confirm(messages[action], title(f) + ' · V' + f.version, {
      confirmButtonText: '确认',
      cancelButtonText: '取消'
    }).catch(() => false))
  )
    return
  busy.value = true
  try {
    await transition(f, action, note.value)
    ElMessage.success('处理已记录')
    note.value = ''
    emit('reload')
  } catch {
    ElMessage.warning('请刷新后核对当前版本状态')
  } finally {
    busy.value = false
  }
}
</script>
