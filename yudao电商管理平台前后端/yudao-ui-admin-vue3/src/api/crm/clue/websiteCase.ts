import request from '@/config/axios'

export const purposeLabels: Record<string, string> = {
  quote: '产品询价',
  custom: '定制询价',
  samples: '样品申请',
  documentation: '索取产品资料',
  sales_question: '联系销售'
}
export interface CaseLine {
  name: string
  sku: string
  line_id: string
  variant_version: number
  capacity?: string
  material?: string
  size?: string
  pack?: number
  print?: string
  notes?: string
  qty: { state: string; value?: number; unit: string }
}
export interface CaseFile {
  id: string
  name: string
  bytes: number
  line_id?: string
}
export interface PricedRow {
  lineId?: string
  title?: string
  quantity: string
  unit: 'carton' | 'piece'
  unitPrice: string
}
export interface Offer {
  items: (Omit<PricedRow, 'quantity'> & { quantity: number; amount: string })[]
  subtotal: string
  decimals: number
}
export interface SalesTask {
  id: number
  reference: string
  purpose: string
  owner?: string
  status: string
  nextAt?: number
  outcome?: 'won' | 'lost'
  awaitingReply: boolean
  initial: boolean
  unassigned: boolean
  ready: boolean
  validUntil?: string
}
export interface DeliveryAlert {
  reference: string
  locale: string
  code: string
  kind: string
  token: number
  retryable: boolean
  created: string
}
export interface DeliveryStatus {
  locale: string
  online: boolean
  data?: {
    total: number
    received: number
    connected: number
  mailIssues?: number
    failed: number
    paused: boolean
    alerts: DeliveryAlert[]
  }
}
export interface CustomerProfile {
  company: string
  contactName: string
  email: string
  linked: boolean
  available: boolean
  choices: { id: number; name: string; matchingEmail: boolean }[]
  history: { id: number; reference: string; purpose: string; stage: number; result?: string }[]
}
export interface SalesCase {
  profile: CustomerProfile
  version: number
  acknowledged: number
  canAssign: boolean
  canHandle: boolean
  users: { id: number; name: string }[]
  workflow: {
    ownerName?: string
    customerId?: number
    contactId?: number
    outcome?: 'won' | 'lost'
    lossReason?: string
    finishedAt?: number
    awaitingReply: boolean
    pricedLines: number
    ownerId?: number
    status: string
    spec: number
    quote: number
    activeQuote?: number
    activeProof?: number
    publishedQuote?: number
    emailedQuote?: number
    sampleConfirmed?: number
    nextAt?: number
    currency?: string
    validUntil?: string
    sampleTerms?: Record<string, string>
  }
  events: {
    version: number
    kind: string
    actor: string
    createdAt: number
    content: Record<string, unknown>
  }[]
  snapshot: {
    purpose: string
    receivedAt: number
    files: CaseFile[]
    lines: CaseLine[]
    catalogLinks?: {
      revision: number
      items: { lineId: string; key: string; productId: number; categoryId: number; category: string; version: number }[]
    }
    delivery: Record<string, unknown>
    brief: Record<string, unknown> & {
      reference_item?: { name: string; sku?: string; version: number }
      qty?: CaseLine['qty']
    }
  }
}
const url = '/crm/website-case'
export const readCase = (id: number) =>
  request.get<SalesCase>({ url: url + '/get', params: { id } })

export const postAction = (id: number, data: Record<string, unknown>) =>
  request.post<number>({ url: url + '/action', params: { id }, data })

export const downloadCaseFile = (id: number, fileId: string) =>
  request.download<Blob>({ url: url + '/file', params: { id, fileId } })

export const tasks = (testData?: boolean) =>
  request.get<SalesTask[]>({ url: url + '/tasks', params: { testData } })

export const deliveries = () =>
  request.get<DeliveryStatus[]>({ url: url + '/deliveries' })

export const retryDelivery = ({ locale, reference, kind, token }: DeliveryAlert) =>
  request.post<boolean>({ url: url + '/deliveries/retry', data: { locale, reference, kind, token } })
