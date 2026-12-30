<template>
  <section class="po-section po-stack">
    <div class="po-line">
      <h2>WordPress 站内链接</h2>
      <button class="po-primary" :disabled="checking" @click="run">
        {{ checking ? '检查中…' : '重新检查' }}
      </button>
    </div>
    <p class="po-note">逐站核对已发布的导航、页面按钮和营销卡片。商品或分类下架后，前台临时引导至产品目录，原稿保留在 WordPress。</p>
    <div class="pk-sites">
      <div v-for="site in sites" :key="site.locale" class="pk-site">
        <div class="po-line">
          <h3>{{ site.name }}</h3>
          <span v-if="site.pending" class="po-chip">核对中</span>
          <span v-else-if="!site.result" class="po-chip amber">未能检查</span>
          <span v-else-if="site.result.total" class="po-chip red">{{ site.result.total }} 处需修改</span>
          <span v-else-if="site.result.revision !== revision" class="po-chip amber">目录已变化</span>
          <span v-else class="po-chip teal">未发现失效路径</span>
        </div>
        <template v-if="site.result">
          <div class="pk-count">
            <strong>{{ site.result.checked }}</strong>
            <span>处站内引用</span>
          </div>
          <small>读取目录 v{{ site.result.revision }} · {{ site.stamp }}</small>
          <small v-if="site.result.translationTotal == null">此站暂未提供双语检查</small>
          <details v-else-if="site.result.translationTotal">
            <summary class="po-chip amber">双语内容待核对 {{ site.result.translationTotal }} 处</summary>
            <p v-for="(row, i) in site.result.translations" :key="i" class="po-note">
              {{ row.source }} · {{ row.field }} · {{ row.reason }}
            </p>
          </details>
          <small v-else>双语页面与导航未发现明显缺项</small>
          <p v-if="site.result.revision !== revision" class="po-note">请刷新商品库后再核对版本。</p>
        </template>
        <p v-else-if="!site.pending" class="po-note" role="status">站点或目录暂时不可用，请恢复连接后重试。</p>
        <p v-else class="po-note" role="status">正在读取网站目录和发布内容…</p>
      </div>
    </div>
    <template v-if="issues.length">
      <h3>需要修改的引用</h3>
      <table class="po-table">
        <thead><tr><th>站点</th><th>引用位置</th><th>失效地址</th><th>临时引导至</th></tr></thead>
        <tbody>
          <tr v-for="(issue, i) in issues" :key="i">
            <td>{{ issue.site }}</td>
            <td data-name="引用位置">{{ issue.source }}</td>
            <td data-name="失效地址">{{ issue.target }}</td>
            <td data-name="临时引导至">{{ issue.fallback }}</td>
          </tr>
        </tbody>
      </table>
      <p class="po-note">每站最多列出 100 处。在 WordPress 更新目标并发布后，重新检查。</p>
    </template>
    <div class="po-line">
      <small>双语提示只核对成对的页面字段和导航，每站最多显示 100 处。单语文章和营销页可独立发布。</small>
      <a
        v-if="wordpressUrl" :href="wordpressUrl"
        target="_blank" rel="noopener noreferrer">打开 WordPress 编辑器 ↗</a>
      <small v-else class="po-note">请先配置 WordPress 编辑地址</small>
    </div>
  </section>
</template>
<script setup lang="ts">
import { wordpressUrl } from '../packaging/previewOrigin'
import { computed, onMounted, ref, watch } from 'vue'
import { checkLinks, type LinkResult } from '@/api/erp/packaging/media'
const props = defineProps<{ revision: number; refresh: number }>()
interface Site {
  locale: string
  name: string
  pending: boolean
  stamp?: string
  result?: LinkResult
}
const sites = ref<Site[]>([
  { name: '中文站', locale: 'zh-CN', pending: false },
  { name: '英文站', locale: 'en', pending: false }
])
const checking = computed(() => sites.value.some((site) => site.pending))
const issues = computed(() => sites.value.flatMap((s) =>
  s.result?.issues.map((item) => ({ ...item, site: s.name })) || []
))
async function run() {
  if (checking.value) return
  await Promise.all(sites.value.map(async (site) => {
    site.pending = true
    site.result = undefined
    try {
      const result = await checkLinks(site.locale)
      if (result.locale === site.locale) site.result = result
      site.stamp = new Date().toLocaleTimeString('zh-CN', { hour12: false })
    } catch {
      site.result = undefined
    } finally {
      site.pending = false
    }
  }))
}
onMounted(run)
watch(() => props.refresh, run)
</script>
<style scoped>
.pk-sites { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(260px,100%),1fr)); gap: 16px; }
.pk-site { display: grid; gap: 12px; border: 1px solid var(--po-line); border-radius: 12px; padding: 20px; }
.pk-count { display: flex; align-items: baseline; gap: 10px; color: var(--po-label); }
.pk-count strong { font-size: 34px; line-height: 1.2; color: var(--po-fg); }
.po-table td { overflow-wrap: anywhere; }
a { color: var(--po-accent); text-decoration: none; }
a:hover { text-decoration: underline; }
</style>
