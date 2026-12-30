import request from '@/config/axios'

export interface Category {
  id: number
  slug: string
  nameZh: string
  nameEn: string
  introZh: string
  introEn: string
  scene: string
  sort: number
  enabled: boolean
}

export interface Item {
  id: number
  key: string
  slug: string
  sku: string
  categoryId: number
  version: number
  nameZh: string
  nameEn: string
  materialZh: string
  materialEn: string
  sizeZh: string
  sizeEn: string
  capacity: string
  pack?: number | null
  descriptionZh: string
  descriptionEn: string
  image: string
  source: string
  page: number
  sort: number
  enabled: boolean
}

export interface Pair {
  a: number
  b: number
  versionA: number
  versionB: number
  confirmed: boolean
  evidence?: string
}
export type Action = 'category' | 'item' | 'confirm' | 'recommend' | 'remove'
export interface CatalogState {
  publicationEnabled: boolean
  publishedIds: number[]
  imagePreviews: Record<string, string>
  catalog: { revision: number; items: Item[]; categories: Category[]; pairs: Pair[] }
  readers: { locale: string; revision: number; lastSeen: number }[]
  history: {
    revision: number
    operation: Action | 'publish' | 'offline' | 'invalidate'
    objectKey: string
    actor: number
    createdAt: number
  }[]
  images: string[]
  scenes: string[]
  sources: string[]
}
const url = '/erp/packaging-catalog'
export const getCatalog = () => request.get<CatalogState>({ url: url + '/state' })
export const saveCatalog = (revision: number, operation: Action, data: Item | Category | Pair) =>
  request.put<number>({
    url: url + (operation === 'confirm' ? '/confirm' : '/change'),
    data: { revision, operation, data }
  })
