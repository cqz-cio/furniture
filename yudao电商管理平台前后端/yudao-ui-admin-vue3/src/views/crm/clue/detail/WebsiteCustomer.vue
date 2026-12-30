<template>
  <ContentWrap class="profile">
    <div class="title">
      <h3>客户档案</h3>
      <el-tag :type="profile.linked ? 'success' : 'info'" effect="plain">
        {{ profile.linked ? '已关联' : '待关联' }}
      </el-tag>
    </div>
    <template v-if="profile.linked">
      <p v-if="!profile.available">已关联的档案不在当前可见范围内，请向主管确认归属。</p>
      <template v-else>
        <strong>{{ profile.company }}</strong>
        <div class="line">{{ profile.contactName }} · {{ profile.email }}</div>
        <p class="dim">客户 #{{ workflow.customerId }} · 联系人 #{{ workflow.contactId }}</p>
        <details v-if="profile.history.length">
          <summary>该客户的近期询盘（{{ profile.history.length }}）</summary>
          <div v-for="item in profile.history" :key="item.id" class="history">
            <span v-if="+id === item.id">本笔 · {{ item.reference }}</span>
            <router-link
              v-else
              :to="{ name: 'CrmClueDetail', params: { id: item.id } }"
              target="_blank"
            >
              {{ item.reference }} ↗
            </router-link>
            <span>{{ purposeLabels[item.purpose] }}</span>
            <b>{{
              item.result === 'won'
                ? '成交'
                : item.result === 'lost'
                  ? '未成交'
                  : salesStageLabel(item.stage as InquirySalesStage)
            }}</b>
          </div>
        </details>
      </template>
    </template>
    <template v-else>
      <p class="line">{{ profile.email }}</p>
      <p class="dim">核实公司和联系人后可关联客户，询盘原件保留。建档不会标记为成交。</p>
      <el-button v-if="mayLink" text bg type="primary" @click="emit('link')"
      >关联客户档案</el-button
      >
    </template>
  </ContentWrap>
</template>

<script setup lang="ts">
import type { SalesCase, CustomerProfile } from '@/api/crm/clue/websiteCase'
import { purposeLabels } from '@/api/crm/clue/websiteCase'
import type { InquirySalesStage } from '@/api/crm/clue'
import { salesStageLabel } from '../inquiryOperations'
defineProps<{
  id: number
  profile: CustomerProfile
  workflow: SalesCase['workflow']
  mayLink: boolean
}>()
const emit = defineEmits<{ link: [] }>()
</script>

<style scoped>
.profile {
  overflow-wrap: anywhere;
}
.title,
.history {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.title {
  margin-bottom: 14px;
}
h3 {
  margin: 0;
  font-size: 16px;
}
.line {
  margin-block: 8px;
}
.dim,
.history {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
summary,
a {
  cursor: pointer;
  color: var(--el-color-primary);
}
.history {
  flex-wrap: wrap;
  padding: 10px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
</style>
