<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  CircleCheck,
  Delete,
  DocumentAdd,
  DocumentChecked,
  Edit,
  Plus,
  Refresh,
  Search,
  Van,
  WarningFilled
} from '@element-plus/icons-vue'
import {
  approvePriceChangeApi,
  cancelPriceChangeApi,
  getPriceChangeApi,
  getPriceChangeSummaryApi,
  pagePriceChangesApi,
  pagePricesApi,
  submitPriceChangeApi,
  type LogisticsPrice,
  type LogisticsPriceQueryParams,
  type PriceChange,
  type PriceChangeItemParams,
  type PriceChangeQueryParams,
  type PriceChangeSummary,
  type PriceChangeTypeCode
} from '@/api/logistics'
import { useUserStore } from '@/stores/user'
import { canMaintainLogisticsPrice } from '@/utils/role'
import { citiesOf, formatTime, money, useLogisticsDict } from './useLogisticsDict'

const userStore = useUserStore()
const { suppliers, provinces, zones, loadDicts } = useLogisticsDict()

/**
 * 只有物流专员 / 物流主管 / 管理员 / 总经理能进这个页面。
 * 路由守卫已经把其他角色拦在 /home，这里的判断是兜底（比如角色刚被改、信息未刷新）。
 */
const canMaintain = computed(() => canMaintainLogisticsPrice(userStore.userInfo))

/** 当前标签页：价格表 / 变更单 */
const activeTab = ref<'prices' | 'changes'>('prices')

/* ---------------- 统计卡 ---------------- */
const summary = ref<PriceChangeSummary>({
  total: 0,
  pendingTotal: 0,
  pendingForMe: 0,
  approvedThisMonth: 0,
  rejectedThisMonth: 0
})

async function fetchSummary() {
  try {
    summary.value = await getPriceChangeSummaryApi()
  } catch {
    // 拦截器已提示，统计卡保持上一次的值
  }
}

/* ---------------- 价格列表（只读） ---------------- */
const loading = ref(false)
const list = ref<LogisticsPrice[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  supplierCode: '',
  destProvince: '',
  keyword: '',
  status: undefined as number | undefined
})

async function fetchList() {
  loading.value = true
  try {
    const params: LogisticsPriceQueryParams = {
      page: query.page,
      size: query.size,
      supplierCode: query.supplierCode || undefined,
      destProvince: query.destProvince || undefined,
      keyword: query.keyword || undefined,
      status: query.status
    }
    const data = await pagePricesApi(params)
    list.value = data.records
    total.value = data.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.supplierCode = ''
  query.destProvince = ''
  query.keyword = ''
  query.status = undefined
  query.page = 1
  fetchList()
}

function handlePageChange(page: number) {
  query.page = page
  fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  fetchList()
}

/* ---------------- 提交变更（统一入口） ---------------- */

/**
 * 五个写动作共用一条提交路径：都落成一张变更单，审批通过才生效。
 * <p>
 * 提交前先确认一次「这批改动会立刻下线旧价」，避免有人以为点保存就生效了。
 */
async function submitChange(
  type: PriceChangeTypeCode,
  items: PriceChangeItemParams[],
  reason: string | undefined,
  confirmText: string
) {
  try {
    await ElMessageBox.confirm(
      `${confirmText}\n\n提交后涉及的旧价格会立即停用，报价将暂时报不出这一档；审批通过后才写入新价。`,
      '提交变更',
      { type: 'warning', confirmButtonText: '提交审批', cancelButtonText: '再改改' }
    )
  } catch {
    return null
  }

  try {
    const id = await submitPriceChangeApi({ changeType: type, reason: reason || undefined, items })
    ElMessage.success('已提交，等待审批')
    await fetchList()
    await fetchChanges()
    await fetchSummary()
    // 提交完直接看变更单，省得用户自己找
    activeTab.value = 'changes'
    return id
  } catch {
    return null
  }
}

/* ---------------- 新增 / 编辑价格（提交变更） ---------------- */
const dialogVisible = ref(false)
const isEdit = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  supplierCode: 'SF',
  originProvince: '上海市',
  originCity: '上海市',
  originDistrict: '浦东新区',
  destProvince: '',
  destCity: '',
  firstWeight: 1,
  firstPrice: 12,
  additionalWeight: 1,
  additionalPrice: 2,
  estimatedDays: 2,
  status: 1,
  remark: '',
  reason: ''
})

/** 出发地城市候选，随省份变化 */
const originCities = computed(() => citiesOf(form.originProvince))
/** 目的地城市候选，可不选（表示全省统一价） */
const destCities = computed(() => citiesOf(form.destProvince))

const rules: FormRules = {
  supplierCode: [{ required: true, message: '请选择物流供应商', trigger: 'change' }],
  originProvince: [{ required: true, message: '请选择出发地省份', trigger: 'change' }],
  originCity: [{ required: true, message: '请选择出发地城市', trigger: 'change' }],
  destProvince: [{ required: true, message: '请选择目的地省份', trigger: 'change' }],
  firstPrice: [{ required: true, message: '请填写首重价格', trigger: 'blur' }],
  additionalPrice: [{ required: true, message: '请填写续重单价', trigger: 'blur' }]
}

function openCreate() {
  isEdit.value = false
  editingId.value = null
  Object.assign(form, {
    supplierCode: 'SF',
    originProvince: '上海市',
    originCity: '上海市',
    originDistrict: '浦东新区',
    destProvince: '',
    destCity: '',
    firstWeight: 1,
    firstPrice: 12,
    additionalWeight: 1,
    additionalPrice: 2,
    estimatedDays: 2,
    status: 1,
    remark: '',
    reason: ''
  })
  dialogVisible.value = true
}

