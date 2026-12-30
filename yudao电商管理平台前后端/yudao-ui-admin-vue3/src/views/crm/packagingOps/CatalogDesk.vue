<template>
  <template v-if="!item">
    <section class="po-section">
      <div class="po-line">
        <h2>{{ review.publicationEnabled ? '审核与发布' : '上架前核对' }}</h2>
        <button @click="edit">
          维护商品与配件
          <OpsIcon name="right" :size="14" />
        </button>
      </div>
      <p class="po-note">
        中英文站共用目录。公开展示前，请核对货号、图片使用权和供货记录。配件适配性单独核实。
      </p>
      <div class="po-strip">
        <ChoiceBar
          label="按缺失项筛选商品"
          :options="options"
          :value="filterBy"
          @choose="filterBy = $event"
        />
      </div>
      <table class="po-table" v-if="matches.length">
        <thead>
          <tr>
            <th>商品</th>
            <th>货号</th>
            <th>图权</th>
            <th>供货</th>
            <th>{{ review.publicationEnabled ? '发布状态' : '核对状态' }}</th>
            <th v-if="review.publicationEnabled">发布检查</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in matches.slice(page * 5, page * 5 + 5)" :key="row.item.id">
            <td><ItemCell :item="row.item" show-material /></td>
            <td data-name="货号">{{ row.item.sku || '待补录' }}</td>
            <td data-name="图权">{{ row.proof }}</td>
            <td data-name="供货">{{ row.proof }}</td>
            <td data-name="审核">
              <span :class="['po-chip', statusClass(row.status)]">{{ row.status }}</span>
            </td>
            <td v-if="review.publicationEnabled" data-name="发布检查">
              <span v-if="!row.check" class="po-chip amber">待检查</span>
              <span v-else-if="row.check.blockers.length" class="po-chip amber">{{ row.check.blockers.length }} 项待处理</span>
              <span v-else class="po-chip teal">已满足条件</span>
            </td>
            <td>
              <small v-if="row.follow">
                {{ row.follow.name || '负责人 #' + row.follow.owner }} · 截止 {{ row.follow.due }}
              </small>
              <button class="po-link" @click="select(row.item)">
                核对
                <OpsIcon name="caret" :size="13" />
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="po-blank">当前条件下没有商品</div>
      <Pages :page="page" :total="matches.length" @change="page = $event" />
    </section>
  </template>
  <template v-else>
    <div class="po-line">
      <button class="po-link" @click="currentId = 0">
        <OpsIcon name="left" />
        返回商品库
      </button>
      <button @click="edit">
        维护商品与配件
        <OpsIcon name="right" />
      </button>
    </div>
    <div class="po-columns">
      <div class="po-stack">
        <section class="po-section po-stack">
          <div class="po-line">
            <h2>{{ item.nameZh }}</h2>
            <span class="po-chip">目录版本 V{{ item.version }}</span>
          </div>
          <img v-if="imageUrl(item.image)" class="po-preview" :src="imageUrl(item.image)" :alt="item.nameZh" />
          <dl class="po-property">
            <dt>货号</dt>
            <dd>{{ item.sku || '待补录' }}</dd>
            <dt>材质</dt>
            <dd>{{ item.materialZh || '待确认' }}</dd>
            <dt>尺寸</dt>
            <dd>{{ item.sizeZh || '待确认' }}</dd>
            <dt>每箱件数</dt>
            <dd>{{ item.pack || '待确认' }}</dd>
          </dl>
          <div v-for="p in pairsFor" :key="p.other?.id" class="po-flatter">
            <b>{{ p.verified ? '已确认兼容' : '推荐搭配' }} · {{ p.other?.nameZh }}</b>
            <small>
              {{ p.verified ? '只适用于核实的商品版本。' : '适配待核实。' }}容器和盖分别询价。
            </small>
          </div>
        </section>
        <section class="po-section">
          <h2>关联资料</h2>
          <div class="po-task" v-for="f in linked" :key="f.id">
            <span class="po-symbol"><OpsIcon name="docs" /></span>
            <div>
              {{ f.titleZh || f.titleEn }}
              <small>V{{ f.version }} · {{ fileState(f, day) }}</small>
            </div>
            <button class="po-link" @click="emit('files', f.id)">查看</button>
          </div>
          <div v-if="!linked.length" class="po-blank">暂无关联资料</div>
        </section>
      </div>
      <div class="po-stack">
        <section v-if="review.publicationEnabled" class="po-section po-stack">
          <div class="po-line">
            <h2>发布检查</h2>
            <span v-if="!check" class="po-chip amber">请刷新</span>
            <span v-else-if="check.blockers.length" class="po-chip amber">{{ check.blockers.length }} 项待处理</span>
            <span v-else class="po-chip teal">已满足条件</span>
          </div>
          <template v-if="check">
            <div v-for="reason in check.blockers" :key="reason" class="po-flex pk-block">
              <OpsIcon name="info" :size="16" /><span>{{ reason }}</span>
            </div>
            <div v-if="!check.blockers.length" class="po-flex pk-pass">
              <OpsIcon name="check" :size="17" /> 商品信息完整，图片授权与供货记录已通过审核。
            </div>
            <p v-for="hint in check.warnings" :key="hint" class="po-note">提示 · {{ hint }}</p>
          </template>
          <p v-else class="po-note">请重新读取当前规格的检查结果，待确认后再发布。</p>
        </section>
        <section class="po-section po-stack">
          <div class="po-line">
            <h2>核对凭证</h2>
            <span class="po-chip" :class="statusClass(status)">{{ status }}</span>
          </div>
          <div class="po-hint" v-if="!item.sku">
            <OpsIcon name="info" />
            请先在商品维护页补录实际货号。补录后返回核对当前商品版本。
          </div>
          <div v-else-if="!mayEdit && (!evidence || evidence.state === 'returned')" class="po-note">
            等待商品编辑提交当前版本的图权和供货凭证。
          </div>
          <template v-else-if="!evidence || evidence.state === 'returned' || amend">
            <p v-if="release" class="po-hint">重新送审会同步下架当前商品，需要重新审核和发布。</p>
            <label class="po-field">
              图片授权凭证编号
              <input v-model.trim="rights" :readonly="!!check?.mediaRights" maxlength="400" placeholder="填写授权函或授权记录编号" />
            </label>
            <label class="po-field">
              供货记录编号
              <input
                v-model.trim="supply"
                maxlength="400"
                placeholder="填写可核实的供货单或合同编号"
              />
            </label>
            <small>凭证只用于 ERP 内部核对，不能替代配件实配记录。</small>
            <div class="po-actions">
              <button
                class="po-primary"
                :disabled="saving || !rights || !supply"
                @click="save('submit')"
              >
                提交审核
              </button>
              <button v-if="amend" @click="amend = false">取消</button>
            </div>
          </template>
          <template v-else>
            <dl class="po-property">
              <dt>图权凭证</dt>
              <dd>{{ evidence.rights }}</dd>
              <dt>供货记录</dt>
              <dd>{{ evidence.supply }}</dd>
            </dl>
            <p v-if="evidence.state === 'pending' && !mayVerify" class="po-note">
              待审核，请由有审核权限的同事核对。
            </p>
            <template v-else-if="evidence.state === 'pending'">
              <label class="po-field">
                核对意见
                <input v-model.trim="note" placeholder="退回时必填" maxlength="300" />
              </label>
              <div class="po-actions">
                <button class="po-primary" :disabled="saving" @click="save('approve')">
                  审核通过
                </button>
                <button :disabled="saving || !note" @click="save('return')">退回补充</button>
              </div>
            </template>
            <template v-else>
              <div v-if="review.publicationEnabled" class="po-hint" :class="{ good: release }">
                <OpsIcon name="info" />
                <span v-if="release">已发布 · 目录 v{{ release.revision }} · {{ readStatus }}</span>
                <span v-else>审核已通过。发布后，客户才可在中英文站查看并询价。</span>
              </div>
              <div class="po-actions">
                <button
                  v-if="mayPublish && review.publicationEnabled"
                  :class="{ 'po-primary': !release }"
                  :disabled="saving || (!release && (!check || check.blockers.length > 0))"
                  @click="publish"
                >{{ release ? '下架商品' : '发布到中英文站' }}</button>
                <button v-if="mayEdit" @click="amend = true">更新凭证</button>
              </div>
            </template>
          </template>
        </section>
        <ReviewFollowUp
          :key="item.id" type="item" :id="item.id" :version="item.version" :day="day"
          @reload="emit('reload')"
        />
        <HistoryList type="item" :id="item.id" :revision="revision + '-' + (evidence?.revision || 0)" />
      </div>
    </div>
  </template>
