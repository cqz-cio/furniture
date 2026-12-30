<template>
  <div v-loading="busy" class="website-case">
    <div class="heading">
      <div>
        <el-button link type="primary" @click="emit('back')">‹ 返回询盘列表</el-button>
        <h2
        >{{ purposeLabels[clue.inquiryType || ''] || '网站询盘' }}
          <el-tag v-if="clue.testData" type="info" effect="plain">测试</el-tag>
        </h2>
        <span class="muted">{{ clue.externalInquiryId }} · {{ clue.locale }}</span>
      </div>
      <el-button :disabled="busy || saving" @click="refresh()">刷新记录</el-button>
    </div>
    <el-alert
      v-if="failed"
      type="warning"
      show-icon
      :closable="false"
      title="暂时无法读取最新记录，请刷新后再处理。首次接收网站明细可能需要几秒。"
    />
    <template v-else-if="current && state && snapshot">
      <ContentWrap>
        <div class="overview">
          <div
          ><small>负责人</small><b>{{ state.ownerName || '待分派' }}</b></div
          >
          <div
          ><small>当前阶段</small><b>{{ stageText }}</b></div
          >
          <div
          ><small>下次跟进</small><b>{{ time(state.nextAt) }}</b></div
          >
          <div
          ><small>报价状态</small><b>{{ quoteStatus }}</b></div
          >
          <div
          ><small>网站同步</small>
            <el-tag
              :type="current.acknowledged === current.version ? 'success' : 'warning'"
              effect="light"
            >
              {{ current.acknowledged === current.version ? '网站已同步' : '等待网站同步' }}
            </el-tag>
          </div>
        </div>
      </ContentWrap>
      <div class="columns">
        <div class="case-column">
          <ContentWrap>
            <h3>买家需求</h3>
            <p class="muted"
            >{{ time(snapshot.receivedAt) }} 提交 · {{ clue.contactName || '未留姓名' }}
              {{ clue.companyName ? ' · ' + clue.companyName : '' }}</p
            >
            <b>{{ clue.email }}</b>
            <p v-if="clue.telephone">{{ clue.countryCode }} {{ clue.telephone }}</p>
            <div class="request" v-if="snapshot.brief.reference_item">
              <b>{{ snapshot.brief.reference_item.name }}</b>
              <div class="muted"
              >{{ snapshot.brief.reference_item.sku }} · 规格 v{{
                snapshot.brief.reference_item.version
              }}</div
              >
            </div>
            <div class="request" v-for="line in snapshot.lines" :key="line.line_id">
              <div class="spread"
              ><b>{{ line.name }}</b
              ><b>{{ quantity(line.qty, line.pack) }}</b></div
              >
              <div
              >{{ line.sku }} · 规格 v{{ line.variant_version }} ·
                {{
                  line.print === 'plain'
                    ? '不印刷'
                    : line.print === 'printed'
                      ? '需要印刷'
                      : line.print
                }}</div
              >
              <div class="muted">{{
                [line.material, line.capacity, line.size, line.pack ? line.pack + ' 件/箱' : '']
                  .filter(Boolean)
                  .join(' · ')
              }}</div>
              <div v-if="line.notes" class="copy">备注 · {{ line.notes }}</div>
            </div>
            <div v-if="snapshot.catalogLinks?.items.length" class="request">
              <b>关联 ERP 货品 · 提交时目录 v{{ snapshot.catalogLinks.revision }}</b>
              <div class="spread" v-for="link in snapshot.catalogLinks.items" :key="link.lineId">
                <span>{{ snapshot.lines.find(l => l.line_id === link.lineId)?.name || snapshot.brief.reference_item?.name || link.key }} · 规格 v{{ link.version }}</span>
                <router-link v-if="canViewCatalog" :to="{path:'/crm/packaging',query:{productId:link.productId}}">查看货品 #{{ link.productId }}</router-link>
                <span v-else class="muted">货品 #{{ link.productId }}</span>
              </div>
            </div>
            <p class="copy" v-for="entry in requestText" :key="entry.key">
              <span v-if="entry.label" class="muted">{{ entry.label }} · </span>{{ entry.text }}
            </p>
            <template v-if="snapshot.files.length">
              <h4>附件预览副本</h4>
              <p v-for="file in snapshot.files" :key="file.id">
                <el-button link type="primary" @click="downloadFile(file)">{{
                  file.name
                }}</el-button>
                <span class="muted"> · {{ lineName(file) }}</span>
              </p>
            </template>
          </ContentWrap>
          <ContentWrap>
            <div class="spread">
              <h3>处理记录</h3>
              <span class="muted">{{ current.events.length }} 条 · 最新在前</span>
            </div>
            <el-empty v-if="!current.events.length" description="暂无处理记录" :image-size="62" />
            <article v-for="ev in current.events" :key="ev.version" class="event">
              <div class="spread">
                <b>{{ actions[ev.kind] }}</b>
                <el-tag v-if="['reply', 'share'].includes(ev.kind)" size="small" type="success">
                  {{ ev.version <= current.acknowledged ? '已同步到回执' : '等待网站同步' }}
                </el-tag>
                <el-tag v-else-if="ev.kind === 'buyer_followup'" size="small">来自买家</el-tag>
                <el-tag v-else type="info" size="small" effect="plain">内部记录</el-tag>
              </div>
              <div class="muted">{{ ev.actor }} · {{ time(ev.createdAt) }}</div>
              <div class="copy" v-for="field in fields(ev.content, ev.kind)" :key="field.key">
                <span v-if="field.label" class="muted">{{ field.label }} · </span>{{ field.text }}
              </div>
              <WebsiteOffer v-if="ev.content.pricing" :offer="ev.content.pricing as Offer" :currency="String(ev.content.currency)" />
              <div v-if="ev.content.fileId"
              >附件 · {{ snapshot.files.find((f) => f.id === ev.content.fileId)?.name }}</div
              >
            </article>
          </ContentWrap>
        </div>
        <div class="case-column">
          <WebsiteCustomer
            :id="clue.id" :profile="current.profile" :workflow="state"
            :may-link="options.includes('customer') && kind !== 'customer' && !saving" @link="choose('customer')" />
          <ContentWrap>
            <h3>业务处理</h3>
            <el-alert
              v-if="state.outcome" :closable="false" :type="state.outcome === 'won' ? 'success' : 'info'"
              :title="(state.outcome === 'won' ? '已成交' : '未成交 · ' + lossReasons[state.lossReason || '']) + ' · ' + time(state.finishedAt)" />
            <p v-else-if="state.status === 'confirmed'" class="muted">
              {{ !state.customerId ? '成交前请先关联客户档案。' : !state.pricedLines ? '成交前请登记并确认带明细的报价。' :
                sample && !state.activeProof ? '请完成样品确认。' : '已确认报价，取得成交依据后可登记成交。' }}
            </p>
            <p v-if="!current.canHandle && current.canAssign" class="muted">
              主管可分派或转交，跟进、回复和报价由当前负责人处理。
            </p>
            <el-alert
              v-if="state.awaitingReply || current.events[0]?.kind === 'buyer_followup'"
              type="warning"
              title="有新的买家留言，请查看处理记录。"
              show-icon
              :closable="false"
            />
            <p v-if="!options.length">{{
              state.status === 'closed' ? '此询盘已关闭。' : '当前账号仅可查阅。'
            }}</p>
            <el-form
              v-else
              class="action-form"
              label-position="top"
              @submit.prevent="save"
              :disabled="saving"
            >
              <el-form-item label="操作">
                <el-select :model-value="kind" @change="choose" aria-label="操作">
                  <el-option
                    v-for="option in options"
                    :key="option"
                    :label="actions[option]"
                    :value="option"
                  />
                </el-select>
              </el-form-item>
              <template v-if="kind === 'customer'">
                <el-form-item label="客户归属" required>
                  <el-select v-model="form.customerId" filterable clearable placeholder="新建客户档案" aria-label="客户归属">
                    <el-option
                      v-for="option in current.profile.choices" :key="option.id" :value="option.id"
                      :label="option.name + (option.matchingEmail ? ' · 邮箱匹配' : '') + ' #' + option.id" />
                  </el-select>
                </el-form-item>
                <p v-if="current.profile.choices.some(item=>item.matchingEmail)" class="muted">
                  有档案与买家邮箱匹配，请先核实已有客户。清空选择可新建。
                </p>
                <el-form-item v-if="!form.customerId" label="客户名称" required>
                  <el-input v-model="form.company" maxlength="200" placeholder="已核实的企业名称" />
                </el-form-item>
                <el-form-item label="联系人姓名" required>
                  <el-input v-model="form.contactName" maxlength="200" placeholder="已核实的联系人" />
                </el-form-item>
                <p class="muted">使用询盘原邮箱 {{ current.profile.email }}，同一客户下会按邮箱核对联系人。</p>
              </template>
              <template v-if="kind === 'assign'">
                <el-form-item label="接手业务员" required>
                  <el-select
                    v-model="form.ownerId"
                    placeholder="选择业务员"
                    filterable
                    aria-label="接手业务员"
                  >
                    <el-option
                      v-for="user in current.users"
                      :key="user.id"
                      :label="user.name"
                      :value="user.id"
                      :disabled="user.id === state.ownerId"
                    />
                  </el-select>
                </el-form-item>
              </template>
              <p v-if="usesQuote" class="request"
              >当前报价 v{{ state.activeQuote }} · {{ state.currency }} · 有效期至
                {{ state.validUntil }}（UTC）</p
              >
              <WebsiteOffer v-if="usesQuote && activeOffer" :offer="activeOffer" :currency="state.currency" />
              <template v-if="kind === 'quote'">
                <p class="muted"
                >登记 v{{ state.quote + 1 }} · 客户看不到内部报价。登记后需另行发布对客条款。</p
                >
                <div class="pair">
                  <el-form-item label="币种代码" required>
                    <el-input v-model="form.currency" maxlength="3" placeholder="如 USD" />
                  </el-form-item>
                  <el-form-item label="有效期至（UTC）" required>
                    <el-date-picker
                      v-model="form.validUntil"
                      type="date"
                      value-format="YYYY-MM-DD"
                      placeholder="选择日期"
                    />
                  </el-form-item>
                </div>
                <WebsitePriceEditor v-model="form.items" :currency="form.currency" :lines="snapshot.lines" />
                <el-form-item label="内部报价" :required="!sample">
                  <el-input
                    v-model="form.terms"
                    type="textarea"
                    :rows="4"
                    maxlength="2400"
                    placeholder="仅供内部核算"
                  />
                </el-form-item>
                <template v-if="sample">
                  <p class="muted">下列三项会随报价一起发布给买家。</p>
                  <el-form-item
                    v-for="(label, key) in sampleFields"
                    :key="key"
                    :label="label"
                    required
                  >
                    <el-input v-model="form[key]" maxlength="400" />
                  </el-form-item>
                </template>
              </template>
              <template v-if="kind === 'share'">
                <p v-for="f in fields(state.sampleTerms || {})" :key="f.key"
                >{{ f.label }} · {{ f.text }}</p
                >
                <el-form-item label="对客报价条款" required>
                  <el-input
                    v-model="form.buyerTerms"
                    type="textarea"
                    :rows="5"
                    maxlength="2400"
                    placeholder="写明产品、数量、价格及适用条件，买家将在回执中看到这些内容。"
                  />
                </el-form-item>
              </template>
              <el-form-item v-if="kind === 'reply'" label="回复内容" required>
                <el-input
                  v-model="form.reply"
                  type="textarea"
                  :rows="6"
                  maxlength="2400"
                  show-word-limit
                  placeholder="请使用买家的语言填写答复。请勿包含内部成本或备注。"
                />
              </el-form-item>
              <p v-if="publish" class="muted">确认后显示在买家的原始回执上。此操作不会发送邮件。</p>
              <template v-if="kind === 'confirm'">
                <el-form-item label="买家确认人" required
                ><el-input v-model="form.approver" maxlength="180"
                /></el-form-item>
              </template>
              <el-form-item v-if="kind === 'lost'" label="未成交原因" required>
                <el-select v-model="form.lossReason" placeholder="选择主要原因" aria-label="未成交原因">
                  <el-option v-for="(label,value) in lossReasons" :key="value" :value="value" :label="label" />
                </el-select>
              </el-form-item>
              <p v-if="kind === 'close'" class="muted">仅关闭询盘，不计为成交或未成交。已明确流失时请选择「登记未成交」。</p>
              <el-form-item v-if="noteLabels[kind]" :label="noteLabels[kind]" required>
                <el-input
                  v-model="form.note"
                  type="textarea"
                  :rows="4"
                  :maxlength="kind === 'note' ? 500 : ['lost','won'].includes(kind) ? 1000 : 4000"
                  show-word-limit
                />
              </el-form-item>
              <el-form-item
                v-if="kind === 'proof' && snapshot.files.length"
                label="关联买家提供的附件（可选）"
              >
                <el-select v-model="form.fileId" clearable placeholder="选择附件">
                  <el-option
                    v-for="file in snapshot.files"
                    :key="file.id"
                    :label="file.name"
                    :value="file.id"
                  />
                </el-select>
              </el-form-item>
              <el-form-item v-if="kind === 'note' || (mail && !state.outcome)" label="下次跟进" :required="kind === 'note'">
                <el-date-picker v-model="form.nextAt" type="datetime" placeholder="选择未来时间" />
              </el-form-item>
              <el-form-item v-if="kind === 'email'" label="下一步" required>
                <el-input v-model="form.nextStep" maxlength="500" />
              </el-form-item>
              <template v-if="mail">
                <el-form-item label="实际发信时间" required>
                  <el-date-picker
                    v-model="form.sentAt"
                    type="datetime"
                    placeholder="邮件已发出时间"
                  />
                </el-form-item>
                <el-form-item
                ><el-checkbox v-model="form.sent"
                >我已在邮箱实际发送这封邮件</el-checkbox
                ></el-form-item
                >
              </template>
              <p v-if="kind === 'check'" class="muted"
              >重新核对需求将使原报价和校样需要重新确认。</p
              >
              <p v-if="kind === 'produce'" class="muted">仅登记交接，不创建销售订单。</p>
              <el-button
                class="submit"
                type="primary"
                native-type="submit"
                :loading="saving"
                :disabled="!valid"
              >
                {{ submitText }}
              </el-button>
              <p
                class="muted"
                v-if="current.canHandle && !state.spec && ['note', 'reply'].includes(kind)"
              >
                如需报价，请先选择「核对需求」，再登记并发布报价。
              </p>
            </el-form>
          </ContentWrap>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import type { ClueVO } from '@/api/crm/clue'