function openEdit(row: LogisticsPrice) {
  if (row.pendingChangeNo) {
    ElMessage.warning(`这条价格已在变更单 ${row.pendingChangeNo} 里等待审批，先处理那张单才能再改`)
    return
  }
  isEdit.value = true
  editingId.value = row.id
  Object.assign(form, {
    supplierCode: row.supplierCode,
    originProvince: row.originProvince,
    originCity: row.originCity,
    originDistrict: row.originDistrict ?? '',
    destProvince: row.destProvince,
    destCity: row.destCity ?? '',
    firstWeight: row.firstWeight,
    firstPrice: row.firstPrice,
    additionalWeight: row.additionalWeight,
    additionalPrice: row.additionalPrice,
    estimatedDays: row.estimatedDays ?? 2,
    status: row.status,
    remark: row.remark ?? '',
    reason: ''
  })
  dialogVisible.value = true
}

/** 切换出发省时，城市自动跟着变，避免留下不属于该省的城市 */
function handleOriginProvinceChange(value: string) {
  const cities = citiesOf(value)
  form.originCity = cities[0] ?? value
  if (!form.originDistrict) {
    form.originDistrict = ''
  }
}

function handleDestProvinceChange() {
  form.destCity = ''
}

async function submitForm() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  const item: PriceChangeItemParams = {
    action: isEdit.value ? 'UPDATE' : 'CREATE',
    priceId: isEdit.value ? (editingId.value ?? undefined) : undefined,
    supplierCode: form.supplierCode,
    originProvince: form.originProvince,
    originCity: form.originCity,
    originDistrict: form.originDistrict || undefined,
    destProvince: form.destProvince,
    destCity: form.destCity || undefined,
    firstWeight: form.firstWeight,
    firstPrice: form.firstPrice,
    additionalWeight: form.additionalWeight,
    additionalPrice: form.additionalPrice,
    estimatedDays: form.estimatedDays || undefined,
    status: form.status,
    remark: form.remark || undefined
  }

  submitting.value = true
  try {
    const id = await submitChange(
      isEdit.value ? 'U' : 'S',
      [item],
      form.reason,
      isEdit.value ? '提交这条价格的修改变更？' : '提交新增这条价格的变更？'
    )
    if (id) dialogVisible.value = false
  } finally {
    submitting.value = false
  }
}

/** 启停也走审批：只改状态，不动价格 */
async function toggleStatus(row: LogisticsPrice) {
  if (row.pendingChangeNo) {
    ElMessage.warning(`这条价格已在变更单 ${row.pendingChangeNo} 里等待审批`)
    return
  }
  const next = row.status === 1 ? 0 : 1
  await submitChange(
    'T',
    [
      {
        action: 'STATUS',
        priceId: row.id,
        supplierCode: row.supplierCode,
        originProvince: row.originProvince,
        originCity: row.originCity,
        destProvince: row.destProvince,
        destCity: row.destCity || undefined,
        status: next
      }
    ],
    `${next === 1 ? '启用' : '停用'}该路线价格`,
    `提交${next === 1 ? '启用' : '停用'}「${row.supplierName} ${row.originLabel} → ${row.destLabel}」的变更？`
  )
}

