<template>
  <el-dialog
    v-model="open" title="上传商品图" width="min(520px, 94vw)" append-to-body
    :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving"
    destroy-on-close @closed="reset">
    <el-form label-position="top" :disabled="saving" @submit.prevent="submit">
      <label class="upload-image">
        <img v-if="preview" :src="preview" alt="预览待上传的商品图" />
        <strong>{{ file?.name || '选择商品图片' }}</strong>
        <span>JPG、PNG 或 WebP · 单张不超过 6 MB</span>
        <input
          type="file" aria-label="选择商品图片" accept="image/jpeg,image/png,image/webp"
          @change="selectFile" />
      </label>
      <el-form-item label="素材名称" required>
        <el-input v-model.trim="title" maxlength="128" placeholder="例如 12 oz 单层纸杯正面" />
      </el-form-item>
      <el-form-item label="图片授权凭证编号" required>
        <el-input v-model.trim="rights" maxlength="400" placeholder="填写可核对的授权记录编号" />
      </el-form-item>
      <p>仅保存在当前租户。选作商品图后，还需核对授权和供货记录，再由发布人上架。</p>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="open = false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!file || !title || !rights" @click="submit">
        上传到素材库
      </el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { uploadAsset } from '@/api/erp/packaging/media'
const open = ref(false)
const saving = ref(false)
const file = ref<File>()
const preview = ref('')
const title = ref('')
const rights = ref('')
const emit = defineEmits<{ uploaded: [key: string] }>()
const limit = 6 * 1024 * 1024
function reset() {
  if (preview.value) URL.revokeObjectURL(preview.value)
  preview.value = ''
  file.value = undefined
  title.value = ''
  rights.value = ''
}
onBeforeUnmount(reset)
function selectFile(event: Event) {
  const input = event.target as HTMLInputElement
  const candidate = input.files?.[0]
  if (!candidate) return
  input.value = ''
  if (preview.value) URL.revokeObjectURL(preview.value)
  preview.value = ''
  file.value = undefined
  if (!['image/png', 'image/jpeg', 'image/webp'].includes(candidate.type) ||
    !candidate.size || candidate.size > limit) {
    ElMessage.warning('请选择 6 MB 以内的 JPG、PNG 或 WebP 图片')
    return
  }
  file.value = candidate
  preview.value = URL.createObjectURL(candidate)
  if (!title.value) title.value = candidate.name.replace(/\.[^.]+$/, '').slice(0, 128)
}
// The ERP decoder accepts only PNG/JPEG. Flatten WebP in the local browser, then validate again on the server.
async function prepare(input: File): Promise<File> {
  if (input.type !== 'image/webp') return input
  const bitmap = await createImageBitmap(input)
  try {
    if (Math.max(bitmap.width, bitmap.height) > 6000 || bitmap.width * bitmap.height > 16000000)
      throw new Error('dimensions')
    const canvas = document.createElement('canvas')
    canvas.width = bitmap.width
    canvas.height = bitmap.height
    const context = canvas.getContext('2d')
    if (!context) throw new Error('canvas')
    context.drawImage(bitmap, 0, 0)
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/png'))
    if (!blob || blob.size > limit) throw new Error('size')
    return new File([blob], 'product.png', { type: 'image/png' })
  } finally {
    bitmap.close()
  }
}
async function submit() {
  if (!file.value || !title.value || !rights.value || saving.value) return
  saving.value = true
  try {
    const body = new FormData()
    body.append('file', await prepare(file.value))
    body.append('title', title.value)
    body.append('rights', rights.value)
    const result = await uploadAsset(body)
    ElMessage.success(result.reused ? '已找到相同图片，继续使用原素材' : '已保存到本租户素材库')
    emit('uploaded', result.key)
    open.value = false
  } catch (error) {
    if (error instanceof Error)
      ElMessage.warning('请检查图片是否完整，最长边不超过 6000 像素，WebP 转换后也须在 6 MB 以内')
  } finally {
    saving.value = false
  }
}
defineExpose({ show: () => (open.value = true) })
</script>
<style scoped>
.upload-image {
  position: relative;
  display: grid;
  place-items: center;
  gap: 6px;
  padding: 24px 16px;
  margin-bottom: 18px;
  overflow: hidden;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border: 1px dashed var(--el-border-color);
  border-radius: 10px;
}
.upload-image strong { color: var(--el-color-primary); overflow-wrap: anywhere; }
.upload-image img { width: 100%; height: 130px; object-fit: contain; }
.upload-image:focus-within, .upload-image:hover { border-color: var(--el-color-primary); }
.upload-image input { position: absolute; inset: 0; width: 100%; height: 100%; opacity: 0; cursor: pointer; }
</style>
