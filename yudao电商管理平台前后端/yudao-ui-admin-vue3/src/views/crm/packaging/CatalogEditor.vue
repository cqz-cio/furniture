<template>
  <el-drawer
    v-model="open"
    :title="title"
    :size="'min(680px, 96vw)'"
    destroy-on-close
    :close-on-click-modal="false"
    :show-close="!busy"
    :close-on-press-escape="!busy"
  >
    <el-form
      label-position="top"
      :disabled="busy || !canSave"
      class="edit-form"
      @submit.prevent="submit"
    >
      <template v-if="item">
        <div class="version" v-if="item.id"
        >ERP 货品 #{{ item.id }} · 规格 v{{ item.version }} · {{ item.sku || '货号待补' }}</div
        >
        <div class="fields">
          <el-form-item label="中文品名" required
          ><el-input v-model="item.nameZh" maxlength="255"
          /></el-form-item>
          <el-form-item label="英文品名" required
          ><el-input v-model="item.nameEn" maxlength="255"
          /></el-form-item>
          <el-form-item label="所属分类" required>
            <el-select v-model="item.categoryId" placeholder="请选择分类">
              <el-option
                v-for="c in state.catalog.categories"
                :key="c.id"
                :label="c.nameZh + (c.enabled ? '' : '（已停用）')"
                :value="c.id"
                :disabled="!c.enabled"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="公开货号"
          ><el-input v-model="item.sku" placeholder="未确认时留空" maxlength="64"
          /></el-form-item>
          <el-form-item label="中文材质" required
          ><el-input v-model="item.materialZh" maxlength="96"
          /></el-form-item>
          <el-form-item label="英文材质" required
          ><el-input v-model="item.materialEn" maxlength="96"
          /></el-form-item>
          <el-form-item label="中文尺寸"
          ><el-input v-model="item.sizeZh" maxlength="255" placeholder="含单位"
          /></el-form-item>
          <el-form-item label="英文尺寸"
          ><el-input v-model="item.sizeEn" maxlength="255" placeholder="含单位"
          /></el-form-item>
          <el-form-item label="容量"
          ><el-input v-model="item.capacity" placeholder="例如 500 mL" maxlength="64"
          /></el-form-item>
          <el-form-item label="每箱件数"
          ><el-input v-model="pack" inputmode="numeric" placeholder="未知时留空" maxlength="9"
          ><template #append>件 / 箱</template></el-input
          ></el-form-item
          >
        </div>
        <el-form-item label="中文说明" required
        ><el-input v-model="item.descriptionZh" type="textarea" :rows="2" maxlength="1200"
        /></el-form-item>
        <el-form-item label="英文说明" required
        ><el-input v-model="item.descriptionEn" type="textarea" :rows="3" maxlength="1200"
        /></el-form-item>
        <div class="fields">
          <el-form-item label="目录图片" required>
            <div v-if="state.publicationEnabled" class="pk-selected">
              <img v-if="selectedImage" :src="selectedImage" alt="所选商品图" />
              <el-button v-if="mayEdit" @click="picker = true">{{ item.image ? '更换图片' : '从素材库选图' }}</el-button>
              <span v-else-if="!selectedImage">暂无预览</span>
            </div>
            <el-select v-else v-model="item.image" placeholder="选择已有目录图">
              <el-option
                v-for="key in state.images"
                :key="key"
                :value="key"
                :label="imageLabel(key)"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="排序"
          ><el-input-number v-model="item.sort" :min="0" :max="99999" :precision="0"
          /></el-form-item>
          <el-form-item label="来源目录" required>
            <el-select v-model="item.source" placeholder="选择资料来源">
              <el-option
                v-for="key in state.sources"
                :key="key"
                :value="key"
                :label="sourceNames[key] || key"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="来源页码" required
          ><el-input-number v-model="item.page" :min="1" :max="100000" :precision="0"
          /></el-form-item>
          <el-form-item label="站点商品标识" required
          ><el-input
            v-model="item.key"
            :disabled="!!item.id"
            maxlength="60"
            placeholder="英文小写开头，创建后固定"
          /></el-form-item>
          <el-form-item label="商品网址标识" required
          ><el-input
            v-model="item.slug"
            :disabled="!!item.id"
            maxlength="128"
            placeholder="如 kp-b101-kraft-salad-bowl"
          /></el-form-item>
        </div>
        <el-form-item label="网站展示"
        ><el-switch v-model="item.enabled" active-text="启用" inactive-text="停用"
        /></el-form-item>
        <p
        >箱规仅用于换算。缺货号不能发布。换图或修改规格将自动下架，需重新审核并确认搭配。</p
        >
      </template>
      <template v-else-if="category">
        <div class="fields">
          <el-form-item label="中文分类名" required
          ><el-input v-model="category.nameZh" maxlength="128"
          /></el-form-item>
          <el-form-item label="英文分类名" required
          ><el-input v-model="category.nameEn" maxlength="128"
          /></el-form-item>
          <el-form-item label="分类网址标识" required
          ><el-input
            v-model="category.slug"
            :disabled="!!category.id"
            placeholder="如 cups-lids，创建后固定"
            maxlength="60"
          /></el-form-item>
          <el-form-item label="首页分类图片" required>
            <el-select v-model="category.scene">
              <el-option
                v-for="scene in state.scenes"
                :key="scene"
                :label="sceneNames[scene] || scene"
                :value="scene"
              />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="分类说明 · 中文"
        ><el-input v-model="category.introZh" type="textarea" :rows="3" maxlength="512"
        /></el-form-item>
        <el-form-item label="分类说明 · 英文"
        ><el-input v-model="category.introEn" type="textarea" :rows="3" maxlength="512"
        /></el-form-item>
        <el-form-item label="排序"
        ><el-input-number v-model="category.sort" :min="0" :max="99999" :precision="0"
        /></el-form-item>
        <el-form-item label="状态"
        ><el-switch v-model="category.enabled" active-text="启用" inactive-text="停用"
        /></el-form-item>
        <p>停用后该分类和对应商品会一起隐藏，启停分类会更新关联商品的规格版本。</p>
      </template>
      <template v-else-if="pair">
        <el-form-item
          v-for="(side, n) in sides"
          :key="side"
          :label="n ? '关联商品 B' : '关联商品 A'"
          required
        >
          <el-select
            v-model="pair[side]"
            :disabled="verifying"
            filterable
            placeholder="请选择已启用商品"
          >
            <el-option
              v-for="p in availableItems"
              :key="p.id"
              :value="p.id"
              :disabled="pair[n ? 'a' : 'b'] === p.id"
              :label="p.nameZh + ' · ' + (p.sku || '#' + p.id) + ' · v' + p.version"
            />
          </el-select>
          <p v-if="pair[side]" class="hint">{{ spec(pair[side]) }}</p>
        </el-form-item>
        <template v-if="verifying">
          <el-form-item label="核实依据（仅 ERP 可见）" required>
            <el-input
              v-model="pair.evidence"
              type="textarea"
              :rows="4"
              maxlength="512"
              placeholder="请记录核实日期、实配样品或供应商确认记录编号"
            />
          </el-form-item>
          <el-checkbox v-model="ack">已核对这两款商品当前版本的适配依据</el-checkbox>
          <p>确认后两站将标记为已确认兼容，客户仍需分开填写数量。</p>
        </template>
        <p v-else>推荐仅表示可以一同询价，不代表已经验证适配。两款商品会互相展示。</p>
      </template>
    </el-form>
    <template #footer>
      <el-button @click="close" :disabled="busy">{{ canSave ? '取消' : '关闭' }}</el-button>
      <el-button v-if="canSave" type="primary" :loading="busy" @click="submit">{{
        verifying ? '确认兼容' : pair ? '保存推荐' : '保存变更'
      }}</el-button>
    </template>
  </el-drawer>
  <el-dialog
    v-if="mayEdit && open && item && state.publicationEnabled"
    v-model="picker" title="选择商品图" width="min(980px, 96vw)" append-to-body destroy-on-close>
    <MediaLibrary picker :state="state" :selected="item.image" @select="chooseImage" />
  </el-dialog>
