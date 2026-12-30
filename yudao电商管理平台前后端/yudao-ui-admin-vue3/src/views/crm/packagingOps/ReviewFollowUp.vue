<template>
  <section class="po-section po-stack">
    <div class="po-line">
      <h2>内部跟进</h2>
      <span v-if="active" :class="['po-chip', active.due < day ? 'red' : 'amber']">
        {{ active.due < day ? '已逾期 · ' : '' }}{{ active.action === 'submit' ? '待复核' : '处理中' }}
      </span>
      <span v-else-if="last" class="po-chip teal">已复核</span>
    </div>
    <p v-if="loading" class="po-note">正在读取跟进记录…</p>
    <p v-else-if="failed" class="po-note">
      暂时无法获取跟进记录
      <button class="po-link" @click="load">重试</button>
    </p>
    <template v-else>
      <p v-if="active" class="po-hint">
        负责人 {{ active.name || '#' + active.owner }} · 截止 {{ active.due }}<br />
        {{ active.note }}
      </p>
      <p v-if="replaced" class="po-note">规格已变更，请退回后按最新版本重新核对。</p>
      <template v-if="claim || submit || review">
        <label v-if="claim" class="po-field">
          截止日期
          <input v-model="due" type="date" :min="day" :disabled="saving" />
        </label>
        <label class="po-field">
          {{ claim ? '待办说明' : submit ? '处理结果' : '复核意见' }}
          <input
            v-model.trim="note"
            maxlength="300"
            :disabled="saving"
            placeholder="仅内部可见，请勿填写客户隐私或密钥"
          />
        </label>
        <div class="po-actions">
          <button
            v-if="claim"
            class="po-primary"
            :disabled="saving || !note || !due || due < day"
            @click="save('claim')"
          >认领跟进</button>
          <button v-if="submit" class="po-primary" :disabled="saving || !note" @click="save('submit')">
            提交复核
          </button>
          <template v-if="review">
            <button
              class="po-primary"
              :disabled="saving || !note || replaced"
              @click="save('verify')"
            >复核完成</button>
            <button :disabled="saving || !note" @click="save('return')">退回补充</button>
          </template>
        </div>
      </template>
      <p class="po-note">跟进由另一名审核员复核。完成后仍需单独审核和发布。</p>
      <details v-if="last">
        <summary>跟进记录（最近 {{ rows.length }} 条）</summary>
        <div v-for="entry in rows" :key="entry.eventId" class="po-task">
          <span class="po-tag">V{{ entry.version }}</span>
          <div>
            <b>{{ labels[entry.action] }}</b>
            <small>{{ entry.stamp }} · 操作人 #{{ entry.actor }} · 截止 {{ entry.due }}</small>
            <p class="po-note">{{ entry.note }}</p>
          </div>
        </div>
      </details>
    </template>
  </section>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { checkPermi } from '@/utils/permission'
import { followHistory, updateFollowUp, type FollowUp } from '@/api/erp/packaging/operations'
const props = defineProps<{ type: 'file' | 'item'; id: number; version: number; day: string }>()
const emit = defineEmits<{ reload: [] }>()
const mayEdit = checkPermi(['erp:packaging:update'])
const mayReview = checkPermi(['erp:packaging:verify'])
const labels = { claim: '认领跟进', submit: '提交复核', return: '退回补充', verify: '复核完成' }
const rows = ref<FollowUp[]>([])
const last = computed(() => rows.value[0])
const active = computed(() => last.value?.action === 'verify' ? undefined : last.value)
const claim = computed(() => mayEdit && !active.value)
const submit = computed(() => mayEdit && active.value?.mine && active.value.action !== 'submit')
const review = computed(() => mayReview && active.value?.action === 'submit' && !active.value.mine)
const replaced = computed(() => active.value?.action === 'submit' && active.value.version !== props.version)
const note = ref('')
const due = ref('')
const failed = ref(false)
const loading = ref(false)
const saving = ref(false)
let seq = 0
async function load() {
  const request = ++seq
  failed.value = false
  loading.value = true
  try {
    const data = await followHistory(props.type, props.id)
    if (seq === request) rows.value = data
  } catch {
    if (seq === request) failed.value = true
  } finally {
    if (seq === request) loading.value = false
  }
}
watch(() => [props.id, props.type, props.version], () => {
  rows.value = []
  note.value = due.value = ''
  load()
}, { immediate: true })
async function save(action: FollowUp['action']) {
  if (saving.value || failed.value || loading.value) return
  saving.value = true
  try {
    await updateFollowUp({
      type: props.type, id: props.id, version: props.version, action,
      previous: last.value?.eventId || 0, note: note.value,
      due: action === 'claim' ? due.value : undefined
    })
    note.value = due.value = ''
    emit('reload')
  } finally {
    saving.value = false
    await load()
  }
}
</script>
