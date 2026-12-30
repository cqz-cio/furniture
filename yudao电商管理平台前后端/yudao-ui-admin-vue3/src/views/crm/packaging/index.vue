<template>
  <section class="packaging" v-loading="busy">
    <ContentWrap>
      <div class="catalog-top">
        <div class="title">
          <span class="mark"><Icon icon="ep:box" :size="21" /></span>
          <div
          ><h2>中英文站同步</h2
          ><p
          >目录 v{{ catalog.revision }} · {{ activeCount }} 款{{ state?.publicationEnabled ? '已发布' : '在架' }} ·
            {{ catalog.categories.length }} 个分类 · {{ catalog.pairs.length }} 组配件</p
          ></div
          >
        </div>
        <div class="reader-list">
          <span
            v-for="reader in readers"
            :key="reader.name"
            class="reader"
            :class="{ current: reader.current }"
          >
            <i></i>{{ reader.name }} · {{ reader.text }}
          </span>
          <el-button :loading="busy" @click="load">刷新</el-button>
        </div>
      </div>
    </ContentWrap>
    <ContentWrap v-if="state">
      <el-tabs v-model="tab">
        <el-tab-pane label="商品与规格" name="items">
          <div class="controls">
            <el-input
              v-model="query"
              placeholder="搜索商品名、货号或内部标识"
              clearable
              class="text-search"
            >
              <template #prefix><Icon icon="ep:search" /></template>
            </el-input>
            <el-select v-model="filter" placeholder="全部分类" clearable class="filter">
              <el-option
                v-for="c in catalog.categories"
                :key="c.id"
                :label="c.nameZh"
                :value="c.id"
              />
            </el-select>
            <el-select
              v-model="availability"
              placeholder="全部状态"
              clearable
              class="status-select"
            >
              <el-option :label="state?.publicationEnabled ? '已发布' : '在架'" value="on" />
              <el-option :label="state?.publicationEnabled ? '未发布' : '已下架'" value="off" />
            </el-select>
            <span class="grow"></span>
            <el-button
              v-if="mayEdit"
              type="primary"
              :disabled="!catalog.categories.length"
              @click="editItem()"
            >新增商品</el-button
            >
          </div>
          <el-table :data="items" row-key="id" empty-text="没有符合条件的商品">
            <el-table-column label="商品 / 货号" min-width="230">
              <template #default="{ row }">
                <div class="product-name">
                  <img v-if="image(row.image)" :src="image(row.image)" alt="" />
                  <div
                  ><b>{{ row.nameZh }}</b
                  ><small>{{ row.sku || '货号待补' }} · ERP #{{ row.id }}</small></div
                  >
                </div>
              </template>
            </el-table-column>
            <el-table-column label="分类" min-width="114">
              <template #default="{ row }">{{ groups.get(row.categoryId)?.nameZh }}</template>
            </el-table-column>
            <el-table-column label="材质与规格" min-width="176">
              <template #default="{ row }"
              >{{ [row.materialZh, row.capacity].filter(Boolean).join(' · ')
              }}<small>{{ row.sizeZh || '尺寸待确认' }}</small></template
              >
            </el-table-column>
            <el-table-column label="箱规" min-width="96">
              <template #default="{ row }"
              >{{ row.pack ? row.pack + ' 件/箱' : '待确认'
              }}<small>规格 v{{ row.version }}</small></template
              >
            </el-table-column>
            <el-table-column label="配件" min-width="92">
              <template #default="{ row }">
                <el-button
                  v-if="related(row.id).length"
                  link
                  type="primary"
                  @click="showPairs(row.id)"
                >{{ related(row.id).length }} 组关联</el-button
                >
                <span v-else class="subtle">—</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="106">
              <template #default="{ row }">
                <el-tag :type="online(row) ? 'success' : 'info'" effect="light" round>{{
                  status(row)
                }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" fixed="right" min-width="168">
              <template #default="{ row }">
                <el-button link type="primary" @click="editItem(row)">{{
                  mayEdit ? '编辑' : '查看'
                }}</el-button>
                <template v-if="online(row)">
                  <a v-if="productUrl(row, 'zh-CN')" :href="productUrl(row, 'zh-CN')" target="_blank" rel="noopener noreferrer">中文</a>
                  <small v-else>中文地址未配置</small>
                  <a v-if="productUrl(row, 'en')" :href="productUrl(row, 'en')" target="_blank" rel="noopener noreferrer">EN</a>
                  <small v-else>EN地址未配置</small>
                </template>
                <el-button
                  v-if="mayEdit && groups.get(row.categoryId)?.enabled"
                  link
                  :type="row.enabled ? 'danger' : 'primary'"
                  @click="toggle('item', row)"
                >{{ row.enabled ? '停用' : '启用' }}</el-button
                >
              </template>
            </el-table-column>
          </el-table>
          <p class="foot"
          >共 {{ items.length }} 款 · 箱规用于件数换算，起订量与价格由业务员按询盘确认。</p
          >
        </el-tab-pane>
        <el-tab-pane label="产品分类" name="categories">
          <div class="controls"
          ><p class="grow">分类名称和排序同步到导航、列表及定制表单。</p>
            <el-button v-if="mayEdit" type="primary" @click="editCategory()"
            >新增分类</el-button
            ></div
          >
          <el-table :data="catalog.categories" row-key="id">
            <el-table-column prop="sort" label="排序" width="85" />
            <el-table-column label="分类" min-width="164"
            ><template #default="{ row }"
            ><b>{{ row.nameZh }}</b
            ><small>{{ row.nameEn }}</small></template
            ></el-table-column
            >
            <el-table-column label="网址" min-width="216"
            ><template #default="{ row }">/products/{{ row.slug }}/</template></el-table-column
            >
            <el-table-column label="商品数" width="98"
            ><template #default="{ row }">{{ categoryCount(row.id) }}</template></el-table-column
            >
            <el-table-column label="状态" width="110"
            ><template #default="{ row }"
            ><el-tag round :type="row.enabled ? 'success' : 'info'">{{
              row.enabled ? '启用' : '已停用'
            }}</el-tag></template
            ></el-table-column
            >
            <el-table-column label="操作" width="160"
            ><template #default="{ row }">
              <el-button link type="primary" @click="editCategory(row)">{{
                mayEdit ? '编辑' : '查看'
              }}</el-button>
              <el-button
                v-if="mayEdit"
                link
                :type="row.enabled ? 'danger' : 'primary'"
                @click="toggle('category', row)"
              >{{ row.enabled ? '停用' : '启用' }}</el-button
              >
            </template></el-table-column
            >
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="配件关系" name="pairs">
          <div class="controls">
            <el-select
              v-model="pairFilter"
              class="text-search"
              clearable
              filterable
              placeholder="全部商品"
            >
              <el-option v-for="p in catalog.items" :key="p.id" :label="p.nameZh" :value="p.id" />
            </el-select>
            <p class="grow">配件单独询价。核实后若任一规格变更，自动转回推荐。</p>
            <el-button v-if="mayEdit" type="primary" @click="editPair()">添加推荐</el-button>
          </div>
          <el-table :data="pairs" row-key="aKey" empty-text="没有配件关系">
            <el-table-column
              v-for="side in sides"
              :key="side.key"
              :label="side.label"
              min-width="222"
            >
              <template #default="{ row }">
                <b>{{ byId.get(row[side.key])?.nameZh }}</b>
                <small
                >{{ byId.get(row[side.key])?.sku || '货号待补' }} · 规格 v{{
                  byId.get(row[side.key])?.version
                }}</small
                >
              </template>
            </el-table-column>
            <el-table-column label="适配状态" min-width="150">
              <template #default="{ row }">
                <el-tag :type="row.confirmed ? 'success' : 'warning'" round>{{
                  row.confirmed ? '已确认兼容' : '推荐 · 待核实'
                }}</el-tag>
                <small v-if="row.evidence">{{ row.evidence }}</small>
              </template>
            </el-table-column>
            <el-table-column label="操作" min-width="174" v-if="mayEdit || mayVerify">
              <template #default="{ row }">
                <el-button
                  v-if="!row.confirmed && mayVerify"
                  link
                  type="primary"
                  :disabled="!pairActive(row)"
                  @click="editPair(row)"
                >核实适配</el-button
                >
                <el-button
                  v-if="row.confirmed && mayEdit"
                  link
                  type="primary"
                  @click="withdrawPair(row, false)"
                >转回推荐</el-button
                >
                <el-button v-if="mayEdit" link type="danger" @click="withdrawPair(row, true)"
                >解除关联</el-button
                >
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="变更记录" name="history">
          <p class="foot">最近 20 次保存 · 仅展示本租户</p>
          <el-table :data="state.history" row-key="revision">
            <el-table-column label="目录版本" width="104"
            ><template #default="{ row }">v{{ row.revision }}</template></el-table-column
            >
            <el-table-column label="操作" width="160"
            ><template #default="{ row }">{{
              actionName(row.operation)
            }}</template></el-table-column
            >
            <el-table-column label="变更对象" min-width="226"
            ><template #default="{ row }">{{
              historyName(row.objectKey)
            }}</template></el-table-column
            >
            <el-table-column label="操作人" width="132"
            ><template #default="{ row }">账号 #{{ row.actor }}</template></el-table-column
            >
            <el-table-column label="时间" width="205"
            ><template #default="{ row }">{{
              new Date(row.createdAt).toLocaleString('zh-CN', { hour12: false })
            }}</template></el-table-column
            >
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </ContentWrap>
    <el-empty v-else-if="!busy" description="商品库暂时不可用，请刷新重试" />
    <CatalogEditor
      v-if="state"
      ref="editor"
      :state="state"
      :may-edit="mayEdit"
      :may-verify="mayVerify"
      :busy="busy"
      @save="save"
    />
  </section>