</template>
<script setup lang="ts">
import MediaLibrary from './MediaLibrary.vue'
import type { Asset } from '@/api/erp/packaging/media'
import type { Item, Category, Pair, CatalogState, Action } from '@/api/erp/packaging'
const props = defineProps<{
  state: CatalogState
  mayEdit: boolean
  mayVerify: boolean
  busy: boolean
}>()
const emit = defineEmits<{ save: [op: Action, row: Item | Category | Pair, revision: number] }>()
const message = useMessage()
const open = ref(false)
const item = ref<Item>()
const picker = ref(false)
const chosen = ref<Asset>()
const selectedImage = computed(() => {
  const key = item.value?.image || ''
  return chosen.value?.key === key ? chosen.value.thumbnail : props.state.imagePreviews[key]
})
function chooseImage(asset: Asset) {
  if (!item.value || !props.mayEdit) return
  item.value.image = asset.key
  chosen.value = asset
  picker.value = false
}
const category = ref<Category>()
const pair = ref<Pair>()
const pack = ref('')
const ack = ref(false)
const verifying = ref(false)
const revision = ref(0)
const title = ref('')
const sourceNames: Record<string, string> = {
  paper: '纸制品',
  plastic: '塑料制品',
  green: '绿色包装'
}
const sceneNames: Record<string, string> = {
  bowls: '碗与餐盒',
  cups: '杯子',
  boxes: '包装盒',
  bags: '纸袋'
}
const sides = ['a', 'b'] as const
const canSave = computed(() => (verifying.value ? props.mayVerify : props.mayEdit))
const availableItems = computed(() =>
  props.state.catalog.items.filter(
    (p) =>
      p.enabled && props.state.catalog.categories.some((c) => c.id === p.categoryId && c.enabled)
  )
)
const imageLabel = (key: string) =>
  props.state.catalog.items.find((p) => p.image === key)?.nameZh || key
