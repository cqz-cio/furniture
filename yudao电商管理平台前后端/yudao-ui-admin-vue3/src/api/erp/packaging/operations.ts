import request from '@/config/axios'

export interface Attribution {
  channel: string
  source?: string
  medium?: string
  campaign?: string
  landing?: string
}
export interface Inquiry {
  id: number
  reference: string
  locale: string
  received: number
  ownerId: number
  agent?: string
  purpose: string
  status: string
  linked: boolean
  awaiting: boolean
  items: string[]
  publications: number
  firstReplyMs?: number | null
  outcome?: string
  currency?: string
  amount?: string
  source?: string
  medium?: string
  campaign?: string
  landing?: string
}
export interface Mail {
  reference: string
  kind: string
  state: string
  created: number
  attempts: number
  error?: string
  sent?: number
  token?: number
}
export interface Reader {
  locale: string
  start: string
  since: number
  offline?: boolean
  trend: { day: string; pv: number }[]
  traffic: (Attribution & { visitors: number; pv: number })[]
  items: { item: string; pv: number }[]
  sources: (Attribution & { reference: string })[]
  mail: Mail[]
}
export interface Report {
  start: string
  end: string
  inquiries: Inquiry[]
  sites: Reader[]
}
export interface ReviewFile {
  id: number
  series: string
  version: number
  kind: string
  item: string
  specVersion: number
  titleZh: string
  titleEn: string
  locale: string
  due: string
  state: string
  reason: string
  actor: number
  size: number
  digest: string
  current: boolean
  latest: boolean
}
export interface Evidence {
  productId: number
  specVersion: number
  image: string
  rights: string
  supply: string
  revision: number
  actor: number
  updated: string
  state: string
}
export interface ReviewEvent {
  stamp: string
  version: number
  action: string
  note: string
  actor: number
}
export interface Release {
  productId: number
  version: number
  sku: string
  image: string
  evidenceRevision: number
  revision: number
  actor: number
  stamp: string
}
export interface PublicationCheck {
  productId: number
  version: number
  blockers: string[]
  warnings: string[]
  mediaRights: string
}
export interface ReviewState {
  followUps?: FollowUp[]
  checks?: PublicationCheck[]
  publicationEnabled: boolean
  releases: Release[]
  evidence: Evidence[]
  files: ReviewFile[]
}
const base = '/erp/packaging-operations'
export const overview = (days: number) =>
  request.get<Report>({ url: '/crm/packaging-operations/report', params: { days }, timeout: 16000 })
export const releaseProduct = (data: {
  productId: number
  specVersion: number
  sku: string
  image: string
  catalogRevision: number
  evidenceRevision: number
  action: 'publish' | 'offline'
}) => request.post<number>({ url: base + '/publication', data })

export const reviews = () => request.get<ReviewState>({ url: base + '/state' })
export const history = (type: string, id: number) =>
  request.get<ReviewEvent[]>({ url: base + '/history', params: { type, id } })
export const reviewCopy = (id: number) =>
  request.download<Blob>({ url: base + '/copy', params: { id } })
export const submitFile = (data: FormData) =>
  request.post<number>({
    url: base + '/submit',
    data,
    headersType: 'multipart/form-data',
    timeout: 30000
  })
export const transition = (f: ReviewFile, action: string, reason: string) =>
  request.post<boolean>({
    url: base + '/transition',
    data: { id: f.id, expected: f.state, action, reason }
  })
export const evidenceAction = (data: {
  productId: number
  specVersion: number
  image: string
  revision: number
  action: string
  rights: string
  supply: string
  note: string
}) =>
  request.post<boolean>({
    url: base + (data.action === 'submit' ? '/evidence' : '/verify'),
    data
  })

export interface FollowUp {
  eventId: number
  type: 'item' | 'file'
  id: number
  version: number
  action: 'claim' | 'submit' | 'return' | 'verify'
  owner: number
  name?: string
  mine: boolean
  due: string
  note: string
  actor: number
  stamp: string
}
export const followHistory = (type: FollowUp['type'], id: number) =>
  request.get<FollowUp[]>({ url: base + '/follow-up', params: { type, id } })
export const updateFollowUp = (data: Pick<FollowUp, 'type' | 'id' | 'version' | 'action' | 'note'> & {
  previous: number
  due?: string
}) =>
  request.post<boolean>({
    url: base + '/follow-up' + (['verify', 'return'].includes(data.action) ? '/review' : ''),
    data
  })
