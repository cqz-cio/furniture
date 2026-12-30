<template>
  <div class="pk-library" :aria-busy="busy">
    <div class="pk-tools">
      <div class="pk-tabs" aria-label="素材来源">
        <button
          v-for="tab in tabs" :key="tab.key" :aria-pressed="mode === tab.key" type="button"
          @click="switchMode(tab.key)">{{ tab.label }}</button>
      </div>
      <div class="pk-tools">
        <input
          v-model="query" class="pk-search" aria-label="搜索素材" type="search"
          maxlength="128" placeholder="按素材名称搜索" @input="search" @keyup.enter="load(1)" />
        <button v-if="mayEdit" type="button" class="po-primary" @click="upload?.show()">上传商品图</button>
      </div>
    </div>
    <div class="pk-note">
      {{ mode === 'preset' ? '原目录内的 10 张商品图。选用后仍需核实该商品的图片授权。'
        : mode === 'archive' ? '恢复后才可重新选用，不会自动发布。'
          : '只在本租户内使用。上传不会直接改变网站，保存商品后需重新审核。' }}
    </div>
    <div v-if="failed" class="pk-empty" role="alert">
      素材暂时无法读取。<button type="button" @click="load(page)">重试</button>
    </div>
    <div v-else-if="busy" class="pk-empty" role="status">正在读取素材…</div>
    <div v-else-if="!rows.length" class="pk-empty">
      <strong>{{ query ? '没有找到匹配的图片' : mode === 'archive' ? '暂无归档素材' : '还没有上传商品图' }}</strong>
      <span v-if="!query && mode === 'library'">可从已有目录选图，或由商品编辑上传新图。</span>
      <button v-if="mode === 'library'" type="button" @click="switchMode('preset')">查看预置目录图</button>
    </div>
    <div v-else class="pk-gallery">
      <article v-for="asset in rows" :key="asset.key" class="pk-photo" :class="{ chosen: asset.key === selected }">
        <button
          class="pk-picture" type="button" :aria-label="'查看 ' + asset.title"
          :disabled="asset.archived" @click="preview(asset)">
          <img :src="asset.thumbnail" :alt="asset.title" />
        </button>
        <div class="pk-info">
          <strong>{{ asset.title }}</strong>
          <span v-if="asset.width">{{ asset.width }} × {{ asset.height }} px · {{ asset.uses }} 款商品使用</span>
          <span v-else>目录图 · {{ asset.uses }} 款商品使用</span>
          <span v-if="asset.rights">授权编号　{{ asset.rights }}</span>
          <span v-if="asset.uploaded && !picker">上传人 #{{ asset.creator }} · {{ asset.uploaded }}</span>
          <div class="pk-actions">
            <button v-if="picker" class="po-primary" type="button" @click="$emit('select', asset)">
              {{ asset.key === selected ? '已选用' : '选用此图' }}
            </button>
            <button v-if="!asset.archived" type="button" @click="preview(asset)">查看大图</button>
            <button
              v-if="!picker && mayEdit && mode !== 'preset'" type="button" :disabled="asset.uses > 0"
              :title="asset.uses ? '商品正在使用，暂不能归档' : ''" @click="archive(asset)">
              {{ asset.archived ? '恢复' : '归档' }}
            </button>
          </div>
        </div>
      </article>
    </div>
    <div class="pk-pager" v-if="total > 12">
      <button :disabled="busy || page === 1" @click="load(page - 1)">上一页</button>
      <span>{{ page }} / {{ Math.ceil(total / 12) }} · {{ total }} 张</span>
      <button :disabled="busy || page * 12 >= total" @click="load(page + 1)">下一页</button>
    </div>
    <ImageUpload v-if="mayEdit" ref="upload" @uploaded="uploaded" />
    <el-dialog
      v-model="viewing" :title="imageTitle" width="min(860px, 94vw)" append-to-body
      destroy-on-close @closed="clearImage">
      <img v-if="image" class="pk-original" :src="image" :alt="imageTitle" />
    </el-dialog>
  </div>