const spec = (id: number) => {
  const row = availableItems.value.find((p) => p.id === id)
  return row ? [row.materialZh, row.capacity, row.sizeZh].filter(Boolean).join(' · ') : ''
}
const begin = (label: string) => {
  picker.value = false
  chosen.value = undefined
  title.value = label
  revision.value = props.state.catalog.revision
  item.value = undefined
  category.value = undefined
  pair.value = undefined
  ack.value = false
  verifying.value = false
  open.value = true
}
const close = () => {
  open.value = false
}
const editItem = (row?: Item) => {
  begin(row ? (props.mayEdit ? '编辑商品与规格' : '商品与规格') : '新增商品')
  pack.value = row?.pack ? String(row.pack) : ''
  item.value = row
    ? { ...row }
    : {
        id: 0,
        key: '',
        slug: '',
        sku: '',
        categoryId: props.state.catalog.categories.find((c) => c.enabled)?.id || 0,
        version: 1,
        nameZh: '',
        nameEn: '',
        sizeZh: '',
        sizeEn: '',
        materialZh: '',
        materialEn: '',
        descriptionZh: '',
        descriptionEn: '',
        capacity: '',
        pack: null,
        image: '',
        source: '',
        page: 1,
        sort: 100,
        enabled: false
      }
}
const editCategory = (row?: Category) => {
  begin(row ? (props.mayEdit ? '编辑分类' : '产品分类') : '新增分类')
  category.value = row
    ? { ...row }
    : {
        id: 0,
        slug: '',
        nameZh: '',
        nameEn: '',
        introZh: '',
        introEn: '',
        scene: '',
        sort: 100,
        enabled: false
      }
}
const editPair = (row?: Pair, selected?: number) => {
  begin(row ? '核实配件适配' : '添加推荐配件')
  verifying.value = !!row
  pair.value = row
    ? { ...row, evidence: '' }
    : { a: selected || 0, b: 0, versionA: 0, versionB: 0, confirmed: false }
}
const submit = () => {
  if (!canSave.value || props.busy) return
  if (item.value) {
    const p = item.value
    if (
      !p.categoryId ||
      ![
        p.nameZh,
        p.nameEn,
        p.materialZh,
        p.materialEn,
        p.descriptionZh,
        p.descriptionEn,
        p.image,
        p.source,
        p.key,
        p.slug
      ].every((v) => v?.trim())
    )
      return message.warning('请完整填写商品、双语规格与来源')
    if (pack.value && (!/^[1-9]\d*$/.test(pack.value) || Number(pack.value) > 100000000))
      return message.warning('每箱件数应为正整数，未知请留空')
    emit('save', 'item', { ...p, pack: pack.value ? Number(pack.value) : null }, revision.value)
  } else if (category.value) {
    const c = category.value
    if (![c.nameZh, c.nameEn, c.slug, c.scene].every((v) => v?.trim()))
      return message.warning('请填写中英文分类名、网址标识和分类图')
    emit('save', 'category', c, revision.value)
  } else if (pair.value) {
    const a = availableItems.value.find((p) => p.id === pair.value?.a)
    const b = availableItems.value.find((p) => p.id === pair.value?.b)
    if (!a || !b || a.id === b.id) return message.warning('请选择两款不同的已启用商品')
    if (verifying.value && (!pair.value.evidence?.trim() || !ack.value))
      return message.warning('请先填写核实依据，并确认已核对当前版本')
    if (
      !verifying.value &&
      props.state.catalog.pairs.some(
        (p) => p.a === Math.min(a.id, b.id) && p.b === Math.max(a.id, b.id)
      )
    )
      return message.warning('这两款商品已经关联')
    emit(
      'save',
      verifying.value ? 'confirm' : 'recommend',
      { ...pair.value, versionA: a.version, versionB: b.version },
      revision.value
    )
  }
}
defineExpose({ editItem, editCategory, editPair, close })
</script>
<style scoped lang="scss">
.pk-selected { display: flex; gap: 12px; flex-wrap: wrap; align-items: center; }
.pk-selected img { width: 64px; height: 52px; object-fit: contain; background: white; border: 1px solid var(--el-border-color); border-radius: 6px; }
.fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  column-gap: 18px;
}
.edit-form :deep(.el-select),
.edit-form :deep(.el-input-number) {
  width: 100%;
}
.version {
  padding: 10px 14px;
  margin-bottom: 20px;
  background: var(--el-fill-color-light);
  border-radius: 9px;
  font-size: 14px;
}
.edit-form p {
  font-size: 13px;
  line-height: 1.7;
  color: var(--el-text-color-secondary);
  margin: 6px 0 0;
}
@media (max-width: 540px) {
  .fields {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
