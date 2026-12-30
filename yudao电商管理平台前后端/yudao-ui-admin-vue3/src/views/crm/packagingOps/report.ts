import type { Attribution, Inquiry, Reader, ReviewFile } from '@/api/erp/packaging/operations'
import type { Item } from '@/api/erp/packaging'

export const labels: Record<string, string> = {
  quote: '目录询价',
  samples: '样品申请',
  custom: '定制包装',
  sales_question: '联系销售',
  documentation: '索取资料'
}
export const stamp = (t: number) => new Date(t).toISOString().slice(0, 10)
export const siteName = (ln: string) =>
  ln === 'zh-CN' ? '中文站' : ln === 'en' ? '英文站' : '中英文站'
export const pct = (a: number, b: number) => (b ? Number(((a / b) * 100).toFixed(1)) + '%' : '—')
export const fmt = (n?: number | null) => (n == null ? '—' : n.toLocaleString('en-US'))
export const pending = (x: Inquiry) =>
  !!x.ownerId &&
  !x.outcome &&
  x.status !== 'closed' &&
  (x.awaiting || (!x.publications && x.firstReplyMs == null))
export const unassigned = (x: Inquiry) => !x.ownerId && !x.outcome && x.status !== 'closed'
export const progress = (x: Inquiry): string => {
  if (x.outcome === 'won') return '已成交'
  if (x.outcome === 'lost') return '未成交'
  if (!x.linked) return '待同步'
  if (x.status === 'closed') return '已关闭'
  if (unassigned(x)) return '待分派'
  if (pending(x)) return x.awaiting ? '客户追问' : '待回复'
  return x.publications ? '已报价' : '已回复'
}
export const statusClass = (name: string) =>
  ['已成交', '已发布', '已回复', '审核通过', '已接收'].includes(name)
    ? 'teal'
    : ['已退回', '已到期', '已失效', '投递失败'].includes(name)
      ? 'red'
      : ['已报价', '待提交'].includes(name)
        ? 'blue'
        : [
              '待分派',
              '待同步',
              '待回复',
              '客户追问',
              '待审核',
              '临近到期',
              '待补凭证',
              '待重试'
            ].includes(name)
          ? 'amber'
          : ''
export const fileState = (f: ReviewFile, day: string) => {
  if (['published', 'pending', 'approved'].includes(f.state)) {
    if (f.due < day) return '已到期'
    if (!f.current) return '已失效'
    if (f.state === 'published' && Date.parse(f.due) - Date.parse(day) <= 7 * 86400000)
      return '临近到期'
  }
  return (
    (
      {
        published: '已发布',
        pending: '待审核',
        approved: '审核通过',
        offline: '已下架',
        returned: '已退回',
        replaced: '已替换'
      } as Record<string, string>
    )[f.state] || '未发布'
  )
}
export const visible = (f: ReviewFile, day: string) =>
  ['已发布', '临近到期'].includes(fileState(f, day))
