<template>
  <section class="price-editor">
    <div class="price-title">
      <strong>报价明细</strong>
      <el-button
        v-if="!lines.length"
        type="primary"
        link
        :disabled="rows.length >= 100"
        @click="add"
      >
        ＋ 添加项目
      </el-button>
    </div>
    <p class="hint" v-if="!rows.length"
    >仅登记文字条款时可留空。登记成交前需提供有金额的报价明细。</p
    >
    <p class="hint" v-else>发布时买家可见以下明细。金额以保存后逐行计算的结果为准。</p>
    <div v-for="(row, i) in rows" :key="row.lineId || i" class="price-line">
      <div v-if="lines[i]" class="name">
        <strong>{{ [lines[i].sku, lines[i].name].filter(Boolean).join(' · ') }}</strong>
        <span>需求 · {{ quantity(lines[i].qty, lines[i].pack) }}</span>
      </div>
      <div v-else class="price-title">
        <el-input
          v-model="row.title"
          maxlength="255"
          placeholder="买家可见的项目名称"
          aria-label="项目名称"
        />
        <el-button type="danger" link @click="rows.splice(i, 1)">移除</el-button>
      </div>
      <div class="prices">
        <label
        >数量
          <el-input
            v-model="row.quantity"
            aria-label="报价数量"
            inputmode="numeric"
            maxlength="16"
            :readonly="lines[i]?.qty.state === 'known'"
          />
        </label>
        <label
        >单位
          <el-select :model-value="row.unit" aria-label="计价单位" @change="setUnit(i, $event)">
            <el-option value="piece" label="件" />
            <el-option
              value="carton"
              label="箱"
              :disabled="
                !!lines[i] &&
                  (!lines[i].pack ||
                    (lines[i].qty.state === 'known' && lines[i].qty.unit !== 'carton'))
              "
            />
          </el-select>
        </label>
        <label
        >单价{{ currency ? ' · ' + currency.toUpperCase() : '' }}
          <el-input
            v-model="row.unitPrice"
            aria-label="报价单价"
            inputmode="decimal"
            maxlength="16"
            placeholder="0.00"
          />
        </label>
      </div>
    </div>
  </section>
</template>
<script setup lang="ts">
import type { CaseLine, PricedRow } from '@/api/crm/clue/websiteCase'
import { quantity } from './websiteCaseFields'
const props = defineProps<{ lines: CaseLine[]; currency: string }>()
const rows = defineModel<PricedRow[]>({ required: true })
const add = () => {
  rows.value.push({ title: '', quantity: '', unit: 'piece', unitPrice: '' })
}
const setUnit = (i: number, unit: PricedRow['unit']) => {
  const row = rows.value[i]
  const item = props.lines[i]
  if (unit === row.unit) return
  row.unit = unit
  row.unitPrice = ''
  if (item?.qty.state === 'known' && item.qty.value) {
    const factor = item.qty.unit === 'carton' && unit === 'piece' ? item.pack : 1
    row.quantity = factor ? String(item.qty.value * factor) : ''
  }
}
</script>
<style scoped>
.price-editor {
  margin-bottom: 18px;
}
.price-title {
  display: flex;
  gap: 12px;
  align-items: center;
  justify-content: space-between;
}
.price-line {
  padding: 12px;
  margin-top: 10px;
  border: 1px solid var(--el-border-color);
  border-radius: 8px;
}
.name {
  display: grid;
  gap: 4px;
}
.name span,
.hint {
  color: var(--el-text-color-secondary);
  line-height: 1.55;
  font-size: 13px;
}
.prices {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 80px minmax(0, 1.3fr);
  gap: 8px;
  margin-top: 10px;
}
.prices label {
  display: grid;
  gap: 4px;
  font-size: 13px;
}
@media (max-width: 500px) {
  .prices {
    grid-template-columns: 1fr 1fr;
  }
  .prices label:last-child {
    grid-column: 1/-1;
  }
}
</style>
