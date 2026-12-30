<template>
  <section class="po-section po-stack">
    <div class="po-line">
      <h2>待核对的来信</h2>
      <div class="po-tabs">
        <button
          v-for="key in ['zh-CN', 'en']"
          :key="key"
          :disabled="busy"
          :aria-pressed="key === locale"
          @click="load(key)"
        >{{ siteName(key) }}</button
        >
      </div>
    </div>
    <p class="po-note"
    >已确认来自原客户的回复会自动记入对应询盘。请在受信邮箱核对发件人和邮件内容后再关联。系统不会代替业务员发送回复。</p
    >
    <div v-if="status" class="po-hint" role="status">{{ status }}</div>
    <template v-if="messages">
      <div class="po-line">
        <b>{{ siteName(locale) }} · {{ messages.total }} 封待处理</b>
        <button class="po-link" :disabled="busy" @click="load(locale)">刷新来信</button>
      </div>
      <p v-if="messages.total > messages.rows.length" class="po-note"
      >按接收时间显示最早的 25 封，处理后自动补充。</p
      >
      <article v-for="row in messages.rows" :key="row.id" class="po-flatter po-stack">
        <div class="po-line">
          <strong>{{ row.sender || '无法识别发件人' }}</strong>
          <span class="po-chip amber">{{ reasons[row.reason] || '待人工核对' }}</span>
        </div>
        <div>{{ row.subject || '无主题' }} · {{ formatReceived(row.received) }}</div>
        <p v-if="row.body" class="pk-plain">{{ row.body }}</p>
        <p v-if="!allowed(row)" class="po-note">请在原邮箱处理此邮件。此处只记录处理结果。</p>
        <button v-if="selected !== row.id" class="po-link" :disabled="busy" @click="edit(row)"
        >核对邮件</button
        >
        <form v-else class="po-stack" @submit.prevent="save(row)">
          <div v-if="allowed(row)" class="po-actions">
            <el-radio-group v-model="op" :disabled="busy" aria-label="核对方式">
              <el-radio value="link" label="link">关联原询盘</el-radio>
              <el-radio value="dismiss" label="dismiss">不关联</el-radio>
            </el-radio-group>
          </div>
          <label v-if="op === 'link'"
          >原询盘编号
            <el-input
              v-model="reference"
              :disabled="busy"
              placeholder="仅可关联本语言站、原邮箱相符的询盘"
              :maxlength="32"
            />
          </label>
          <label
          >核对依据
            <el-input
              v-model="note"
              :disabled="busy"
              placeholder="说明核对方式或不关联的原因"
              :maxlength="180"
            />
          </label>
          <div class="po-actions">
            <button
              type="submit"
              class="po-primary"
              :disabled="busy || !note.trim() || (op === 'link' && !reference.trim())"
            >{{ op === 'link' ? '已核实，关联询盘' : '记录为不关联' }}</button
            >
            <button type="button" class="po-link" :disabled="busy" @click="selected = undefined"
            >取消</button
            >
          </div>
        </form>
      </article>
    </template>
  </section>
</template>
<script setup lang="ts">
import { ref, watch } from 'vue'
import { incoming, resolveMail, type Messages, type Incoming } from '@/api/erp/packaging/queue'
import { siteName } from './report'
const props = defineProps<{ refresh: number }>()
const reasons: Record<string, string> = {
  automatic: '自动邮件',
  attachment: '含附件',
  unsupported: '内容需人工查看',
  oversize: '正文过长',
  bounce_unknown: '退信无法匹配',
  verify_sender: '发件人待确认',
  no_match: '未匹配原邮件',
  different_ref: '询盘编号不一致'
}
const formatReceived = (value: string) =>
  value.endsWith('+00:00') ? value.slice(0, 16).replace('T', ' ') + ' UTC' : value
const locale = ref('zh-CN')
const messages = ref<Messages>()
const busy = ref(false)
const status = ref('')
const selected = ref<number>()
const op = ref('dismiss')
const reference = ref('')
const note = ref('')
const allowed = (m: Incoming) =>
  m.sender && m.body && ['no_match', 'verify_sender', 'different_ref'].includes(m.reason)
function edit(row: Incoming) {
  selected.value = row.id
  op.value = allowed(row) ? 'link' : 'dismiss'
  reference.value = note.value = status.value = ''
}
async function load(lang: string) {
  if (busy.value) return
  selected.value = undefined
  busy.value = true
  locale.value = lang
  messages.value = undefined
  status.value = '正在核对来信…'
  try {
    messages.value = await incoming(lang)
    status.value = ''
  } catch {
    status.value = '本次未能读取，请稍后重试。'
  } finally {
    busy.value = false
  }
}
async function save(row: Incoming) {
  if (busy.value || selected.value !== row.id || !note.value.trim()) return
  busy.value = true
  try {
    messages.value = await resolveMail({
      locale: locale.value,
      id: row.id,
      action: op.value,
      note: note.value.trim(),
      reference: op.value === 'link' ? reference.value.trim().toUpperCase() : ''
    })
    selected.value = undefined
    reference.value = note.value = ''
    status.value = op.value === 'link' ? '已关联原询盘，将同步给负责业务员。' : '已记录为不关联。'
  } catch {
    status.value = '请刷新后核对发件人、原询盘编号和处理状态。'
  } finally {
    busy.value = false
  }
}
watch(
  () => props.refresh,
  () => load(locale.value),
  { immediate: true }
)
</script>
<style scoped>
article {
  overflow-wrap: anywhere;
}
.pk-plain {
  white-space: pre-wrap;
  overflow: auto;
  max-height: 12em;
}
form > label {
  display: grid;
  gap: 6px;
}
</style>
