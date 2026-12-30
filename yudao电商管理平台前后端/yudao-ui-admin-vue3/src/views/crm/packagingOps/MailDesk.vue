<template>
  <section class="po-section">
    <div class="po-line">
      <h2>客户邮件记录</h2>
      <ChoiceBar
        label="投递状态"
        :value="mode"
        :options="[
          ['all', '全部通知'],
          ['retry', '待重试']
        ]"
        @choose="mode = $event"
      />
    </div>
    <table class="po-table" v-if="filtered.length">
      <thead>
        <tr>
          <th>通知类型</th>
          <th>关联询盘</th>
          <th>站点</th>
          <th>投递状态</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="(row, i) in filtered.slice(page * 5, page * 5 + 5)" :key="i">
          <td>
            <div>
              <b>{{ kinds[row.kind] || '邮件通知' }}</b>
              <small>{{ humanTime(row.created * 1000) }} UTC</small>
            </div>
          </td>
          <td data-name="询盘">{{ row.reference }}</td>
          <td data-name="站点">{{ siteName(row.locale) }}</td>
          <td data-name="投递">
            <div>
              <span :class="['po-chip', statusClass(names[row.state])]">
                {{ names[row.state] || '待核对' }}
              </span>
              <small v-if="isRetry(row)">已尝试 {{ row.attempts }} 次</small>
            </div>
          </td>
          <td>
            <div class="po-flex">
              <button class="po-link" v-if="linked(row)" @click="open(row)">详情</button>
              <button v-if="isRetry(row)" :disabled="busy" @click="retry(row)">重试投递</button>
              <small v-if="!isRetry(row) && !linked(row)">往期询盘</small>
            </div>
          </td>
        </tr>
      </tbody>
    </table>
    <div v-else class="po-blank">
      {{
        !complete
          ? '部分站点暂不可用'
          : mode === 'retry'
            ? '当前没有需要重试的邮件'
            : '所选时段没有邮件通知'
      }}
    </div>
    <Pages :total="filtered.length" :page="page" @change="page = $event" />
    <p class="po-note">
      按通知创建日期统计。服务接收记录仅表示通知已投递，无法判断客户是否已读。重试不会重复发布报价。
    </p>
  </section>
  <div class="po-hint">
    <OpsIcon name="shield" />
    跨设备链接只发往客户原邮箱。这里不显示邮箱地址、访问链接或验证码。
  </div>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { retryDelivery } from '@/api/crm/clue/websiteCase'
import type { Mail, Inquiry } from '@/api/erp/packaging/operations'
import { humanTime, isRetry, siteName, statusClass } from './report'
import OpsIcon from './OpsIcon.vue'
import Pages from './Pages.vue'
import ChoiceBar from './ChoiceBar.vue'
type Row = Mail & { locale: string }
const props = defineProps<{
  list: Inquiry[]
  records: Row[]
  onlyErrors: boolean
  complete: boolean
}>()
const emit = defineEmits<{ reload: []; open: [row: Inquiry] }>()
const mode = ref(props.onlyErrors ? 'retry' : 'all')
const page = ref(0)
const busy = ref(false)
const kinds: Record<string, string> = {
  received: '询盘回执',
  reply: '业务员回复',
  quotation: '报价发布',
  access: '跨设备查看链接'
}
const names: Record<string, string> = {
  sent: '已接收',
  blocked: '投递失败',
  pending: '待投递',
  sending: '投递中',
  retry: '待重试',
  superseded: '已被新版替代'
}
const filtered = computed(() => props.records.filter((r) => mode.value === 'all' || isRetry(r)))
watch(filtered, () => (page.value = 0))
const linked = (m: Row) =>
  props.list.find((x) => x.reference === m.reference && x.locale === m.locale)
function open(m: Row) {
  const row = linked(m)
  if (row) emit('open', row)
}
async function retry(m: Row) {
  if (!isRetry(m) || !m.token || busy.value) return
  if (
    !(await ElMessageBox.confirm(
      '仅重试当前通知，报价版本保持不变。',
      '重试邮件投递',
      { confirmButtonText: '重试', cancelButtonText: '取消' }
    ).catch(() => false))
  )
    return
  busy.value = true
  try {
    await retryDelivery({
      locale: m.locale,
      reference: m.reference,
      kind: 'mail',
      token: m.token,
      created: '',
      code: '',
      retryable: true
    })
    ElMessage.success('已加入重试队列，可稍后刷新核对')
  } catch {
    ElMessage.warning('请核对最新投递状态')
  } finally {
    busy.value = false
    emit('reload')
  }
}
</script>
