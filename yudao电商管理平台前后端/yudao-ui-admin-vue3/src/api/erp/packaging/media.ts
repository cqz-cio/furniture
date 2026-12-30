import request from '@/config/axios'

export interface Asset {
  key: string
  title: string
  rights: string
  thumbnail: string
  width: number
  height: number
  uploaded: string
  creator: number
  uses: number
  archived: boolean
}

export interface LinkResult {
  locale: string
  revision: number
  checked: number
  total: number
  translationTotal?: number
  translations?: { source: string; field: string; reason: string }[]
  issues: { source: string; target: string; fallback: string }[]
}

const base = '/erp/packaging-media'
export const getAssets = (query: string, page: number, archived: boolean) =>
  request.get<{ total: number; rows: Asset[] }>({
    url: base + '/page',
    params: { query, page, archived }
  })

export const uploadAsset = (data: FormData) =>
  request.post<{ key: string; reused: boolean }>({
    url: base + '/upload',
    data,
    headersType: 'multipart/form-data',
    timeout: 30000
  })

export const originalImage = (key: string) =>
  request.download<Blob>({ url: base + '/original', params: { key } })
export const archiveAsset = (key: string, archived: boolean) =>
  request.post<boolean>({ url: base + '/archive', params: { key, archived } })

export const checkLinks = (locale: string) =>
  request.get<LinkResult>({
    url: '/crm/packaging-operations/links',
    params: { locale },
    timeout: 13000
  })