</template>
<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import type { CatalogState } from '@/api/erp/packaging'
import { archiveAsset, getAssets, originalImage, type Asset } from '@/api/erp/packaging/media'
import ImageUpload from './ImageUpload.vue'

const props = defineProps<{ state: CatalogState; selected?: string; picker?: boolean }>()
defineEmits<{ select: [value: Asset] }>()
const mayEdit = checkPermi(['erp:packaging:update']) && checkPermi(['erp:packaging:operations'])
const upload = ref<InstanceType<typeof ImageUpload>>()
const tabs = computed(() => [
  { key: 'library', label: '自主上传' },
  { key: 'preset', label: '预置目录图' },
  ...(props.picker ? [] : [{ key: 'archive', label: '已归档' }])
])
const names: Record<string, string> = {
  bowl500: '500 mL 牛皮纸沙拉碗', lid148: '148 mm PP 碗盖', cup12: '12 oz 单层纸杯',
  pet18: '18 oz PET 沙拉碗', deli8: '8 oz PET 连盖熟食盒', bag1: '1 号手提纸袋',
  box650: '650 mL 长方形外带餐盒', square750: '750 mL 方形外带餐盒',
  squarepp: '方形外带餐盒用 PP 盖', squarerpet: '方形外带餐盒用 rPET 盖'
}
const mode = ref('library')
const query = ref('')
const page = ref(1)
const rows = shallowRef<Asset[]>([])
const total = ref(0)
const failed = ref(false)
const busy = ref(false)
const image = ref('')
const imageTitle = ref('')
const viewing = ref(false)
let sequence = 0
let timer: ReturnType<typeof setTimeout> | undefined
function search() {
  clearTimeout(timer)
  timer = setTimeout(() => load(1), 240)
}
function switchMode(key: string) {
  mode.value = key
  query.value = ''
  load(1)
}
async function load(n: number, initial = false) {
  clearTimeout(timer)
  const id = ++sequence
  busy.value = true
  failed.value = false
  page.value = n
  try {
    if (mode.value === 'preset') {
      rows.value = props.state.images.filter((key) => props.state.imagePreviews[key])
        .filter((key) => (names[key] + key).toLowerCase().includes(query.value.trim().toLowerCase()))
        .map((key) => ({
          key, thumbnail: props.state.imagePreviews[key], title: names[key] || key, rights: '',
          width: 0, height: 0, archived: false, uploaded: '', creator: 0,
          uses: props.state.catalog.items.filter((p) => p.image === key).length
        }))
      total.value = rows.value.length
    } else {
      const data = await getAssets(query.value.trim(), n, mode.value === 'archive')
      if (id !== sequence) return
      if (initial && !data.total) return switchMode('preset')
      if (!data.rows.length && n > 1) return load(n - 1)
      rows.value = data.rows
      total.value = data.total
    }
  } catch {
    if (id === sequence) failed.value = true
  } finally {
    if (id === sequence) busy.value = false
  }
}
function uploaded(key: string) {
  mode.value = 'library'
  query.value = key
  load(1)
}
async function archive(asset: Asset) {
  const action = asset.archived ? '恢复' : '归档'
  if (!await ElMessageBox.confirm('确认' + action + '「' + asset.title + '」？', action + '素材')
    .catch(() => false)) return
  try {
    await archiveAsset(asset.key, !asset.archived)
    ElMessage.success('已' + action)
  } finally {
    load(page.value)
  }
}
function clearImage() {
  if (image.value.startsWith('blob:')) URL.revokeObjectURL(image.value)
  image.value = ''
}
async function preview(asset: Asset) {
  clearImage()
  imageTitle.value = asset.title
  image.value = mode.value === 'preset' ? asset.thumbnail : URL.createObjectURL(await originalImage(asset.key))
  viewing.value = true
}
onMounted(() => load(1, true))
onBeforeUnmount(() => {
  sequence++
  clearTimeout(timer)
  clearImage()
})
</script>
<style scoped src="./media-library.css"></style>