// Amounts come from immutable DECIMAL(34,4) outcomes. Never add unlike currencies.
export function money(items: Inquiry[]) {
  const byUnit = new Map<string, bigint>()
  for (const x of items) {
    if (x.outcome !== 'won' || !x.currency || !x.amount || !/^\d+(\.\d{1,4})?$/.test(x.amount))
      continue
    const [a, z = ''] = x.amount.split('.')
    byUnit.set(x.currency, (byUnit.get(x.currency) || BigInt(0)) + BigInt(a + z.padEnd(4, '0')))
  }
  if (!byUnit.size) return items.some((x) => x.outcome === 'won') ? '待核对' : '—'
  return [...byUnit.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([code, cents]) => {
      const n = cents.toString().padStart(5, '0')
      const fraction = n.slice(-4).replace(/0+$/, '')
      return (
        (code === 'USD' ? '$' : code + ' ') +
        BigInt(n.slice(0, -4)).toLocaleString('en-US') +
        (fraction ? '.' + fraction.padEnd(2, '0') : '')
      )
    })
    .join(' / ')
}
export const summarize = (list: Inquiry[]) => {
  const n = list.length,
    q = list.filter((x) => x.publications > 0).length,
    w = list.filter((x) => x.outcome === 'won').length
  const first = list.filter((x) => x.firstReplyMs != null)
  const minutes = first.length
    ? Math.round(first.reduce((v, x) => v + (x.firstReplyMs || 0), 0) / first.length / 60000)
    : null
  return {
    n,
    q,
    w,
    replies: first.length,
    linked: list.filter((x) => x.linked).length,
    quoted: pct(q, n),
    won: pct(w, n),
    amount: money(list),
    first: minutes === null ? '—' : minutes === 0 ? '< 1 分钟' : fmt(minutes) + ' 分钟',
    published: list.reduce((v, x) => v + x.publications, 0)
  }
}
function name(x: Attribution) {
  if (x.source) {
    const paid = ['cpc', 'ppc', 'ads', 'paid', 'paid-search', 'paid_search'].includes(
      x.medium || ''
    )
    if (x.source === 'google' && paid) return 'Google 广告'
    if (x.source === 'google' && x.medium === 'organic') return 'Google 自然搜索'
    if (x.source === 'trade-show') return '展会推广'
    return x.source + (x.medium ? ' / ' + x.medium : '')
  }
  return (
    (
      {
        google: 'Google 引荐',
        bing: 'Bing 引荐',
        duckduckgo: 'DuckDuckGo 引荐',
        referral: '外部引荐',
        direct: '直接或来源不明'
      } as Record<string, string>
    )[x.channel] || '未记录来源'
  )
}
export function channelRows(sites: Reader[], items: Inquiry[], complete: boolean, bySite = false) {
  const buckets = new Map<
    string,
    { name: string; unknown: boolean; visitors: number; list: Inquiry[]; touches: Map<string, Attribution> }
  >()
  function bucket(x: Attribution, locale: string) {
    const label = name(x)
    const k = bySite ? siteName(locale) + ' · ' + label : label
    if (!buckets.has(k))
      buckets.set(k, { name: k, unknown: label === '未记录来源', visitors: 0, list: [], touches: new Map() })
    const b = buckets.get(k)!
    b.touches.set(JSON.stringify([x.source, x.medium, x.campaign, x.landing]), x)
    return b
  }
  const sources = new Map<string, Attribution>()
  for (const site of sites) {
    for (const row of site.traffic) bucket(row, site.locale).visitors += row.visitors
    for (const row of site.sources) sources.set(site.locale + row.reference, row)
  }
  for (const x of items)
    bucket(sources.get(x.locale + x.reference) || { ...x, channel: 'unknown' }, x.locale).list.push(x)
  return [...buckets.values()]
    .map((b) => ({
      ...b,
      ...summarize(b.list),
      uv: complete && !b.unknown ? b.visitors : null
    }))
    .sort((a, b) => b.n - a.n || b.visitors - a.visitors)
}
export function productRows(sites: Reader[], items: Inquiry[], catalog: Item[], complete: boolean) {
  return catalog
    .map((p) => {
      const list = items.filter((x) => x.items.includes(p.key))
      const pv = sites
        .flatMap((t) => t.items)
        .filter((v) => v.item === p.key)
        .reduce((a, x) => a + x.pv, 0)
      return { p, list, pv: complete ? pv : null, ...summarize(list) }
    })
    .sort((a, b) => b.n - a.n || (b.pv || 0) - (a.pv || 0))
}
export type Channel = ReturnType<typeof channelRows>[number]
export const shortDate = (day: string) => day.slice(5).replace('-', '/')
export const owner = (x: Inquiry) => (x.ownerId ? x.agent || '业务员 #' + x.ownerId : '未分派')
export const humanTime = (ms: number) => new Date(ms).toISOString().slice(5, 16).replace('T', ' ')
export const isRetry = (x: { state: string; token?: number }) =>
  ['blocked', 'retry'].includes(x.state) && !!x.token