</template>
<script setup lang="ts">
import { previewImage, storefrontUrl } from '../packaging/previewOrigin'
import { ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import { getCatalog, saveCatalog } from '@/api/erp/packaging'
import type { Item, Category, Pair, CatalogState, Action } from '@/api/erp/packaging'
import CatalogEditor from './CatalogEditor.vue'

defineOptions({ name: 'CrmPackaging' })
const productUrl = (item: Item, locale: string) =>
  storefrontUrl(locale, !!state.value?.publicationEnabled, '/products/' + item.slug + '/')
const image = (key: string) => state.value?.publicationEnabled
  ? state.value.imagePreviews[key]
  : previewImage(key)
const mayEdit = checkPermi(['erp:packaging:update'])
const mayVerify = checkPermi(['erp:packaging:verify'])
const message = useMessage()
const route = useRoute()
const tab = ref('items')
const query = ref('')
const filter = ref<number>()
const availability = ref('')
const pairFilter = ref<number>()
const editor = ref<InstanceType<typeof CatalogEditor>>()
const state = ref<CatalogState>()
const busy = ref(false)
const catalog = computed(
  () => state.value?.catalog ?? { revision: 0, items: [], categories: [], pairs: [] }
)
const groups = computed(() => new Map(catalog.value.categories.map((c) => [c.id, c])))
const byId = computed(() => new Map(catalog.value.items.map((p) => [p.id, p])))
const sides = [
  { key: 'a', label: '关联商品 A' },
  { key: 'b', label: '关联商品 B' }
]
const online = (p?: Item) => !!(p?.enabled && groups.value.get(p.categoryId)?.enabled &&
  (!state.value?.publicationEnabled || state.value.publishedIds.includes(p.id)))
const status = (p: Item) =>
  !groups.value.get(p.categoryId)?.enabled ? '分类停用' : !p.enabled ? '已停用'
    : !state.value?.publicationEnabled ? '在架' : online(p) ? '已发布' : '未发布'
const activeCount = computed(() => catalog.value.items.filter(online).length)
const items = computed(() =>
  catalog.value.items.filter(
    (p) =>
      (!filter.value || p.categoryId === filter.value) &&
      (!availability.value || online(p) === (availability.value === 'on')) &&
      [p.nameZh, p.nameEn, p.sku, p.key, '#' + p.id]
        .join(' ')
        .toLowerCase()
        .includes(query.value.trim().toLowerCase())
  )
)
const categoryCount = (id: number) => catalog.value.items.filter((p) => p.categoryId === id).length
const related = (id: number) => catalog.value.pairs.filter((p) => p.a === id || p.b === id)
const pairs = computed(() =>
  (pairFilter.value ? related(pairFilter.value) : catalog.value.pairs).map((p) => ({
    ...p,
    aKey: p.a + '-' + p.b
  }))
)
const pairActive = (p: Pair) => online(byId.value.get(p.a)) && online(byId.value.get(p.b))
const showPairs = (id: number) => {
  pairFilter.value = id
  tab.value = 'pairs'
}
const actionName = (op: CatalogState['history'][number]['operation']) =>
  ({
    category: '保存分类',
    item: '保存商品',
    recommend: '设置推荐',
    confirm: '确认兼容',
    remove: '解除关联',
    publish: '发布商品',
    offline: '下架商品',
    invalidate: '自动下架'
  })[op]
const historyName = (key: string) => {
  if (key.includes('/'))
    return key
      .split('/')
      .map((id) => byId.value.get(Number(id))?.nameZh || id)
      .join(' / ')
  return (
    catalog.value.items.find((p) => p.key === key)?.nameZh ||
    catalog.value.categories.find((c) => c.slug === key)?.nameZh ||
    key
  )
}
const now = ref(Date.now())
const readers = computed(() =>
  ['zh-CN', 'en'].map((locale) => {
    const reader = state.value?.readers.find((r) => r.locale === locale)
    const name = locale === 'en' ? '英文站' : '中文站'
    if (!reader) return { name, current: false, text: '尚未连接' }
    const stale = now.value - reader.lastSeen > 90000
    const current = !stale && reader.revision === catalog.value.revision
    return {
      name,
      current,
      text: stale
        ? '连接待检查'
        : current
          ? '已同步 v' + reader.revision
          : '待同步 · v' + reader.revision
    }
  })
)

let timer: ReturnType<typeof setInterval>
let polling = false
const load = async () => {
  if (busy.value) return
  busy.value = true
  try {
    state.value = await getCatalog()
    now.value = Date.now()
  } finally {
    busy.value = false
  }
}
const save = async (op: Action, row: Item | Category | Pair, revision: number) => {
  if (busy.value) return
  busy.value = true
  try {
    if (op === 'item' && 'sku' in row && state.value?.publicationEnabled && online(byId.value.get(row.id)) && row.enabled) {
      const ok = await ElMessageBox.confirm(
        '保存改动会从中英文站撤下当前版本，新规格须重新审核和发布。已有询盘不受影响。',
        '更新已发布商品', { confirmButtonText: '保存并下架', cancelButtonText: '取消' }
      ).catch(() => false)
      if (!ok) return
    }
    const next = await saveCatalog(revision, op, row)
    editor.value?.close()
    message.success('ERP 已保存至 v' + next + '，等待网站同步')
    state.value = await getCatalog()
  } finally {
    busy.value = false
  }
}
const editItem = (item?: Item) => editor.value?.editItem(item)
const editCategory = (category?: Category) => editor.value?.editCategory(category)
const editPair = (pair?: Pair) => editor.value?.editPair(pair, pairFilter.value)
const toggle = async (op: 'category' | 'item', row: Category | Item) => {
  const before = catalog.value.revision
  const verb = row.enabled ? '停用' : '启用'
  const detail =
    op === 'category'
      ? '将影响分类下 ' + categoryCount(row.id) + ' 款商品，重新启用后需要重新核对。'
      : state.value?.publicationEnabled ? '启用不会自动发布，停用将撤下商品。' : ''
  const accepted = await ElMessageBox.confirm(
    '确认' + verb + '「' + row.nameZh + '」？' + detail + '已核实的配件需重新确认。',
    '调整启用状态',
    { type: 'warning', confirmButtonText: verb, cancelButtonText: '取消' }
  ).then(
    () => true,
    () => false
  )
  if (accepted)
    await save(
      op,
      'key' in row
        ? { ...row, pack: row.pack ?? null, enabled: !row.enabled }
        : { ...row, enabled: !row.enabled },
      before
    )
}
const withdrawPair = async (pair: Pair, remove: boolean) => {
  const before = catalog.value.revision
  const accepted = await ElMessageBox.confirm(
    remove ? '两款商品将不再互相推荐。' : '取消已核实状态，商品页将仅展示推荐关系。',
    '调整配件关系',
    { type: 'warning', confirmButtonText: '确定', cancelButtonText: '取消' }
  ).then(
    () => true,
    () => false
  )
  if (accepted) await save(remove ? 'remove' : 'recommend', pair, before)
}
onMounted(async () => {
  timer = setInterval(async () => {
    now.value = Date.now()
    if (document.hidden || busy.value || polling || !state.value) return
    const original = state.value
    polling = true
    try {
      const latest = await getCatalog()
      if (!busy.value && original === state.value) {
        // An open editor keeps its own revision, so a refresh cannot silently overwrite a newer edit.
        if (latest.catalog.revision !== original.catalog.revision) {
          state.value = latest
        } else {
          original.readers = latest.readers
        }
      }
    } finally {
      polling = false
    }
  }, 8000)
  await load()
  if (route.query.productId) {
    const selected = byId.value.get(Number(route.query.productId))
    if (selected) {
      query.value = selected.key
      await nextTick()
      editItem(selected)
    }
  }
})
onBeforeUnmount(() => clearInterval(timer))
</script>
<style scoped lang="scss">
.packaging {
  .catalog-top,
  .title,
  .reader-list,
  .controls,
  .product-name,
  .reader {
    display: flex;
    align-items: center;
    gap: 12px;
  }
  .catalog-top,
  .controls,
  .reader-list {
    flex-wrap: wrap;
  }
  .catalog-top {
    justify-content: space-between;
    gap: 18px;
  }
  .mark {
    display: grid;
    place-items: center;
    background: var(--el-color-primary-light-9);
    color: var(--el-color-primary);
    width: 42px;
    height: 42px;
    border-radius: 12px;
  }
  h2 {
    margin: 0 0 4px;
    font-size: 19px;
    font-weight: 650;
  }
  small,
  p,
  .subtle {
    font-size: 13px;
    color: var(--el-text-color-secondary);
    line-height: 1.6;
    margin: 0;
  }
  small {
    display: block;
    font-size: 12px;
    overflow-wrap: anywhere;
  }
  .reader {
    gap: 7px;
    font-size: 13px;
    color: var(--el-text-color-regular);
  }
  .reader > i {
    background: var(--el-color-warning);
    width: 7px;
    height: 7px;
    border-radius: 50%;
  }
  .reader.current > i {
    background: var(--el-color-success);
  }
  .controls {
    margin: 2px 0 18px;
    gap: 10px;
  }
  .grow {
    flex: 1;
  }
  .text-search {
    width: 286px;
  }
  .filter {
    width: 158px;
  }
  .status-select {
    width: 122px;
  }
  .product-name img {
    width: 54px;
    height: 44px;
    background: #fff;
    object-fit: contain;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 7px;
  }
  b {
    color: var(--el-text-color-primary);
    font-size: 14px;
    font-weight: 600;
    overflow-wrap: anywhere;
  }
  .foot {
    margin: 14px 0 2px;
  }
  a {
    color: var(--el-color-primary);
    font-size: 13px;
    margin: 0 7px;
    white-space: nowrap;
  }
  a:hover {
    text-decoration: underline;
  }
  :deep(.el-table .cell) {
    overflow-wrap: anywhere;
  }
  :deep(.el-table .el-button + .el-button) {
    margin-left: 10px;
  }
}
</style>