import { readCase, postAction, purposeLabels, downloadCaseFile } from '@/api/crm/clue/websiteCase'
import type { SalesCase, CaseFile, Offer, PricedRow } from '@/api/crm/clue/websiteCase'
import WebsiteOffer from './WebsiteOffer.vue'
import WebsiteCustomer from './WebsiteCustomer.vue'
import WebsitePriceEditor from './WebsitePriceEditor.vue'
import { fields, quantity, actions, stages, available, time, lossReasons } from './websiteCaseFields'

const props = defineProps<{ clue: ClueVO }>()
const emit = defineEmits<{ back: [] }>()
const canViewCatalog = checkPermi(['erp:packaging:query'])
const message = useMessage()
const busy = ref(false)
const saving = ref(false)
const failed = ref(false)
const current = ref<SalesCase>()
const kind = ref('')
const state = computed(() => current.value?.workflow)
const snapshot = computed(() => current.value?.snapshot)
const options = computed(() => (current.value ? available(current.value) : []))
const sample = computed(() => snapshot.value?.purpose === 'samples')
const requestText = computed(() =>
  snapshot.value ? [...fields(snapshot.value.brief), ...fields(snapshot.value.delivery)] : []
)
const stageText = computed(() => {
  const s = state.value
  if (!s) return ''
  if (s.outcome === 'won') return '已成交'
  if (s.outcome === 'lost') return '未成交'
  if (s.status === 'submitted') {
    if (!s.ownerId) return '待分派'
    if (current.value?.events[0]?.kind === 'buyer_followup') return '待跟进'
    return current.value?.events.some((e) => e.kind !== 'assign') ? '处理中' : '待处理'
  }
  return stages[s.status]
})
const quoteStatus = computed(() => {
  const s = state.value
  if (!s?.activeQuote) return s?.quote ? '待重新报价' : '未报价'
  const version = 'v' + s.activeQuote
  if (s.validUntil && s.validUntil < new Date().toISOString().slice(0, 10))
    return version + ' 已过期'
  if (s.publishedQuote !== s.activeQuote) return version + ' 内部登记'
  return version + (s.emailedQuote === s.activeQuote ? ' 已登记发信' : ' 已发布')
})
const activeOffer = computed(() => current.value?.events.find(e =>
  e.kind === 'quote' && e.content.version === state.value?.activeQuote
)?.content.pricing as Offer | undefined)
const mail = computed(() => ['email', 'quote_emailed'].includes(kind.value))
const publish = computed(() => ['reply', 'share'].includes(kind.value))
const usesQuote = computed(() =>
  ['quote_emailed', 'share', 'proof', 'confirm', 'produce', 'won'].includes(kind.value)
)
const sampleFields = {
  sampleFee: '样品费用',
  shippingTerms: '运费及承担方',
  sampleTiming: '预计时间'
} as const
const noteLabels: Record<string, string> = {
  note: '跟进内容（内部）',
  done: '本次跟进结果',
  won: '成交依据（合同、订单或其他已确认凭证）',
  lost: '未成交说明',
  check: '核对结果',
  hold: '暂停原因',
  close: '关闭原因',
  email: '邮件摘要',
  proof: '样品或校样记录',
  confirm: '买家确认依据',
  produce: '交接说明'
}
const submitText = computed(
  () =>
    (
      ({
        reply: '发布到买家回执',
        share: '确认发布报价',
        note: '保存跟进',
        assign: '确认分派',
        quote: '保存内部报价'
      }) as Record<string, string>
    )[kind.value] || actions[kind.value]
)
const emptyForm = () => ({
  ownerId: undefined as number | undefined,
  customerId: undefined as number | undefined,
  contactName: '',
  company: '',
  items: [] as PricedRow[],
  lossReason: '',
  note: '',
  reply: '',
  nextStep: '',
  currency: '',
  validUntil: '',
  nextAt: undefined as Date | undefined,
  sentAt: undefined as Date | undefined,
  sent: false,
  buyerTerms: '',
  terms: '',
  sampleFee: '',
  shippingTerms: '',
  sampleTiming: '',
  approver: '',
  fileId: ''
})
const form = ref(emptyForm())
const choose = (value: string) => {
  kind.value = value
  form.value = emptyForm()
  if (value === 'customer' && current.value) {
    form.value.company = current.value.profile.company || ''
    form.value.contactName = current.value.profile.contactName || ''
  }
  if (value === 'quote' && snapshot.value) {
    form.value.currency = state.value?.currency || ''
    form.value.items = snapshot.value.lines.map(line => ({
      lineId: line.line_id,
      unit: line.qty.unit === 'carton' && line.pack ? 'carton' : 'piece',
      quantity: line.qty.state === 'known' && line.qty.value ? String(line.qty.value) : '',
      unitPrice: ''
    }))
  }
}
const valid = computed(() => {
  const x = form.value
  if (noteLabels[kind.value] && !x.note.trim()) return false
  if (mail.value && !(x.sentAt && x.sent)) return false
  switch (kind.value) {
    case 'assign':
      return !!x.ownerId
    case 'customer':
      return !!(x.contactName.trim() && (x.customerId || x.company.trim()))
    case 'lost':
      return !!x.lossReason
    case 'note':
      return !!x.nextAt
    case 'reply':
      return !!x.reply.trim()
    case 'email':
      return !!x.nextStep.trim()
    case 'quote':
      return !!(
        x.items.every(row => (row.lineId || row.title?.trim()) && /^[1-9]\d{0,15}$/.test(row.quantity)
          && /^(?:0|[1-9]\d{0,8})(?:\.\d{1,6})?$/.test(row.unitPrice) && Number(row.unitPrice)>0) &&
        x.validUntil &&
        /^[a-zA-Z]{3}$/.test(x.currency) &&
        (sample.value
          ? x.sampleFee.trim() && x.shippingTerms.trim() && x.sampleTiming.trim()
          : x.terms.trim())
      )
    case 'share':
      return !!x.buyerTerms.trim()
    case 'confirm':
      return !!x.approver.trim()
  }
  return !!kind.value
})
// Acknowledgement may lag the write. Never replace an active draft or its version during polling.
let syncTimer: ReturnType<typeof setTimeout> | undefined
let active = true
function checkSync(view: SalesCase, remaining = 8) {
  clearTimeout(syncTimer)
  if (!active || !remaining || view.version === view.acknowledged) return
  syncTimer = setTimeout(async () => {
    if (!active || current.value?.version !== view.version) return
    try {
      const fresh = await readCase(props.clue.id)
      if (!active || current.value?.version !== view.version) return
      if (fresh.version !== view.version) {
        message.warning('询盘有新记录，请刷新后继续操作。')
        return
      }
      current.value.acknowledged = fresh.acknowledged
      checkSync(fresh, remaining - 1)
    } catch {
      // Manual refresh remains available when the ERP connection fails.
    }
  }, 2500)
}
onBeforeUnmount(() => {
  active = false
  clearTimeout(syncTimer)
})
async function refresh(reset = false) {
  if (busy.value) return
  busy.value = true
  try {
    const next = await readCase(props.clue.id)
    current.value = next
    checkSync(next)
    failed.value = false
    if (reset || !options.value.includes(kind.value))
      choose(options.value[0] ?? '')
  } catch {
    failed.value = true
  } finally {
    busy.value = false
  }
}
let previous: { key: string; id: string } | undefined
async function save() {
  if (!valid.value || saving.value || busy.value || !current.value) return
  saving.value = true
  try {
    const action = kind.value
    const values = form.value
    const body: Record<string, unknown> = {
      action,
      version: current.value.version,
      ...values,
      items: action === 'quote' && values.items.length ? values.items : undefined,
      company: action === 'customer' && !values.customerId ? values.company : undefined,
      currency: values.currency.toUpperCase(),
      nextAt: values.nextAt?.getTime(),
      sentAt: values.sentAt?.getTime(),
      quoteVersion: usesQuote.value ? state.value?.activeQuote : undefined
    }
    for (const key of Object.keys(body)) {
      if (body[key] === '' || body[key] === false) delete body[key]
    }
    if (publish.value || ['produce', 'close', 'confirm', 'assign', 'customer', 'won', 'lost'].includes(action)) {
      let prompt = '请确认本次操作及其依据。'
      if (publish.value)
        prompt = '以下内容将向买家公开，请核对后确认。\n\n' + (values.reply || values.buyerTerms)
      if (action === 'assign')
        prompt =
          '将本笔询盘交给 ' +
          current.value.users.find((u) => u.id === values.ownerId)?.name +
          ' 处理？'
      if (action === 'share' && activeOffer.value) {
        prompt += '\n\n项目小计 ' + state.value?.currency + ' ' + activeOffer.value.subtotal
      }
      if (action === 'customer') prompt = '核实公司和联系人后，将此询盘关联到 ' +
        (current.value.profile.choices.find(c => c.id === values.customerId)?.name || values.company) +
        ' · ' + values.contactName + '。确认继续？'
      if (action === 'won') prompt = '确认已成交并按当前报价记录 ' +
        state.value?.currency + ' ' + activeOffer.value?.subtotal + '？该操作不创建订单，无法重复登记。'
      if (action === 'lost') prompt = '确认未成交并结束跟进？原因：' + lossReasons[values.lossReason]
      if (action === 'close') prompt = '确认已完成跟进，要关闭这笔询盘吗？'
      try {
        await ElMessageBox.confirm(prompt, submitText.value, {
          confirmButtonText: '确认',
          cancelButtonText: '取消',
          type: 'warning'
        })
      } catch {
        return
      }
    }
    const key = JSON.stringify(body)
    if (previous?.key !== key) previous = { key, id: crypto.randomUUID() }
    await postAction(props.clue.id, { ...body, requestId: previous.id })
    message.success(publish.value ? '已保存，等待网站同步' : '处理记录已保存')
    await refresh(true)
  } catch {
    message.warning('操作未确认。请先刷新核对记录，避免重复发布。')
  } finally {
    saving.value = false
  }
}
function lineName(file: CaseFile) {
  return snapshot.value?.lines.find((l) => l.line_id === file.line_id)?.sku || '整笔询盘'
}
async function downloadFile(file: CaseFile) {
  const blob = await downloadCaseFile(props.clue.id, file.id)
  if (!(blob instanceof Blob) || !blob.size || blob.type.includes('json')) {
    message.error('附件暂时无法读取')
    return
  }
  const link = document.createElement('a')
  const href = URL.createObjectURL(blob)
  link.href = href
  link.download = file.name
  link.click()
  setTimeout(() => URL.revokeObjectURL(href), 5000)
}
onMounted(() => refresh())
</script>
<style scoped>
.website-case {
  min-height: 300px;
  overflow-wrap: anywhere;
}
.heading,
.spread {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 6px 14px;
}
.heading {
  margin-bottom: 16px;
}
h2 {
  margin: 8px 0 4px;
  font-size: 22px;
}
h3 {
  margin: 0;
  font-size: 17px;
}
.case-column h3 + p,
.action-form {
  margin-top: 16px;
}
.muted,
small {
  color: var(--el-text-color-regular);
  font-size: 13px;
}
small {
  display: block;
  margin-bottom: 7px;
}
.columns,
.overview,
.pair {
  display: grid;
  gap: 16px;
}
.columns {
  grid-template-columns: minmax(0, 1.35fr) minmax(360px, 1fr);
  margin-top: 16px;
}
.overview {
  grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
}
.pair {
  grid-template-columns: 1fr 2fr;
}
.pair > * {
  min-width: 0;
}
.case-column {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}
.case-column > * {
  margin: 0;
}
.request {
  margin: 14px 0;
  padding: 14px;
  background: var(--el-fill-color-light);
  border-radius: 8px;
  line-height: 1.75;
}
.event {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--el-border-color-light);
  line-height: 1.8;
}
.copy {
  white-space: pre-wrap;
  line-height: 1.7;
}
.submit + .muted {
  margin-top: 12px;
}
.submit,
:deep(.el-date-editor.el-input) {
  width: 100%;
}
@media (max-width: 920px) {
  .columns {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
