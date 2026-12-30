import dayjs from 'dayjs'
import type { CaseLine, SalesCase } from '@/api/crm/clue/websiteCase'

export const stages: Record<string, string> = {
  submitted: '待处理',
  checking: '需求核对中',
  quoted: '已登记报价',
  proofing: '打样中',
  confirmed: '买家已确认',
  hold: '已暂停',
  in_production: '已交接生产',
  closed: '已关闭'
}
export const lossReasons: Record<string, string> = {
  price: '价格或预算',
  timing: '交期不符',
  specs: '规格不符',
  competitor: '选择其他供应商',
  no_response: '多次联系无回复',
  cancelled: '项目取消',
  other: '其他原因'
}
export const actions: Record<string, string> = {
  customer: '关联客户档案',
  done: '完成本次跟进',
  won: '登记成交',
  lost: '登记未成交',
  assign: '分派业务员',
  note: '记录跟进',
  reply: '回复买家',
  check: '核对需求',
  quote: '登记报价',
  share: '发布报价',
  email: '登记回复邮件',
  quote_emailed: '登记报价邮件',
  confirm: '记录买家确认',
  proof: '记录样品或校样',
  produce: '记录生产交接',
  hold: '暂停处理',
  resume: '恢复处理',
  close: '关闭询盘',
  buyer_followup: '买家追问'
}
const labels: Record<string, string> = {
  ownerName: '负责人',
  contactId: '联系人编号',
  customerId: '客户编号',
  completedPlan: '原计划时间',
  lossReason: '未成交原因',
  subtotal: '项目小计',
  nextAt: '下次跟进',
  sampleFee: '样品费',
  nextStep: '下一步',
  sentAt: '发信时间',
  sample_fee: '样品费',
  shipping_terms: '运费及承担方',
  sample_timing: '预计时间',
  version: '报价版本',
  currency: '币种',
  valid_until: '有效期至',
  validUntil: '有效期至',
  approver: '确认人',
  summary: '邮件摘要',
  spec: '需求版本',
  proof: '校样版本',
  quote_version: '报价版本',
  sample_type: '样品类型',
  product_type: '产品类型',
  dimensions: '尺寸',
  packing: '包装要求',
  notes: '买家留言',
  document_request: '所需资料或用途',
  material: '材质',
  capacity: '容量',
  size: '尺寸',
  lid: '盖子',
  print: '印刷',
  print_notes: '印刷要求',
  units_per_bag: '每袋数量',
  set_contents: '套装内容',
  country: '目的地',
  target_date: '期望日期',
  country_state: '目的地',
  target_date_state: '期望日期',
  qty: '期望数量'
}
const codes: Record<string, string> = {
  stock: '现货样品',
  project: '项目打样',
  proof: '印刷校样',
  print_proof: '印刷校样',
  other: '其他包装',
  advice: '请协助建议',
  plain: '不印刷',
  printed: '需要印刷',
  'bags-wraps': '纸袋与包材',
  'cups-lids': '杯与杯盖',
  'bowls-containers': '碗与餐盒',
  'boxes-trays': '包装盒与餐盘'
}

export const time = (ms?: number) => (ms ? dayjs(ms).format('YYYY-MM-DD HH:mm') : '未安排')

export const quantity = (qty: CaseLine['qty'], pack?: number) => {
  if (qty.state !== 'known' || !qty.value) return '请协助建议数量'
  if (qty.unit === 'piece') return qty.value.toLocaleString() + ' 件'
  if (qty.unit === 'set') return qty.value.toLocaleString() + ' 套'
  if (qty.unit !== 'carton') return [qty.value.toLocaleString(), qty.unit].filter(Boolean).join(' ')
  const pieces = pack && qty.value * pack
  return (
    qty.value.toLocaleString() +
    ' 箱' +
    (pieces && Number.isSafeInteger(pieces) ? '（共 ' + pieces.toLocaleString() + ' 件）' : '')
  )
}

export function fields(obj: Record<string, unknown>, kind = '') {
  const result: { key: string; label: string; text: string }[] = []
  for (const [key, value] of Object.entries(obj)) {
    if (
      value == null ||
      value === '' ||
      [
        'pricing',
        'newCustomer',
        'newContact',
        'ownerId',
        'topic',
        'reference_id',
        'reference_item',
        'fileId',
        'followUpId'
      ].includes(key)
    )
      continue
    if (key === 'dimension_unit' || (key.endsWith('_state') && value !== 'advice')) continue
    let text = String(value)
    let label = labels[key] ?? ''
    if (key === 'dimensions' && obj.dimension_unit) {
      text = [value, obj.dimension_unit].join(' ')
    } else if (typeof value === 'object') {
      if (key === 'qty') text = quantity(value as CaseLine['qty'])
      else if ('value' in value && 'unit' in value) {
        if (value.value == null || value.value === '') continue
        text = [value.value, value.unit].filter((v) => v != null && v !== '').join(' ')
      } else {
        result.push(...fields(value as Record<string, unknown>))
        continue
      }
    }
    if (
      ['product_type', 'sample_type', 'print', 'country_state', 'target_date_state'].includes(key)
    )
      text = codes[text] || text
    if (key === 'lossReason') text = lossReasons[text] || text
    if (['nextAt', 'sentAt', 'completedPlan'].includes(key)) text = time(Number(value))
    if (key === 'terms') label = kind === 'share' ? '对客条款' : '内部报价'
    if (['version', 'spec', 'proof', 'quote_version'].includes(key)) text = 'v' + text
    result.push({ key, label, text })
  }
  return result
}

export function available(data: SalesCase) {
  const s = data.workflow
  const active = s.activeQuote
  const sample = data.snapshot.purpose === 'samples'
  const opts: string[] = []
  if (data.canAssign && (s.status !== 'closed' || s.outcome)) opts.push('assign')
  if (s.outcome) {
    if (data.canHandle) {
      opts.push('reply', 'email')
      if (s.outcome === 'won' && s.status === 'confirmed') opts.push('produce')
    }
    return opts
  }
  if (!data.canHandle || s.status === 'closed') return opts
  opts.push('note')
  if (s.nextAt) opts.push('done')
  if (!s.customerId) opts.push('customer')
  if (s.status === 'hold') opts.push('resume')
  else if (s.status !== 'in_production') {
    opts.push('reply', 'check')
    if (s.spec) opts.push('quote')
    if (active && s.publishedQuote !== active) opts.push('share')
    opts.push('email')
    if (active && s.publishedQuote === active) {
      if (s.emailedQuote !== active) opts.push('quote_emailed')
      if (['quoted', 'proofing'].includes(s.status)) opts.push('confirm')
      if (!sample || s.sampleConfirmed === active) opts.push('proof')
      if (s.status === 'confirmed' && (!sample || s.activeProof)) opts.push('produce')
    }
    opts.push('hold')
  }
  if (s.status !== 'in_production') opts.push('lost')
  if (
    ['confirmed', 'in_production'].includes(s.status) &&
    s.customerId &&
    s.pricedLines &&
    active &&
    s.publishedQuote === active &&
    (!sample || s.activeProof)
  )
    opts.push('won')
  return [...opts, 'close']
}
