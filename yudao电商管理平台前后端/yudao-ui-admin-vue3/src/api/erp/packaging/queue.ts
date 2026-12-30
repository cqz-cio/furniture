import request from '@/config/axios'

export interface Ticket {
  id: number
  locale: string
  kind: string
  title: string
  stage: string
  owner?: number
  name?: string
  due?: string
  revision: number
  seen: string
  checked: string
  present: boolean
  mine: boolean
}
export interface Board {
  rows: Ticket[]
  users: { id: number; name: string }[]
  supervisor: boolean
  mayClaim: boolean
  mayVerify: boolean
  warnings: string[]
}
export interface Step {
  action: string
  actor: string
  time: string
  note: string
}
export interface Incoming {
  id: number
  received: string
  sender: string
  subject: string
  body: string
  reason: string
}
export interface Messages {
  locale: string
  total: number
  rows: Incoming[]
}
const api = '/crm/packaging-operations'
export const board = () => request.get<Board>({ url: api + '/issues' })
export const inspect = () => request.post<Board>({ url: api + '/issues/inspect', timeout: 48000 })
export const historyOf = (id: number) =>
  request.get<Step[]>({ url: api + '/issues/history', params: { id } })
export const updateIssue = (data: {
  id: number
  revision: number
  action: string
  due?: string
  owner?: number
  note: string
}) => request.post<Board>({ url: api + '/issues/update', timeout: 48000, data })
export const incoming = (locale: string) =>
  request.get<Messages>({ url: api + '/inbox', params: { locale } })
export const resolveMail = (data: {
  id: number
  locale: string
  action: string
  reference: string
  note: string
}) => request.post<Messages>({ url: api + '/inbox', data })