</template>
<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { checkPermi } from '@/utils/permission'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { CatalogState, Item, Pair } from '@/api/erp/packaging'
import { evidenceAction, releaseProduct, type ReviewState } from '@/api/erp/packaging/operations'
import { fileState, statusClass } from './report'
import ItemCell from './ItemCell.vue'
import ReviewFollowUp from './ReviewFollowUp.vue'
import HistoryList from './HistoryList.vue'
import ChoiceBar from './ChoiceBar.vue'
import OpsIcon from './OpsIcon.vue'
import Pages from './Pages.vue'
const props = defineProps<{
  items: Item[]
  pairs: Pair[]
  review: ReviewState
  revision: number
  readers: CatalogState['readers']
  filter: string
  day: string
}>()
const emit = defineEmits<{ reload: []; files: [id: number] }>()
const router = useRouter()
const imageUrl = inject<(key: string) => string>('packagingImages', () => '')
const mayEdit = checkPermi(['erp:packaging:update'])
const mayVerify = checkPermi(['erp:packaging:verify'])
const mayPublish = checkPermi(['erp:packaging:publish'])
const currentId = ref(0)
const rights = ref('')
const supply = ref('')
const note = ref('')
const amend = ref(false)
const page = ref(0)
const saving = ref(false)
const filterBy = ref(props.filter)
const rows = computed(() =>
  props.items.map((item) => {
    const follow = props.review.followUps?.find((task) => task.type === 'item' && task.id === item.id)
    const ev = props.review.evidence.find(
      (x) => x.productId === item.id && x.specVersion === item.version && x.image === item.image
    )
    const check = props.review.checks?.find((c) => c.productId === item.id && c.version === item.version)
    const reviewed = ev?.state === 'approved',
      pending = ev?.state === 'pending'
    const proof = reviewed ? '已核实' : pending ? '已提交' : '待核实'
    const release = props.review.releases?.find(
      (r) => r.productId === item.id && r.version === item.version && r.evidenceRevision === ev?.revision
    )
    const status = !item.enabled
      ? '已停用'
      : release ? '已发布' : reviewed
      ? (props.review.publicationEnabled ? '待发布' : '审核通过')
      : pending
        ? '待审核'
        : ev?.state === 'returned'
          ? '已退回'
          : '待补凭证'
    return {
      item,
      ev,
      release,
      check,
      proof,
      status,
      follow,
      flags: {
        follow: !!follow,
        all: true,
        sku: !item.sku,
        photo: !pending && !reviewed,
        supply: !pending && !reviewed,
        pending,
        ready: reviewed && !release && item.enabled && (!props.review.publicationEnabled || check?.blockers.length === 0),
        blocked: !!check?.blockers.length,
        live: !!release
      }
    }
  })
)
const options = computed(() =>
  [
    ['all', '全部'],
    ['sku', '缺货号'],
    ['photo', '待核图权'],
    ['supply', '待核供货'],
    ['pending', '待审核'],
    ['follow', '跟进中'],
    ...(props.review.publicationEnabled ? [['blocked', '需处理'], ['ready', '待发布'], ['live', '已发布']] : [])
  ].map(([k, v]) => [
    k,
    v + ' ' + rows.value.filter((x) => x.flags[k as keyof typeof x.flags]).length
  ])
)
const matches = computed(() =>
  rows.value.filter((x) => x.flags[filterBy.value as keyof typeof x.flags])
)
const selectedRow = computed(() => rows.value.find((x) => x.item.id === currentId.value))
const item = computed(() => selectedRow.value?.item)
const evidence = computed(() => selectedRow.value?.ev)
const release = computed(() => selectedRow.value?.release)
const check = computed(() => selectedRow.value?.check)
const readStatus = computed(() => {
  const revision = release.value?.revision
  if (!revision) return ''
  const pending = ['zh-CN', 'en'].filter(
    (lang) => !props.readers.some((r) => r.locale === lang && r.revision >= revision)
  )
  if (!pending.length) return '中英文站已确认读取'
  if (pending.length === 2) return '等待两站读取，请刷新核对'
  return '等待' + (pending[0] === 'en' ? '英文站' : '中文站') + '读取，请刷新核对'
})
const status = computed(() => selectedRow.value?.status || '待补凭证')
const linked = computed(() => props.review.files.filter((f) => f.item === item.value?.key))
const pairsFor = computed(() =>
  props.pairs
    .filter((x) => x.a === currentId.value || x.b === currentId.value)
    .map((x) => {
      const a = props.items.find((p) => p.id === x.a),
        b = props.items.find((p) => p.id === x.b)
      return {
        other: x.a === currentId.value ? b : a,
        verified: x.confirmed && a?.version === x.versionA && b?.version === x.versionB
      }
    })
)
watch(
  () => props.filter,
  (value) => {
    currentId.value = 0
    filterBy.value = value
  }
)
watch(filterBy, () => (page.value = 0))
watch(matches, (rows) => {
  if (page.value * 5 >= rows.length) page.value = 0
})
function edit() {
  router.push('/crm/packaging')
}
function select(p: Item) {
  currentId.value = p.id
  note.value = ''
  rights.value = check.value?.mediaRights || ''
  supply.value = ''
  amend.value = false
}
async function publish() {
  const p = item.value
  const ev = evidence.value
  if (!p || !p.sku || !mayPublish || ev?.state !== 'approved' || saving.value) return
  const online = !!release.value
  if (!online && (!check.value || check.value.blockers.length)) return
  const label = online ? '下架' : '发布'
  const revision = props.revision
  if (!(await ElMessageBox.confirm(
    '确认' + label + '「' + p.nameZh + '」规格 V' + p.version + '？中英文站将同步更新，已有询盘保留原规格。',
    label + '商品', { confirmButtonText: '确认' + label, cancelButtonText: '取消' }
  ).catch(() => false))) return
  saving.value = true
  try {
    const next = await releaseProduct({
      productId: p.id, specVersion: p.version, sku: p.sku, image: p.image,
      catalogRevision: revision, evidenceRevision: ev.revision,
      action: online ? 'offline' : 'publish'
    })
    ElMessage.success('已' + label + ' · 目录 v' + next + '，请在商品库核对两站同步状态')
    emit('reload')
  } catch {
    ElMessage.warning('操作未完成，请核对人员分工、凭证和目录版本')
  } finally {
    saving.value = false
  }
}
async function save(action: string) {
  const p = item.value
  if (!p || !p.sku || saving.value) return
  const data = {
    productId: p.id,
    specVersion: p.version,
    image: p.image,
    revision: evidence.value?.revision || 0,
    rights: check.value?.mediaRights || rights.value,
    supply: supply.value,
    note: note.value,
    action
  }
  if (
    action === 'approve' &&
    !(await ElMessageBox.confirm(
      '确认已核对该版本的图片授权和供货记录？此操作不改变配件适配性。',
      '审核商品凭证',
      { confirmButtonText: '确认通过', cancelButtonText: '取消' }
    ).catch(() => false))
  )
    return
  saving.value = true
  try {
    await evidenceAction(data)
    ElMessage.success('已保存核对记录')
    select(p)
    emit('reload')
  } catch {
    ElMessage.warning('未保存，请核对当前商品和凭证版本')
  } finally {
    saving.value = false
  }
}
</script>
<style scoped>
.pk-block { color: var(--po-warn); }
.pk-pass { color: var(--po-ok); }
</style>