async function handleDelete(row: LogisticsPrice) {
  if (row.pendingChangeNo) {
    ElMessage.warning(`这条价格已在变更单 ${row.pendingChangeNo} 里等待审批`)
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定删除「${row.supplierName} ${row.originLabel} → ${row.destLabel}」这条价格吗？删除审批通过后，报价将不再包含该供应商这条路线。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '继续', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  await submitChange(
    'D',
    [
      {
        action: 'DELETE',
        priceId: row.id,
        supplierCode: row.supplierCode,
        originProvince: row.originProvince,
        originCity: row.originCity,
        destProvince: row.destProvince,
        destCity: row.destCity || undefined
      }
    ],
    '删除该路线价格',
    '提交删除这条价格的变更？'
  )
}

/* ---------------- 批量设置全国价（提交变更） ---------------- */
interface BatchRow {
  destProvince: string
  zoneLabel: string
  zoneCode: string
  firstWeight: number
  firstPrice?: number
  additionalWeight: number
  additionalPrice?: number
  estimatedDays?: number
  status: number
  remark: string
  /** 库里已有的记录 id，仅用于提示「已存在会被覆盖」 */
  existingId?: number
}

const batchVisible = ref(false)
const batchLoading = ref(false)
const batchSaving = ref(false)
const batch = reactive({
  supplierCode: 'SF',
  originProvince: '上海市',
  originCity: '上海市',
  originDistrict: '浦东新区',
  reason: ''
})
const batchRows = ref<BatchRow[]>([])
const fill = reactive({ firstPrice: 10, additionalPrice: 2 })
const batchOriginCities = computed(() => citiesOf(batch.originProvince))
const filledCount = computed(() => batchRows.value.filter((r) => r.firstPrice !== undefined).length)

function buildEmptyRows(): BatchRow[] {
  return provinces.value.map((p) => ({
    destProvince: p.name,
    zoneLabel: p.zoneLabel,
    zoneCode: p.zone,
    firstWeight: 1,
    firstPrice: undefined,
    additionalWeight: 1,
    additionalPrice: undefined,
    estimatedDays: undefined,
    status: 1,
    remark: ''
  }))
}

/** 读取该供应商 + 出发地已存在的省级价格，回填到表格 */
async function loadExistingBatch() {
  batchLoading.value = true
  const rows = buildEmptyRows()
  try {
    const data = await pagePricesApi({
      page: 1,
      size: 500,
      supplierCode: batch.supplierCode,
      originProvince: batch.originProvince,
      originCity: batch.originCity
    })
    for (const price of data.records) {
      // 只回填「全省统一价」，城市级价格在列表页单独维护
      if (price.destCity) continue
      const row = rows.find((r) => r.destProvince === price.destProvince)
      if (!row) continue
      row.firstWeight = price.firstWeight
      row.firstPrice = price.firstPrice
      row.additionalWeight = price.additionalWeight
      row.additionalPrice = price.additionalPrice
      row.estimatedDays = price.estimatedDays ?? undefined
      row.status = price.status
      row.remark = price.remark ?? ''
      row.existingId = price.id
    }
    batchRows.value = rows
  } catch {
    batchRows.value = rows
  } finally {
    batchLoading.value = false
  }
}

function openBatch() {
  Object.assign(batch, {
    supplierCode: 'SF',
    originProvince: '上海市',
    originCity: '上海市',
    originDistrict: '浦东新区',
    reason: ''
  })
  loadExistingBatch()
  batchVisible.value = true
}

function handleBatchOriginProvinceChange(value: string) {
  const cities = citiesOf(value)
  batch.originCity = cities[0] ?? value
  loadExistingBatch()
}

/** 按「基准价 + 区域偏移」一键填充，之后还可以逐行微调 */
function applyZoneFill() {
  for (const row of batchRows.value) {
    const zone = zones.value.find((z) => z.code === row.zoneCode)
    if (!zone) continue
    row.firstPrice = Number((fill.firstPrice + zone.firstOffset).toFixed(2))
    row.additionalPrice = Number((fill.additionalPrice + zone.additionalOffset).toFixed(2))
    row.estimatedDays = Math.max(1, 2 + zone.daysOffset)
  }
  ElMessage.success('已按区域填充，可继续逐行调整')
}

async function submitBatch() {
  const items: PriceChangeItemParams[] = batchRows.value
    .filter((r) => r.firstPrice !== undefined && r.additionalPrice !== undefined)
    .map((r) => ({
      action: r.existingId ? 'UPDATE' : 'CREATE',
      priceId: r.existingId,
      supplierCode: batch.supplierCode,
      originProvince: batch.originProvince,
      originCity: batch.originCity,
      originDistrict: batch.originDistrict || undefined,
      destProvince: r.destProvince,
      firstWeight: r.firstWeight,
      firstPrice: r.firstPrice as number,
      additionalWeight: r.additionalWeight,
      additionalPrice: r.additionalPrice as number,
      estimatedDays: r.estimatedDays,
      status: r.status,
      remark: r.remark || undefined
    }))

  if (!items.length) {
    ElMessage.warning('请至少填写一个省份的价格')
    return
  }

  batchSaving.value = true
  try {
    const id = await submitChange('B', items, batch.reason, `提交 ${items.length} 个省份的价格变更？`)
    if (id) batchVisible.value = false
  } finally {
    batchSaving.value = false
  }
}

/* ---------------- 变更单列表 ---------------- */
const changeLoading = ref(false)
const changeList = ref<PriceChange[]>([])
const changeTotal = ref(0)

const changeQuery = reactive({
  page: 1,
  size: 10,
  status: '' as PriceChangeQueryParams['status'],
  changeType: '' as PriceChangeQueryParams['changeType'],
  keyword: '',
  onlyMine: false,
  onlyPendingForMe: false
})

async function fetchChanges() {
  changeLoading.value = true
  try {
    const params: PriceChangeQueryParams = {
      page: changeQuery.page,
      size: changeQuery.size,
      status: changeQuery.status || undefined,
      changeType: changeQuery.changeType || undefined,
      keyword: changeQuery.keyword || undefined,
      onlyMine: changeQuery.onlyMine || undefined,
      onlyPendingForMe: changeQuery.onlyPendingForMe || undefined
    }
    const data = await pagePriceChangesApi(params)
    changeList.value = data.records
    changeTotal.value = data.total
  } catch {
    changeList.value = []
    changeTotal.value = 0
  } finally {
    changeLoading.value = false
  }
}

function handleChangeSearch() {
  changeQuery.page = 1
  fetchChanges()
}

function handleChangeReset() {
  changeQuery.status = ''
  changeQuery.changeType = ''
  changeQuery.keyword = ''
  changeQuery.onlyMine = false
  changeQuery.onlyPendingForMe = false
  changeQuery.page = 1
  fetchChanges()
}

function handleChangePage(page: number) {
  changeQuery.page = page
  fetchChanges()
}

function handleChangeSize(size: number) {
  changeQuery.size = size
  changeQuery.page = 1
  fetchChanges()
}

/** 从统计卡点「待我审批」直接筛出来 */
function showPendingForMe() {
  changeQuery.onlyPendingForMe = true
  changeQuery.onlyMine = false
  changeQuery.status = 'P'
  activeTab.value = 'changes'
  handleChangeSearch()
}

/* ---------------- 变更单详情 ---------------- */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<PriceChange | null>(null)

async function openDetail(row: PriceChange) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getPriceChangeApi(row.id)
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 审批 / 撤销 ---------------- */
const approveVisible = ref(false)
const approveLoading = ref(false)
const approveTarget = ref<PriceChange | null>(null)
const approveForm = reactive({ result: 'A' as 'A' | 'R', remark: '' })

function openApprove(row: PriceChange, result: 'A' | 'R' = 'A') {
  approveTarget.value = row
  approveForm.result = result
  approveForm.remark = ''
  approveVisible.value = true
}

async function submitApprove() {
  if (!approveTarget.value) return
  if (approveForm.result === 'R' && !approveForm.remark.trim()) {
    ElMessage.warning('驳回时请填写驳回原因')
    return
  }
  approveLoading.value = true
  try {
    await approvePriceChangeApi(
      approveTarget.value.id,
      approveForm.result,
      approveForm.remark.trim() || undefined
    )
    ElMessage.success(approveForm.result === 'A' ? '已通过' : '已驳回')
    approveVisible.value = false
    await fetchChanges()
    await fetchList()
    await fetchSummary()
    if (detailVisible.value) {
      detail.value = await getPriceChangeApi(approveTarget.value.id)
    }
  } finally {
    approveLoading.value = false
  }
}

async function handleCancel(row: PriceChange) {
  try {
    await ElMessageBox.confirm(
      `撤销变更单 ${row.changeNo} 后，涉及的旧价格会恢复成提交前的状态。确定撤销吗？`,
      '撤销确认',
      { type: 'warning', confirmButtonText: '撤销', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await cancelPriceChangeApi(row.id)
    ElMessage.success('已撤销')
    await fetchChanges()
    await fetchList()
    await fetchSummary()
    if (detailVisible.value && detail.value?.id === row.id) {
      detailVisible.value = false
    }
  } catch {
    // 拦截器已提示
  }
}

/* ---------------- 展示辅助 ---------------- */
const STATUS_TAG: Record<string, 'success' | 'warning' | 'danger' | 'info'> = {
  P: 'warning',
  A: 'success',
  R: 'danger',
  C: 'info'
}

function changeStatusTag(status: string) {
  return STATUS_TAG[status] ?? 'info'
}

onMounted(async () => {
  if (!canMaintain.value) return
  await loadDicts()
  await Promise.all([fetchList(), fetchChanges(), fetchSummary()])
})
</script>

<template>
  <div class="page-container">
    <div v-if="!canMaintain" class="card">
      <el-empty description="只有物流专员、物流主管与管理员 / 总经理可以维护物流价格" />
    </div>

    <template v-else>
      <!-- 统计卡 -->
      <div class="stat-row">
        <div class="stat-card hi" @click="showPendingForMe">
          <div class="stat-label">
            <el-icon><WarningFilled /></el-icon>
            等我审批
          </div>
          <div class="stat-value">{{ summary.pendingForMe }}</div>
          <div class="stat-tip">点这里直接筛出来</div>
        </div>
        <div class="stat-card">
          <div class="stat-label">待审批总数</div>
          <div class="stat-value">{{ summary.pendingTotal }}</div>
          <div class="stat-tip">全公司还没处理的价格变更</div>
        </div>
        <div class="stat-card">
          <div class="stat-label">本月已通过</div>
          <div class="stat-value">{{ summary.approvedThisMonth }}</div>
          <div class="stat-tip">审批通过后价格才生效</div>
        </div>
        <div class="stat-card">
          <div class="stat-label">本月已驳回</div>
          <div class="stat-value">{{ summary.rejectedThisMonth }}</div>
          <div class="stat-tip">驳回后旧价自动恢复</div>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2 class="page-title">
            <el-icon><Van /></el-icon>
            物流价格维护
          </h2>
          <div>
            <el-button type="primary" @click="openCreate">
              <el-icon><Plus /></el-icon>
              新增价格
            </el-button>
            <el-button type="success" @click="openBatch">
              <el-icon><DocumentAdd /></el-icon>
              批量设置全国价
            </el-button>
          </div>
        </div>

        <el-alert
          type="info"
          show-icon
          :closable="false"
          style="margin-bottom: 16px"
          title="本页改为审批制：所有改动都会生成一张变更单，审批通过后才写入价格"
        >
          <template #default>
            物流专员提交 → 物流主管审批；物流主管提交 → 总经理 / 管理员审批；管理层提交 → 由<b>另一名</b>管理层审批。
            <b>提交后涉及的旧价格会立即停用</b>，报价暂时报不出这一档，直到审批通过或驳回还原。
          </template>
        </el-alert>

        <el-tabs v-model="activeTab">
          <!-- ================= 价格表 ================= -->
          <el-tab-pane label="价格表" name="prices">
            <div class="filter-bar">
              <el-select
                v-model="query.supplierCode"
                placeholder="全部供应商"
                clearable
                style="width: 150px"
                @change="handleSearch"
              >
                <el-option v-for="s in suppliers" :key="s.code" :label="s.label" :value="s.code" />
              </el-select>

              <el-select
                v-model="query.destProvince"
                placeholder="全部目的地"
                clearable
                filterable
                style="width: 180px"
                @change="handleSearch"
              >
                <el-option v-for="p in provinces" :key="p.name" :label="p.name" :value="p.name" />
              </el-select>

              <el-select
                v-model="query.status"
                placeholder="全部状态"
                clearable
                style="width: 120px"
                @change="handleSearch"
              >
                <el-option label="启用" :value="1" />
                <el-option label="停用" :value="0" />
              </el-select>

              <el-input
                v-model="query.keyword"
                placeholder="搜索目的地省份 / 城市"
                clearable
                style="width: 200px"
                @keyup.enter="handleSearch"
                @clear="handleSearch"
              />

              <el-button type="primary" @click="handleSearch">
                <el-icon><Search /></el-icon>
                查询
              </el-button>
              <el-button @click="handleReset">
                <el-icon><Refresh /></el-icon>
                重置
              </el-button>
            </div>

            <el-table v-loading="loading" :data="list" border stripe>
              <el-table-column prop="supplierName" label="供应商" width="120" />
              <el-table-column prop="originLabel" label="出发地" width="160" />
              <el-table-column label="目的地" min-width="220">
                <template #default="{ row }">
                  <span>{{ row.destLabel }}</span>
                  <el-tag
                    v-if="row.destCity"
                    size="small"
                    type="success"
                    effect="plain"
                    style="margin-left: 6px"
                  >
                    城市级
                  </el-tag>
                  <el-tag v-else size="small" type="info" effect="plain" style="margin-left: 6px">
                    {{ row.zoneLabel }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="首重" width="130" align="right">
                <template #default="{ row }">
                  {{ row.firstWeight }}kg / {{ money(row.firstPrice) }} 元
                </template>
              </el-table-column>
              <el-table-column label="续重" width="130" align="right">
                <template #default="{ row }">
                  {{ row.additionalWeight }}kg / {{ money(row.additionalPrice) }} 元
                </template>
              </el-table-column>
              <el-table-column label="时效" width="90" align="center">
                <template #default="{ row }">
                  {{ row.estimatedDays ? row.estimatedDays + ' 天' : '—' }}
                </template>
              </el-table-column>
              <el-table-column label="状态" width="150" align="center">
                <template #default="{ row }">
                  <el-tooltip
                    v-if="row.pendingChangeNo"
                    :content="`变更单 ${row.pendingChangeNo} 正在审批，通过后新价生效`"
                    placement="top"
                  >
                    <el-tag type="warning" size="small" effect="plain">变更待审</el-tag>
                  </el-tooltip>
                  <el-tag v-else :type="row.status === 1 ? 'success' : 'info'" size="small">
                    {{ row.status === 1 ? '启用' : '停用' }}
                  </el-tag>
                  <div v-if="row.pendingChangeNo" class="pending-no">{{ row.pendingChangeNo }}</div>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="200" align="center" fixed="right">
                <template #default="{ row }">
                  <el-button
                    link
                    type="primary"
                    :disabled="!!row.pendingChangeNo"
                    @click="openEdit(row)"
                  >
                    <el-icon><Edit /></el-icon>改价
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    :disabled="!!row.pendingChangeNo"
                    @click="toggleStatus(row)"
                  >
                    {{ row.status === 1 ? '停用' : '启用' }}
                  </el-button>
                  <el-button
                    link
                    type="danger"
                    :disabled="!!row.pendingChangeNo"
                    @click="handleDelete(row)"
                  >
                    <el-icon><Delete /></el-icon>删价
                  </el-button>
                </template>
              </el-table-column>
            </el-table>

            <div class="pager">
              <el-pagination
                :current-page="query.page"
                :page-size="query.size"
                :total="total"
                :page-sizes="[10, 20, 50, 100]"
                layout="total, sizes, prev, pager, next, jumper"
                background
                @current-change="handlePageChange"
                @size-change="handleSizeChange"
              />
            </div>
          </el-tab-pane>

          <!-- ================= 变更单 ================= -->
          <el-tab-pane name="changes">
            <template #label>
              <span>
                变更单
                <el-badge
                  v-if="summary.pendingForMe > 0"
                  :value="summary.pendingForMe"
                  class="tab-badge"
                />
              </span>
            </template>

            <div class="filter-bar">
              <el-select
                v-model="changeQuery.status"
                placeholder="全部状态"
                clearable
                style="width: 130px"
                @change="handleChangeSearch"
              >
                <el-option label="待审批" value="P" />
                <el-option label="已通过" value="A" />
                <el-option label="已驳回" value="R" />
                <el-option label="已撤销" value="C" />
              </el-select>

              <el-select
                v-model="changeQuery.changeType"
                placeholder="全部类型"
                clearable
                style="width: 150px"
                @change="handleChangeSearch"
              >
                <el-option label="单条新增" value="S" />
                <el-option label="单条修改" value="U" />
                <el-option label="单条删除" value="D" />
                <el-option label="启停变更" value="T" />
                <el-option label="批量设置全国价" value="B" />
              </el-select>

              <el-input
                v-model="changeQuery.keyword"
                placeholder="单号 / 摘要"
                clearable
                style="width: 190px"
                @keyup.enter="handleChangeSearch"
                @clear="handleChangeSearch"
              />

              <el-checkbox v-model="changeQuery.onlyPendingForMe" @change="handleChangeSearch">
                只看待我审批
              </el-checkbox>
              <el-checkbox v-model="changeQuery.onlyMine" @change="handleChangeSearch">
                只看我提交的
              </el-checkbox>

              <el-button type="primary" @click="handleChangeSearch">
                <el-icon><Search /></el-icon>
                查询
              </el-button>
              <el-button @click="handleChangeReset">
                <el-icon><Refresh /></el-icon>
                重置
              </el-button>
            </div>

            <el-table v-loading="changeLoading" :data="changeList" border stripe>
              <el-table-column prop="changeNo" label="单号" width="160">
                <template #default="{ row }">
                  <el-button link type="primary" @click="openDetail(row)">{{ row.changeNo }}</el-button>
                </template>
              </el-table-column>
              <el-table-column label="类型" width="130">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain">{{ row.changeTypeText }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="title" label="摘要" min-width="240" show-overflow-tooltip />
              <el-table-column label="条数" width="70" align="center">
                <template #default="{ row }">{{ row.itemCount }}</template>
              </el-table-column>
              <el-table-column label="申请人" width="150">
                <template #default="{ row }">
                  {{ row.applyUserName }}
                  <span class="muted">（{{ row.applyRoleLabel }}）</span>
                </template>
              </el-table-column>
              <el-table-column label="需谁审批" width="120" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.requiredLevel >= 3 ? 'danger' : 'warning'" effect="plain">
                    {{ row.requiredLevelText }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="状态" width="100" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="changeStatusTag(row.status)">
                    {{ row.statusText }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="提交时间" width="170">
                <template #default="{ row }">{{ formatTime(row.applyTime) }}</template>
              </el-table-column>
              <el-table-column label="操作" width="200" align="center" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="openDetail(row)">详情</el-button>
                  <el-button v-if="row.canApprove" link type="success" @click="openApprove(row, 'A')">
                    <el-icon><CircleCheck /></el-icon>审批
                  </el-button>
                  <el-button v-if="row.canCancel" link type="danger" @click="handleCancel(row)">
                    撤销
                  </el-button>
                </template>
              </el-table-column>
            </el-table>

            <div class="pager">
              <el-pagination
                :current-page="changeQuery.page"
                :page-size="changeQuery.size"
                :total="changeTotal"
                :page-sizes="[10, 20, 50, 100]"
                layout="total, sizes, prev, pager, next, jumper"
                background
                @current-change="handleChangePage"
                @size-change="handleChangeSize"
              />
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </template>

    <!-- 新增 / 编辑（提交变更） -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '提交改价变更' : '提交新增价格变更'"
      width="660px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="供应商" prop="supplierCode">
          <el-select v-model="form.supplierCode" placeholder="请选择供应商" style="width: 100%">
            <el-option v-for="s in suppliers" :key="s.code" :label="s.label" :value="s.code" />
          </el-select>
        </el-form-item>

        <el-form-item label="出发地" required>
          <div class="inline-group">
            <el-select
              v-model="form.originProvince"
              filterable
              style="width: 150px"
              @change="handleOriginProvinceChange"
            >
              <el-option v-for="p in provinces" :key="p.name" :label="p.name" :value="p.name" />
            </el-select>
            <el-select v-model="form.originCity" filterable style="width: 130px">
              <el-option v-for="c in originCities" :key="c" :label="c" :value="c" />
            </el-select>
            <el-input v-model="form.originDistrict" placeholder="区/县" style="width: 120px" />
          </div>
        </el-form-item>

        <el-form-item label="目的地" prop="destProvince">
          <div class="inline-group">
            <el-select
              v-model="form.destProvince"
              placeholder="选择省份"
              filterable
              style="width: 170px"
              @change="handleDestProvinceChange"
            >
              <el-option v-for="p in provinces" :key="p.name" :label="p.name" :value="p.name" />
            </el-select>
            <el-select
              v-model="form.destCity"
              placeholder="全省统一价"
              filterable
              clearable
              style="width: 150px"
            >
              <el-option v-for="c in destCities" :key="c" :label="c" :value="c" />
            </el-select>
          </div>
          <div class="form-tip">城市留空 = 该省所有城市统一价；填了城市则只对这个城市生效，查询时优先于省级价</div>
        </el-form-item>

        <el-form-item label="首重" required>
          <div class="inline-group">
            <el-input-number v-model="form.firstWeight" :min="0.1" :precision="2" :step="0.5" style="width: 130px" />
            <span class="unit">kg 内</span>
            <el-input-number v-model="form.firstPrice" :min="0" :precision="2" :step="1" style="width: 130px" />
            <span class="unit">元</span>
          </div>
        </el-form-item>

        <el-form-item label="续重" required>
          <div class="inline-group">
            <el-input-number v-model="form.additionalWeight" :min="0.1" :precision="2" :step="0.5" style="width: 130px" />
            <span class="unit">kg 加收</span>
            <el-input-number v-model="form.additionalPrice" :min="0" :precision="2" :step="0.5" style="width: 130px" />
            <span class="unit">元</span>
          </div>
        </el-form-item>

        <el-form-item label="预计时效">
          <el-input-number v-model="form.estimatedDays" :min="1" :max="60" style="width: 130px" />
          <span class="unit">天</span>
        </el-form-item>

        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
          <span class="form-tip" style="margin-left: 10px">审批通过后生效</span>
        </el-form-item>

        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" show-word-limit placeholder="如：协议价、大客户折扣" />
        </el-form-item>

        <el-form-item label="变更说明">
          <el-input
            v-model="form.reason"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="为什么调价？审批人据此判断是否合理，建议填写"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">提交审批</el-button>
      </template>
    </el-dialog>

    <!-- 批量设置全国价（提交变更） -->
    <el-drawer v-model="batchVisible" size="68%" destroy-on-close>
      <template #header>
        <div>
          <h3 class="drawer-title">批量设置全国价</h3>
          <p class="drawer-sub">
            一次填完 34 个省级行政区，已存在的省级价格会被覆盖；城市级价格不受影响。整批作为<b>一张变更单</b>提交审批。
          </p>
        </div>
      </template>

      <div class="batch-toolbar">
        <el-select v-model="batch.supplierCode" style="width: 140px" @change="loadExistingBatch">
          <el-option v-for="s in suppliers" :key="s.code" :label="s.label" :value="s.code" />
        </el-select>
        <el-select
          v-model="batch.originProvince"
          filterable
          style="width: 150px"
          @change="handleBatchOriginProvinceChange"
        >
          <el-option v-for="p in provinces" :key="p.name" :label="p.name" :value="p.name" />
        </el-select>
        <el-select v-model="batch.originCity" filterable style="width: 130px" @change="loadExistingBatch">
          <el-option v-for="c in batchOriginCities" :key="c" :label="c" :value="c" />
        </el-select>
        <el-input v-model="batch.originDistrict" placeholder="区/县" style="width: 110px" />
        <el-button :loading="batchLoading" @click="loadExistingBatch">
          <el-icon><Refresh /></el-icon>
          读取现有价格
        </el-button>
      </div>

      <div class="batch-fill">
        <span class="fill-label">按区域一键填充：</span>
        <span class="unit">华东首重</span>
        <el-input-number v-model="fill.firstPrice" :min="0" :precision="2" size="small" style="width: 110px" />
        <span class="unit">元，续重</span>
        <el-input-number v-model="fill.additionalPrice" :min="0" :precision="2" size="small" style="width: 110px" />
        <span class="unit">元/kg</span>
        <el-button size="small" type="primary" plain @click="applyZoneFill">填充全部省份</el-button>
        <span class="fill-tip">其余区域按「华东 + 区域差价」自动算出，填完可逐行微调</span>
      </div>

      <div class="batch-fill">
        <span class="fill-label">变更说明</span>
        <el-input
          v-model="batch.reason"
          placeholder="如：2026 年新一轮协议价，整体上调 1 元"
          maxlength="255"
          style="flex: 1; min-width: 320px"
        />
      </div>

      <el-table
        v-loading="batchLoading"
        :data="batchRows"
        border
        size="small"
        height="calc(100vh - 460px)"
      >
        <el-table-column label="省份" prop="destProvince" width="150" fixed />
        <el-table-column label="区域" prop="zoneLabel" width="80" align="center" />
        <el-table-column label="首重价（元）" width="140">
          <template #default="{ row }">
            <el-input-number
              v-model="row.firstPrice"
              :min="0"
              :precision="2"
              :step="1"
              size="small"
              controls-position="right"
              style="width: 100%"
            />
          </template>
        </el-table-column>
        <el-table-column label="续重价（元/kg）" width="150">
          <template #default="{ row }">
            <el-input-number
              v-model="row.additionalPrice"
              :min="0"
              :precision="2"
              :step="0.5"
              size="small"
              controls-position="right"
              style="width: 100%"
            />
          </template>
        </el-table-column>
        <el-table-column label="时效（天）" width="120">
          <template #default="{ row }">
            <el-input-number
              v-model="row.estimatedDays"
              :min="1"
              :max="60"
              size="small"
              controls-position="right"
              style="width: 100%"
            />
          </template>
        </el-table-column>
        <el-table-column label="启用" width="80" align="center">
          <template #default="{ row }">
            <el-switch v-model="row.status" :active-value="1" :inactive-value="0" />
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="150">
          <template #default="{ row }">
            <el-input v-model="row.remark" size="small" maxlength="50" placeholder="选填" />
          </template>
        </el-table-column>
        <el-table-column label="变更" width="90" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.existingId" size="small" type="warning" effect="plain">改价</el-tag>
            <el-tag v-else size="small" type="info" effect="plain">新增</el-tag>
          </template>
        </el-table-column>
      </el-table>

      <template #footer>
        <div class="drawer-footer">
          <span class="fill-tip">已填写 {{ filledCount }} / {{ batchRows.length }} 个省份</span>
          <div>
            <el-button @click="batchVisible = false">取消</el-button>
            <el-button type="primary" :loading="batchSaving" @click="submitBatch">提交审批</el-button>
          </div>
        </div>
      </template>
    </el-drawer>

    <!-- 变更单详情 -->
    <el-drawer v-model="detailVisible" size="60%" destroy-on-close>
      <template #header>
        <div>
          <h3 class="drawer-title">
            {{ detail?.changeNo }}
            <el-tag v-if="detail" size="small" :type="changeStatusTag(detail.status)" style="margin-left: 8px">
              {{ detail.statusText }}
            </el-tag>
          </h3>
          <p class="drawer-sub">{{ detail?.title }}</p>
        </div>
      </template>

      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-descriptions :column="3" border size="small" class="detail-desc">
            <el-descriptions-item label="变更类型">{{ detail.changeTypeText }}</el-descriptions-item>
            <el-descriptions-item label="条数">{{ detail.itemCount }}</el-descriptions-item>
            <el-descriptions-item label="需谁审批">
              <el-tag size="small" :type="detail.requiredLevel >= 3 ? 'danger' : 'warning'" effect="plain">
                {{ detail.requiredLevelText }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="申请人">
              {{ detail.applyUserName }}（{{ detail.applyRoleLabel }}）
            </el-descriptions-item>
            <el-descriptions-item label="提交时间">{{ formatTime(detail.applyTime) }}</el-descriptions-item>
            <el-descriptions-item label="审批时间">
              {{ detail.approveTime ? formatTime(detail.approveTime) : '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="变更说明" :span="3">{{ detail.reason || '—' }}</el-descriptions-item>
            <el-descriptions-item label="审批人" :span="2">
              {{ detail.approveUserName || '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="审批意见">
              {{ detail.approveRemark || '—' }}
            </el-descriptions-item>
          </el-descriptions>

          <el-alert
            v-if="detail.status === 'P'"
            type="warning"
            show-icon
            :closable="false"
            style="margin: 12px 0"
            title="这张单还没审批：涉及的旧价格已临时停用，通过后写入新价，驳回或撤销则恢复原状态"
          />

          <el-table :data="detail.items" border size="small">
            <el-table-column label="动作" width="80" align="center">
              <template #default="{ row }">
                <el-tag size="small" effect="plain">{{ row.sceneText }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="目的地" min-width="150">
              <template #default="{ row }">{{ row.destLabel }}</template>
            </el-table-column>
            <el-table-column label="改动内容" min-width="300">
              <template #default="{ row }">
                <div v-for="(c, idx) in row.changes" :key="idx" class="change-line">
                  <el-icon v-if="idx === 0"><DocumentChecked /></el-icon>
                  <el-icon v-else style="visibility: hidden"><DocumentChecked /></el-icon>
                  <span>{{ c }}</span>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>
      </div>

      <template #footer>
        <div class="drawer-footer">
          <span class="fill-tip">
            <template v-if="detail">
              提交 {{ formatTime(detail.applyTime) }} · 状态 {{ detail.statusText }}
            </template>
          </span>
          <div>
            <el-button @click="detailVisible = false">关闭</el-button>
            <el-button
              v-if="detail?.canCancel"
              type="danger"
              plain
              @click="handleCancel(detail)"
            >
              撤销
            </el-button>
            <el-button
              v-if="detail?.canApprove"
              type="primary"
              @click="openApprove(detail, 'A')"
            >
              审批
            </el-button>
          </div>
        </div>
      </template>
    </el-drawer>

    <!-- 审批 -->
    <el-dialog v-model="approveVisible" title="审批变更单" width="520px" destroy-on-close>
      <el-form label-width="80px">
        <el-form-item label="变更单">
          <span>{{ approveTarget?.changeNo }}</span>
          <span class="muted" style="margin-left: 8px">{{ approveTarget?.title }}</span>
        </el-form-item>
        <el-form-item label="审批结果">
          <el-radio-group v-model="approveForm.result">
            <el-radio-button value="A">通过</el-radio-button>
            <el-radio-button value="R">驳回</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="审批意见" :required="approveForm.result === 'R'">
          <el-input
            v-model="approveForm.remark"
            type="textarea"
            :rows="3"
            maxlength="255"
            show-word-limit
            :placeholder="approveForm.result === 'R' ? '驳回必须填写原因，提交人会看到' : '选填'"
          />
        </el-form-item>
      </el-form>
      <el-alert
        v-if="approveForm.result === 'A'"
        type="info"
        show-icon
        :closable="false"
        title="通过后立即写入新价格并恢复启用，报价马上能报出新价"
      />
      <el-alert
        v-else
        type="warning"
        show-icon
        :closable="false"
        title="驳回后旧价格恢复成提交前的状态，不会写入任何新价"
      />
      <template #footer>
        <el-button @click="approveVisible = false">取消</el-button>
        <el-button
          :type="approveForm.result === 'A' ? 'primary' : 'danger'"
          :loading="approveLoading"
          @click="submitApprove"
        >
          {{ approveForm.result === 'A' ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-container {
  padding: 20px;
}

.card {
  background-color: #fff;
  padding: 24px;
  border-radius: 8px;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.05);
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20px;
}

.page-title {
  margin: 0;
  font-weight: 600;
  color: #303133;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 18px;
}

/* ---------- 统计卡 ---------- */
.stat-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
  margin-bottom: 16px;
}

.stat-card {
  background: #fff;
  border-radius: 8px;
  padding: 16px 18px;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.05);
  border-left: 3px solid transparent;
}

.stat-card.hi {
  border-left-color: #e6a23c;
  cursor: pointer;
  transition: transform 0.15s;
}

.stat-card.hi:hover {
  transform: translateY(-2px);
}

.stat-label {
  font-size: 13px;
  color: #909399;
  display: flex;
  align-items: center;
  gap: 4px;
}

.stat-value {
  font-size: 26px;
  font-weight: 600;
  color: #303133;
  line-height: 1.4;
  font-variant-numeric: tabular-nums;
}

.stat-tip {
  font-size: 12px;
  color: #c0c4cc;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}

.inline-group {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.unit {
  font-size: 13px;
  color: #606266;
}

.form-tip {
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.6;
  margin-top: 2px;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.pending-no {
  font-size: 11px;
  color: #e6a23c;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  margin-top: 2px;
}

.tab-badge {
  margin-left: 6px;
  vertical-align: middle;
}

.change-line {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  line-height: 1.7;
  font-size: 13px;
}

.change-line .el-icon {
  margin-top: 4px;
  color: #67c23a;
  flex-shrink: 0;
}

.detail-desc {
  margin-bottom: 8px;
}

.drawer-title {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: #303133;
  display: flex;
  align-items: center;
}

.drawer-sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: #909399;
}

.batch-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.batch-fill {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  margin-bottom: 14px;
  background: #f5f7fa;
  border-radius: 6px;
}

.fill-label {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.fill-tip {
  font-size: 12px;
  color: #909399;
}

.drawer-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

@media (max-width: 1200px) {
  .stat-row {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
