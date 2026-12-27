<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search, Van } from '@element-plus/icons-vue'
import {
  changeLogisticsOrderStatusApi,
  confirmLogisticsReturnApi,
  deleteLogisticsOrderApi,
  getLogisticsOrderApi,
  getLogisticsOrderDictApi,
  getLogisticsTaskSummaryApi,
  pageLogisticsTasksApi,
  shipLogisticsOrderApi,
  updateLogisticsOrderApi,
  type LogisticsOrder,
  type LogisticsOrderDict,
  type LogisticsOrderItem,
  type LogisticsOrderSaveParams,
  type LogisticsOrderStatusCode,
  type LogisticsTask,
  type LogisticsTaskSourceType,
  type LogisticsTaskStatusCode,
  type LogisticsTaskSummary
} from '@/api/logistics'
import { getSalesOrderApi, type SalesOrder } from '@/api/order'
import { getRecycleOrderApi, type RecycleOrder } from '@/api/recycle'
import { useUserStore } from '@/stores/user'
import { canMaintainLogisticsOrder, canMaintainRecycle } from '@/utils/role'

const userStore = useUserStore()
/** 物流岗与管理级可做发货物流 / 确认到达 / 编辑 / 取消；查询对所有登录用户开放 */
const canMaintain = computed(() => canMaintainLogisticsOrder(userStore.userInfo))
/** 销售岗与主管级及以上可确认接收退货（与后端回收单写权限同口径） */
const canReceiveRole = computed(
  () => canMaintainRecycle(userStore.userInfo) || canMaintain.value
)

const permissionTip = computed(() => {
  if (canMaintain.value) {
    return '销售订单待发货 → 发货物流；退货待接收 → 确认接收；物流单 → 确认到达 / 取消'
  }
  if (canReceiveRole.value) {
    return '当前账号可确认接收退货；发货物流等物流单操作需物流岗或管理员完成'
  }
  return '当前账号仅可查看物流任务；发货物流、确认接收、确认到达等操作需物流岗 / 销售岗 / 管理员完成'
})

/* ---------------- 状态展示 ---------------- */

type TagType = 'info' | 'primary' | 'success' | 'warning' | 'danger'

const STATUS_META: Record<string, { type: TagType }> = {
  PENDING_SHIP: { type: 'warning' },
  PENDING_RECEIVE: { type: 'warning' },
  RECEIVED: { type: 'success' },
  C: { type: 'info' },
  T: { type: 'primary' },
  A: { type: 'success' },
  X: { type: 'danger' }
}

function statusTagType(status: string): TagType {
  return STATUS_META[status]?.type ?? 'info'
}

function sourceTagType(sourceType: LogisticsTaskSourceType | string): TagType {
  if (sourceType === 'S') return 'primary'
  if (sourceType === 'R') return 'warning'
  return 'info'
}

const taskStatusOptions: Array<{ value: LogisticsTaskStatusCode; label: string }> = [
  { value: 'PENDING_SHIP', label: '待发货' },
  { value: 'PENDING_RECEIVE', label: '待接收' },
  { value: 'RECEIVED', label: '已接收' },
  { value: 'C', label: '已创建' },
  { value: 'T', label: '运输中' },
  { value: 'A', label: '已到达' },
  { value: 'X', label: '已取消' }
]

const sourceOptions: Array<{ value: LogisticsTaskSourceType; label: string }> = [
  { value: 'S', label: '销售订单' },
  { value: 'R', label: '回收退货' },
  { value: 'M', label: '手工单' }
]

/* ---------------- 字典 ---------------- */

const dict = ref<LogisticsOrderDict>({
  suppliers: [],
  statuses: [],
  provinces: [],
  origins: []
})

function citiesOf(province: string): string[] {
  return dict.value.provinces.find((p) => p.name === province)?.cities ?? []
}

async function loadDict() {
  try {
    dict.value = await getLogisticsOrderDictApi()
  } catch {
    // 字典失败不阻塞列表；下拉为空时用户仍可搜索单号
  }
}

/* ---------------- 统计卡 ---------------- */

const summary = ref<LogisticsTaskSummary>({
  total: 0,
  pendingShip: 0,
  pendingReceive: 0,
  receivedReturn: 0,
  created: 0,
  inTransit: 0,
  arrived: 0,
  cancelled: 0,
  monthCreated: 0,
  monthArrived: 0
})

const statCards = computed(() => [
  {
    key: '' as const,
    label: '全部任务',
    value: summary.value.total,
    sub: `物流单 ${summary.value.created + summary.value.inTransit + summary.value.arrived} 单 · 已取消 ${summary.value.cancelled}`,
    color: '#409eff'
  },
  {
    key: 'PENDING_SHIP' as const,
    label: '待发货',
    value: summary.value.pendingShip,
    sub: '销售订单待发货',
    color: '#e6a23c'
  },
  {
    key: 'PENDING_RECEIVE' as const,
    label: '待接收',
    value: summary.value.pendingReceive,
    sub: `已接收 ${summary.value.receivedReturn} 单待验货`,
    color: '#f56c6c'
  },
  {
    key: 'T' as const,
    label: '运输中',
    value: summary.value.inTransit,
    sub: `本月新增物流单 ${summary.value.monthCreated} 单`,
    color: '#409eff'
  },
  {
    key: 'A' as const,
    label: '已到达',
    value: summary.value.arrived,
    sub: `本月到达 ${summary.value.monthArrived} 单`,
    color: '#67c23a'
  }
])

async function loadSummary() {
  try {
    summary.value = await getLogisticsTaskSummaryApi()
  } catch {
    // 统计失败不影响列表
  }
}

/* ---------------- 列表 ---------------- */

const loading = ref(false)
const list = ref<LogisticsTask[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(10)

const query = reactive({
  keyword: '',
  sourceType: '' as LogisticsTaskSourceType | '',
  status: '' as LogisticsTaskStatusCode | '',
  dateRange: [] as string[]
})

async function loadList() {
  loading.value = true
  try {
    const res = await pageLogisticsTasksApi({
      page: pageNo.value,
      size: pageSize.value,
      keyword: query.keyword.trim() || undefined,
      sourceType: query.sourceType || undefined,
      status: query.status || undefined,
      startDate: query.dateRange?.[0] || undefined,
      endDate: query.dateRange?.[1] || undefined
    })
    list.value = res.records
    total.value = res.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function refresh() {
  await Promise.all([loadList(), loadSummary()])
}

function doSearch() {
  pageNo.value = 1
  loadList()
}

function resetQuery() {
  query.keyword = ''
  query.sourceType = ''
  query.status = ''
  query.dateRange = []
  doSearch()
}

/** 点统计卡 = 按该统一状态筛选；再点一次「全部」恢复 */
function pickStatus(key: string) {
  query.status = key as LogisticsTaskStatusCode | ''
  doSearch()
}

function handlePageChange(value: number) {
  pageNo.value = value
  loadList()
}

function handleSizeChange(value: number) {
  pageSize.value = value
  pageNo.value = 1
  loadList()
}

/* ---------------- 时间 / 金额展示 ---------------- */

function formatTime(value?: string | null) {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

function money(value?: number | null) {
  if (value === null || value === undefined) return '—'
  return value.toFixed(2)
}

/* ---------------- 详情抽屉（按来源分三种展示） ---------------- */

const detailVisible = ref(false)
const detailLoading = ref(false)
const detailTask = ref<LogisticsTask | null>(null)
const detailLogistics = ref<LogisticsOrder | null>(null)
const detailSale = ref<SalesOrder | null>(null)
const detailRecycle = ref<RecycleOrder | null>(null)

async function openDetail(row: LogisticsTask) {
  detailVisible.value = true
  detailLoading.value = true
  detailTask.value = row
  detailLogistics.value = null
  detailSale.value = null
  detailRecycle.value = null
  try {
    if (row.kind === 'LOGISTICS' && row.logisticsId) {
      detailLogistics.value = await getLogisticsOrderApi(row.logisticsId)
    } else if (row.kind === 'SALE' && row.sourceId) {
      detailSale.value = await getSalesOrderApi(row.sourceId)
    } else if (row.kind === 'RETURN' && row.sourceId) {
      detailRecycle.value = await getRecycleOrderApi(row.sourceId)
    }
  } catch {
    ElMessage.error('详情加载失败')
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 物流单状态操作（确认到达 / 发货 / 取消 / 删除） ---------------- */

function logisticsIdOf(row: LogisticsTask): number {
  return (row.logisticsId ?? 0) as number
}

async function advance(row: LogisticsTask) {
  if (!row.nextStatus) return
  const action = row.nextStatusText ?? '更新状态'
  try {
    await ElMessageBox.confirm(
      `确定把物流单 ${row.orderNo} 标记为「${action}」吗？`,
      action,
      { type: 'warning', confirmButtonText: action.startsWith('确认') ? action : `确认${action}`, cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  await changeLogisticsOrderStatusApi(logisticsIdOf(row), row.nextStatus as LogisticsOrderStatusCode)
  ElMessage.success(`已${action}`)
  await refresh()
}

async function cancelOrder(row: LogisticsTask) {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt(
      `取消后不可恢复。可填写原因，会记到单据备注里。`,
      `取消物流单 ${row.orderNo}`,
      {
        confirmButtonText: '确认取消',
        cancelButtonText: '再想想',
        inputPlaceholder: '如：客户改地址 / 快递拒收（可留空）',
        inputValue: ''
      }
    )
    remark = result.value ?? ''
  } catch {
    return
  }
  await changeLogisticsOrderStatusApi(logisticsIdOf(row), 'X', remark.trim() || undefined)
  ElMessage.success('已取消')
  await refresh()
}

async function removeOrder(row: LogisticsTask) {
  try {
    await ElMessageBox.confirm(
      `确定删除物流单 ${row.orderNo} 吗？删除后不可恢复。`,
      '删除物流单',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  await deleteLogisticsOrderApi(logisticsIdOf(row))
  ElMessage.success('已删除')
  await refresh()
}

/* ---------------- 销售待发货 → 发货物流 ---------------- */

interface ShipForm {
  orderId: number
  orderNo: string
  destProvince: string
  destCity: string
  destDistrict: string
  destAddress: string
  receiverName: string
  receiverPhone: string
  supplierCode: string
  waybillNo: string
  freightAmount: number | undefined
  originProvince: string
  originCity: string
  originDistrict: string
  remark: string
}

const shipVisible = ref(false)
const shipLoading = ref(false)
const shipSubmitting = ref(false)
const shipSale = ref<SalesOrder | null>(null)
const shipForm = reactive<ShipForm>({
  orderId: 0,
  orderNo: '',
  destProvince: '',
  destCity: '',
  destDistrict: '',
  destAddress: '',
  receiverName: '',
  receiverPhone: '',
  supplierCode: '',
  waybillNo: '',
  freightAmount: undefined,
  originProvince: '上海市',
  originCity: '上海市',
  originDistrict: '浦东新区',
  remark: ''
})

const shipOriginCities = computed(() => citiesOf(shipForm.originProvince))
const shipDestCities = computed(() => citiesOf(shipForm.destProvince))

/**
 * 收货地址回填：优先用销售单的省 / 市 / 区 / 门牌；
 * 老订单只有一整串 receiverAddress 时按空格拆词匹配省份 / 城市 / 区县，剩下的当门牌号。
 */
function resolveAddress(
  province?: string | null,
  city?: string | null,
  district?: string | null,
  detail?: string | null,
  full?: string | null
) {
  let p = (province ?? '').trim()
  let c = (city ?? '').trim()
  let d = (district ?? '').trim()
  let addr = (detail ?? '').trim()
  const tokens = (full ?? '').trim().split(/\s+/).filter(Boolean)
  let idx = 0
  const tok = () => tokens[idx] ?? ''

  if (!p && tok()) {
    const first = tok()
    const hit = dict.value.provinces.find((x) => first === x.name || first.startsWith(x.name))
    if (hit) {
      p = hit.name
      idx++
    }
  }
  const cities = citiesOf(p)
  if (p && (!c || c === '市辖区' || c === '县') && tok()) {
    if (cities.includes(tok())) {
      c = tok()
      idx++
    } else {
      c = cities[0] ?? p
    }
  }
  if (d && tok() === d) idx++
  if (!d && tok()) {
    d = tok()
    idx++
  }
  if (!addr) addr = tokens.slice(idx).join(' ')
  if (p && (!c || c === '市辖区' || c === '县')) c = cities[0] ?? p
  return { province: p, city: c, district: d, address: addr }
}

async function openShip(row: LogisticsTask) {
  if (!row.sourceId) return
  shipLoading.value = true
  shipVisible.value = true
  shipSale.value = null
  try {
    const sale = await getSalesOrderApi(row.sourceId)
    shipSale.value = sale
    const addr = resolveAddress(
      sale.province,
      sale.city,
      sale.district,
      sale.addressDetail,
      sale.receiverAddress
    )
    Object.assign(shipForm, {
      orderId: sale.id,
      orderNo: sale.orderNo,
      destProvince: addr.province,
      destCity: addr.city,
      destDistrict: addr.district,
      destAddress: addr.address,
      receiverName: sale.customerName ?? '',
      receiverPhone: sale.customerPhone ?? '',
      supplierCode: '',
      waybillNo: '',
      freightAmount: sale.freightAmount ?? undefined,
      originProvince: '上海市',
      originCity: '上海市',
      originDistrict: '浦东新区',
      remark: ''
    })
  } catch {
    ElMessage.error('销售订单详情加载失败，无法发货')
    shipVisible.value = false
  } finally {
    shipLoading.value = false
  }
}

function handleShipOriginProvinceChange(value: string) {
  const cities = citiesOf(value)
  shipForm.originCity = cities[0] ?? value
  shipForm.originDistrict = ''
}

function handleShipDestProvinceChange(value: string) {
  const cities = citiesOf(value)
  shipForm.destCity = cities[0] ?? value
  shipForm.destDistrict = ''
}

async function submitShip() {
  if (!shipForm.destProvince) {
    ElMessage.warning('请选择收货省份')
    return
  }
  shipSubmitting.value = true
  try {
    await shipLogisticsOrderApi({
      orderId: shipForm.orderId,
      supplierCode: shipForm.supplierCode || undefined,
      waybillNo: shipForm.waybillNo.trim() || undefined,
      originProvince: shipForm.originProvince || undefined,
      originCity: shipForm.originCity || undefined,
      originDistrict: shipForm.originDistrict || undefined,
      destProvince: shipForm.destProvince,
      destCity: shipForm.destCity || undefined,
      destDistrict: shipForm.destDistrict || undefined,
      destAddress: shipForm.destAddress.trim() || undefined,
      receiverName: shipForm.receiverName.trim() || undefined,
      receiverPhone: shipForm.receiverPhone.trim() || undefined,
      freightAmount: shipForm.freightAmount ?? null,
      remark: shipForm.remark.trim() || undefined
    })
    ElMessage.success('已发货，物流单已生成，销售订单转为已发货')
    shipVisible.value = false
    detailVisible.value = false
    await refresh()
  } finally {
    shipSubmitting.value = false
  }
}

/* ---------------- 退货（回收单）待接收 → 确认接收 ---------------- */

const receiveVisible = ref(false)
const receiveSubmitting = ref(false)
const receiveRow = ref<LogisticsTask | null>(null)
const receiveForm = reactive({
  expressCompany: '',
  trackingNo: ''
})

function openReceive(row: LogisticsTask) {
  receiveRow.value = row
  receiveForm.expressCompany = row.expressCompany || ''
  receiveForm.trackingNo = row.trackingNo || ''
  receiveVisible.value = true
}

async function submitReceive() {
  if (!receiveRow.value?.sourceId) return
  receiveSubmitting.value = true
  try {
    await confirmLogisticsReturnApi(receiveRow.value.sourceId, {
      expressCompany: receiveForm.expressCompany.trim(),
      trackingNo: receiveForm.trackingNo.trim()
    })
    ElMessage.success('已确认接收，退货单进入待验货')
    receiveVisible.value = false
    detailVisible.value = false
    await refresh()
  } finally {
    receiveSubmitting.value = false
  }
}

/* ---------------- 日志单编辑（仅历史手工「已创建 C」单保留） ---------------- */

const editVisible = ref(false)
const editSubmitting = ref(false)
const editItems = ref<LogisticsOrderItem[]>([])

const editForm = reactive({
  id: 0,
  orderNo: '',
  supplierCode: '',
  waybillNo: '',
  originProvince: '上海市',
  originCity: '上海市',
  originDistrict: '浦东新区',
  destProvince: '',
  destCity: '',
  destDistrict: '',
  destAddress: '',
  receiverName: '',
  receiverPhone: '',
  freightAmount: undefined as number | undefined,
  remark: ''
})

const editOriginCities = computed(() => citiesOf(editForm.originProvince))
const editDestCities = computed(() => citiesOf(editForm.destProvince))

async function openEdit(row: LogisticsTask) {
  try {
    const data = await getLogisticsOrderApi(logisticsIdOf(row))
    editItems.value = data.items ?? []
    Object.assign(editForm, {
      id: data.id,
      orderNo: data.orderNo,
      supplierCode: data.supplierCode ?? '',
      waybillNo: data.waybillNo ?? '',
      originProvince: data.originProvince,
      originCity: data.originCity,
      originDistrict: data.originDistrict ?? '',
      destProvince: data.destProvince,
      destCity: data.destCity ?? '',
      destDistrict: data.destDistrict ?? '',
      destAddress: data.destAddress ?? '',
      receiverName: data.receiverName ?? '',
      receiverPhone: data.receiverPhone ?? '',
      freightAmount: data.freightAmount ?? undefined,
      remark: data.remark ?? ''
    })
    editVisible.value = true
  } catch {
    ElMessage.error('物流单详情加载失败，无法编辑')
  }
}

function handleEditOriginProvinceChange(value: string) {
  const cities = citiesOf(value)
  editForm.originCity = cities[0] ?? value
  editForm.originDistrict = ''
}

function handleEditDestProvinceChange(value: string) {
  const cities = citiesOf(value)
  editForm.destCity = cities[0] ?? value
  editForm.destDistrict = ''
}

async function submitEdit() {
  if (!editForm.destProvince) {
    ElMessage.warning('请选择收货省份')
    return
  }
  const items = editItems.value
    .filter((item) => item.productId != null || (item.productName ?? '').length > 0)
    .map((item) => ({
      productId: (item.productId ?? 0) as number,
      quantity: item.quantity,
      remark: (item.remark ?? undefined) || undefined
    }))
  editSubmitting.value = true
  try {
    await updateLogisticsOrderApi(editForm.id, {
      orderNo: editForm.orderNo.trim() || undefined,
      supplierCode: editForm.supplierCode || undefined,
      waybillNo: editForm.waybillNo.trim() || undefined,
      originProvince: editForm.originProvince || undefined,
      originCity: editForm.originCity || undefined,
      originDistrict: editForm.originDistrict || undefined,
      destProvince: editForm.destProvince,
      destCity: editForm.destCity || undefined,
      destDistrict: editForm.destDistrict || undefined,
      destAddress: editForm.destAddress.trim() || undefined,
      receiverName: editForm.receiverName.trim() || undefined,
      receiverPhone: editForm.receiverPhone.trim() || undefined,
      freightAmount: editForm.freightAmount ?? null,
      remark: editForm.remark.trim() || undefined,
      items
    } as LogisticsOrderSaveParams)
    ElMessage.success('保存成功')
    editVisible.value = false
    await refresh()
  } finally {
    editSubmitting.value = false
  }
}

onMounted(async () => {
  await loadDict()
  await refresh()
})
</script>

<template>
  <div class="page-container">
    <!-- 统计卡：点一下按该状态筛选 -->
    <div class="stat-grid">
      <div
        v-for="card in statCards"
        :key="card.key"
        class="stat-card"
        :class="{ active: query.status === card.key }"
        :style="{ '--card-color': card.color }"
        @click="pickStatus(card.key)"
      >
        <div class="stat-label">{{ card.label }}</div>
        <div class="stat-value">{{ card.value }}</div>
        <div class="stat-sub">{{ card.sub }}</div>
      </div>
    </div>

    <!-- 查询条件 -->
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Van /></el-icon>
          物流单列表
        </h2>
        <div class="head-actions">
          <span class="head-tip">{{ permissionTip }}</span>
        </div>
      </div>

      <div class="query-form">
        <div class="field">
          <label>关键字</label>
          <el-input
            v-model="query.keyword"
            placeholder="单号 / 来源单号 / 运单号 / 收件人 / 电话 / 商品名"
            clearable
            style="width: 280px"
            @keyup.enter="doSearch"
          />
        </div>

        <div class="field">
          <label>来源</label>
          <el-select v-model="query.sourceType" clearable placeholder="全部" style="width: 130px">
            <el-option v-for="s in sourceOptions" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </div>

        <div class="field">
          <label>状态</label>
          <el-select v-model="query.status" clearable placeholder="全部" style="width: 132px">
            <el-option v-for="s in taskStatusOptions" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </div>

        <div class="field">
          <label>创建日期</label>
          <el-date-picker
            v-model="query.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 250px"
          />
        </div>

        <div class="field actions">
          <el-button type="primary" :loading="loading" @click="doSearch">
            <el-icon><Search /></el-icon>
            查询
          </el-button>
          <el-button @click="resetQuery">
            <el-icon><Refresh /></el-icon>
            重置
          </el-button>
        </div>
      </div>
    </div>

    <!-- 混合任务列表：销售待发货 + 物流单 + 回收（退货）待接收 -->
    <div class="card table-card">
      <el-table v-loading="loading" :data="list" row-key="key" stripe>
        <el-table-column label="单号 / 来源" min-width="134">
          <template #default="{ row }">
            <div class="cell-main">
              <el-button link type="primary" class="no-btn" @click="openDetail(row)">
                {{ row.orderNo }}
              </el-button>
            </div>
            <div class="cell-sub source-line">
              <el-tag size="small" effect="plain" :type="sourceTagType(row.sourceType)">
                {{ row.sourceTypeText }}
              </el-tag>
              <span v-if="row.kind === 'LOGISTICS' && row.sourceNo" class="source-no">
                {{ row.sourceNo }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="86">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" effect="light" size="small">
              {{ row.statusText }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="物流 / 运单" min-width="128">
          <template #default="{ row }">
            <template v-if="row.kind === 'LOGISTICS'">
              <div class="cell-main">{{ row.supplierName || '未指定' }}</div>
              <div class="cell-sub">{{ row.waybillNo || '未填运单号' }}</div>
            </template>
            <template v-else-if="row.kind === 'RETURN'">
              <div class="cell-main">{{ row.expressCompany || '客户寄回' }}</div>
              <div class="cell-sub">{{ row.trackingNo || '客户未填快递单号' }}</div>
            </template>
            <template v-else>
              <div class="cell-main muted">尚未发货</div>
              <div class="cell-sub">发货后生成物流单</div>
            </template>
          </template>
        </el-table-column>

        <el-table-column label="路线" min-width="136">
          <template #default="{ row }">
            <div class="cell-main">{{ row.originLabel }} → {{ row.destLabel }}</div>
            <div class="cell-sub">{{ row.destAddress || (row.kind === 'RETURN' ? '客户寄回工作室' : '未填详细地址') }}</div>
          </template>
        </el-table-column>

        <el-table-column label="手办" min-width="136">
          <template #default="{ row }">
            <div class="cell-main">{{ row.productSummary || '—' }}</div>
            <div class="cell-sub">{{ row.totalQuantity ?? 0 }} 件 · {{ row.weightLabel || '—' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="收件人 / 客户" min-width="112">
          <template #default="{ row }">
            <div class="cell-main">{{ row.receiverName || '—' }}</div>
            <div class="cell-sub">{{ row.receiverPhone || row.receiverPhoneMasked || '' }}</div>
          </template>
        </el-table-column>

        <el-table-column prop="operator" label="经办人" width="92">
          <template #default="{ row }">{{ row.operator || '—' }}</template>
        </el-table-column>

        <el-table-column label="创建时间" width="126">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>

        <el-table-column label="操作" width="164" fixed="right" class-name="action-cell">
          <template #default="{ row }">
            <!-- 销售待发货：发货物流 -->
            <template v-if="row.kind === 'SALE'">
              <el-button v-if="row.canShip" link type="primary" @click="openShip(row)">发货物流</el-button>
              <el-button link @click="openDetail(row)">详情</el-button>
            </template>

            <!-- 回收（退货）待接收：确认接收 -->
            <template v-else-if="row.kind === 'RETURN'">
              <el-button v-if="row.canConfirmReceive" link type="primary" @click="openReceive(row)">
                确认接收
              </el-button>
              <el-button link @click="openDetail(row)">详情</el-button>
            </template>

            <!-- 已生成的物流单 -->
            <template v-else>
              <el-button link type="primary" @click="openDetail(row)">详情</el-button>
              <el-button v-if="canMaintain && row.nextStatus" link type="primary" @click="advance(row)">
                {{ row.nextStatusText }}
              </el-button>
              <el-button v-if="canMaintain && row.canEdit" link @click="openEdit(row)">编辑</el-button>
              <el-dropdown
                v-if="canMaintain && (row.canCancel || row.canDelete)"
                trigger="click"
                @command="(cmd: string) => (cmd === 'cancel' ? cancelOrder(row) : removeOrder(row))"
              >
                <el-button link type="info">更多</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-if="row.canCancel" command="cancel">取消物流单</el-dropdown-item>
                    <el-dropdown-item v-if="row.canDelete" command="delete" divided>
                      删除
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </template>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <span class="pager-tip">
          共 {{ total }} 条<template v-if="summary.cancelled">（其中已取消物流单 {{ summary.cancelled }} 条）</template>
        </span>
        <el-pagination
          :current-page="pageNo"
          :page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="sizes, prev, pager, next, jumper"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" title="物流任务详情" size="580px">
      <div v-loading="detailLoading">
        <template v-if="detailTask">
          <div class="detail-head">
            <div>
              <span class="detail-no">{{ detailTask.orderNo }}</span>
              <el-tag :type="statusTagType(detailTask.status)" effect="light" size="small">
                {{ detailTask.statusText }}
              </el-tag>
              <el-tag
                size="small"
                effect="plain"
                :type="sourceTagType(detailTask.sourceType)"
                class="detail-source"
              >
                {{ detailTask.sourceTypeText }}
              </el-tag>
            </div>
            <div class="detail-route">{{ detailTask.originLabel }} → {{ detailTask.destLabel }}</div>
          </div>

          <!-- 物流单详情 -->
          <template v-if="detailLogistics">
            <el-descriptions :column="2" border size="small" class="detail-desc">
              <el-descriptions-item label="来源" :span="2">
                {{ detailLogistics.sourceTypeText || detailTask.sourceTypeText }}
                <span v-if="detailLogistics.sourceNo" class="muted"> · 来源单号 {{ detailLogistics.sourceNo }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="物流供应商">{{ detailLogistics.supplierName }}</el-descriptions-item>
              <el-descriptions-item label="运单号">{{ detailLogistics.waybillNo || '—' }}</el-descriptions-item>
              <el-descriptions-item label="件数 / 重量">
                {{ detailLogistics.totalQuantity }} 件 · {{ detailLogistics.weightLabel }}
              </el-descriptions-item>
              <el-descriptions-item label="运费">
                {{ detailLogistics.freightAmount === null || detailLogistics.freightAmount === undefined ? '—' : `¥${money(detailLogistics.freightAmount)}` }}
              </el-descriptions-item>
              <el-descriptions-item label="收件人">{{ detailLogistics.receiverName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="电话">{{ detailLogistics.receiverPhone || '—' }}</el-descriptions-item>
              <el-descriptions-item label="详细地址" :span="2">
                {{ detailLogistics.destAddress || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="经办人">{{ detailLogistics.operator || '—' }}</el-descriptions-item>
              <el-descriptions-item label="创建时间">{{ formatTime(detailLogistics.createTime) }}</el-descriptions-item>
              <el-descriptions-item label="发货时间">{{ formatTime(detailLogistics.shipTime) }}</el-descriptions-item>
              <el-descriptions-item label="到达时间">{{ formatTime(detailLogistics.arriveTime) }}</el-descriptions-item>
              <el-descriptions-item label="备注" :span="2">
                <span class="remark-text">{{ detailLogistics.remark || '—' }}</span>
              </el-descriptions-item>
            </el-descriptions>

            <h3 class="detail-subtitle">
              手办明细（{{ detailLogistics.itemCount ?? detailLogistics.items?.length ?? 0 }} 款）
            </h3>
            <el-table :data="detailLogistics.items ?? []" size="small" border>
              <el-table-column prop="productName" label="手办" min-width="180">
                <template #default="{ row }">
                  <div class="cell-main">{{ row.productName }}</div>
                  <div class="cell-sub">{{ row.productCode || '无货号' }}</div>
                </template>
              </el-table-column>
              <el-table-column prop="quantity" label="件数" width="70" align="center" />
              <el-table-column label="重量" width="90" align="right">
                <template #default="{ row }">{{ row.weightLabel }}</template>
              </el-table-column>
            </el-table>
          </template>

          <!-- 销售订单详情 -->
          <template v-else-if="detailSale">
            <el-descriptions :column="2" border size="small" class="detail-desc">
              <el-descriptions-item label="销售单号">{{ detailSale.orderNo }}</el-descriptions-item>
              <el-descriptions-item label="订单状态">{{ detailSale.statusText }}</el-descriptions-item>
              <el-descriptions-item label="销售渠道">{{ detailSale.channelText }}</el-descriptions-item>
              <el-descriptions-item label="下单时间">{{ formatTime(detailSale.orderTime) }}</el-descriptions-item>
              <el-descriptions-item label="客户">{{ detailSale.customerName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="电话">
                {{ detailSale.customerPhone || detailSale.customerPhoneMasked || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="发货仓库" :span="2">
                {{ detailSale.warehouseName || '—' }}（{{ detailSale.warehouseAddress || '未维护地址' }}）
              </el-descriptions-item>
              <el-descriptions-item label="收货地址" :span="2">
                {{ detailSale.receiverAddress || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="订单金额">
                ¥{{ money(detailSale.payAmount) }}（运费 ¥{{ money(detailSale.freightAmount) }}）
              </el-descriptions-item>
              <el-descriptions-item label="经办人">{{ detailSale.operator || '—' }}</el-descriptions-item>
              <el-descriptions-item label="备注" :span="2">
                <span class="remark-text">{{ detailSale.remark || '—' }}</span>
              </el-descriptions-item>
            </el-descriptions>

            <h3 class="detail-subtitle">
              手办明细（{{ detailSale.items?.length ?? detailSale.itemCount ?? 0 }} 款 · 共
              {{ detailSale.totalQuantity ?? 0 }} 件）
            </h3>
            <el-table :data="detailSale.items ?? []" size="small" border>
              <el-table-column prop="productName" label="手办" min-width="180">
                <template #default="{ row }">
                  <div class="cell-main">{{ row.productName }}</div>
                  <div class="cell-sub">{{ row.productCode || '无货号' }}</div>
                </template>
              </el-table-column>
              <el-table-column prop="quantity" label="件数" width="66" align="center" />
              <el-table-column label="成交单价" width="90" align="right">
                <template #default="{ row }">¥{{ money(row.unitPrice) }}</template>
              </el-table-column>
              <el-table-column label="小计" width="90" align="right">
                <template #default="{ row }">¥{{ money(row.amount) }}</template>
              </el-table-column>
            </el-table>
          </template>

          <!-- 回收单（退货）详情 -->
          <template v-else-if="detailRecycle">
            <el-descriptions :column="2" border size="small" class="detail-desc">
              <el-descriptions-item label="回收单号">{{ detailRecycle.recycleNo }}</el-descriptions-item>
              <el-descriptions-item label="状态">{{ detailRecycle.statusText }}</el-descriptions-item>
              <el-descriptions-item label="客户">{{ detailRecycle.customerName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="电话">
                {{ detailRecycle.customerPhone || detailRecycle.customerPhoneMasked || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="回收商品" :span="2">{{ detailRecycle.itemName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="成色">{{ detailRecycle.itemConditionText || '—' }}</el-descriptions-item>
              <el-descriptions-item label="件数">{{ detailRecycle.quantity ?? '—' }}</el-descriptions-item>
              <el-descriptions-item label="快递公司">{{ detailRecycle.expressCompany || '—' }}</el-descriptions-item>
              <el-descriptions-item label="快递单号">{{ detailRecycle.trackingNo || '—' }}</el-descriptions-item>
              <el-descriptions-item label="确认收货时间">
                {{ formatTime(detailRecycle.receivedTime) }}
              </el-descriptions-item>
              <el-descriptions-item label="经办人">{{ detailRecycle.operator || '—' }}</el-descriptions-item>
              <el-descriptions-item label="建单时间" :span="2">
                {{ formatTime(detailRecycle.createTime) }}
              </el-descriptions-item>
              <el-descriptions-item label="备注" :span="2">
                <span class="remark-text">{{ detailRecycle.remark || '—' }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </template>

          <div class="drawer-actions">
            <el-button v-if="detailTask.canShip" type="primary" @click="openShip(detailTask)">
              发货物流
            </el-button>
            <el-button v-if="detailTask.canConfirmReceive" type="primary" @click="openReceive(detailTask)">
              确认接收
            </el-button>
            <template v-if="detailTask.kind === 'LOGISTICS'">
              <el-button
                v-if="canMaintain && detailLogistics?.nextStatus"
                type="primary"
                @click="advance(detailTask)"
              >
                {{ detailLogistics.nextStatusText }}
              </el-button>
              <el-button v-if="canMaintain && detailLogistics?.canEdit" @click="openEdit(detailTask)">
                编辑
              </el-button>
            </template>
          </div>
        </template>
      </div>
    </el-drawer>

    <!-- 发货物流弹窗（销售待发货行） -->
    <el-dialog
      v-model="shipVisible"
      :title="`发货物流 · ${shipForm.orderNo}`"
      width="900px"
      destroy-on-close
      :close-on-click-modal="false"
      class="ship-dialog"
    >
      <div v-loading="shipLoading">
        <el-alert type="info" :closable="false" show-icon class="ship-tip">
          <template #title>
            发货后生成物流单（运输中）并回写销售订单为「已发货」；物流明细按销售单明细快照生成，提交后不可修改明细。
          </template>
        </el-alert>

        <div class="form-section ship-section">销售单手办（{{ shipSale?.totalQuantity ?? 0 }} 件）</div>
        <el-table :data="shipSale?.items ?? []" size="small" border class="items-table ship-items">
          <el-table-column label="手办" min-width="240">
            <template #default="{ row }">
              <div class="cell-main">{{ row.productName }}</div>
              <div class="cell-sub">{{ row.productCode || '无货号' }}</div>
            </template>
          </el-table-column>
          <el-table-column prop="quantity" label="件数" width="80" align="center" />
          <el-table-column label="成交单价" width="100" align="right">
            <template #default="{ row }">¥{{ money(row.unitPrice) }}</template>
          </el-table-column>
        </el-table>

        <el-form :model="shipForm" label-width="92px" class="order-form">
          <div class="form-section">物流信息</div>
          <el-row :gutter="16">
            <el-col :span="8">
              <el-form-item label="物流供应商">
                <el-select v-model="shipForm.supplierCode" clearable placeholder="选择快递公司" style="width: 100%">
                  <el-option v-for="s in dict.suppliers" :key="s.code" :label="s.label" :value="s.code" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="运单号">
                <el-input v-model="shipForm.waybillNo" placeholder="快递单号，可后补" />
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="运费（元）">
                <el-input-number
                  v-model="shipForm.freightAmount"
                  :min="0"
                  :precision="2"
                  :step="1"
                  style="width: 100%"
                  controls-position="right"
                />
              </el-form-item>
            </el-col>
          </el-row>

          <div class="form-section">发货地</div>
          <el-row :gutter="16">
            <el-col :span="8">
              <el-form-item label="省">
                <el-select v-model="shipForm.originProvince" filterable placeholder="选择省份" style="width: 100%" @change="handleShipOriginProvinceChange">
                  <el-option v-for="p in dict.provinces" :key="p.name" :label="p.name" :value="p.name" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="市">
                <el-select v-model="shipForm.originCity" filterable placeholder="选择城市" style="width: 100%">
                  <el-option v-for="c in shipOriginCities" :key="c" :label="c" :value="c" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="区 / 县">
                <el-input v-model="shipForm.originDistrict" placeholder="选填" />
              </el-form-item>
            </el-col>
          </el-row>

          <div class="form-section">收货地</div>
          <el-row :gutter="16">
            <el-col :span="8">
              <el-form-item label="省" required>
                <el-select v-model="shipForm.destProvince" filterable placeholder="选择省份" style="width: 100%" @change="handleShipDestProvinceChange">
                  <el-option v-for="p in dict.provinces" :key="p.name" :label="p.name" :value="p.name" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="市">
                <el-select v-model="shipForm.destCity" filterable placeholder="选择城市" style="width: 100%">
                  <el-option v-for="c in shipDestCities" :key="c" :label="c" :value="c" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="8">
              <el-form-item label="区 / 县">
                <el-input v-model="shipForm.destDistrict" placeholder="选填" />
              </el-form-item>
            </el-col>
            <el-col :span="24">
              <el-form-item label="详细地址">
                <el-input v-model="shipForm.destAddress" placeholder="街道、门牌号、楼栋" />
              </el-form-item>
            </el-col>
          </el-row>

          <div class="form-section">收件人</div>
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item label="姓名">
                <el-input v-model="shipForm.receiverName" placeholder="收件人姓名" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="电话">
                <el-input v-model="shipForm.receiverPhone" placeholder="联系电话" />
              </el-form-item>
            </el-col>
          </el-row>

          <el-form-item label="备注" class="remark-item">
            <el-input v-model="shipForm.remark" type="textarea" :rows="2" placeholder="选填" />
          </el-form-item>
        </el-form>
      </div>

      <template #footer>
        <el-button @click="shipVisible = false">取消</el-button>
        <el-button type="primary" :loading="shipSubmitting" @click="submitShip">确认发货</el-button>
      </template>
    </el-dialog>

    <!-- 退货确认接收弹窗 -->
    <el-dialog
      v-model="receiveVisible"
      :title="`确认接收 · ${receiveRow?.orderNo ?? ''}`"
      width="540px"
      :close-on-click-modal="false"
    >
      <div v-if="receiveRow" class="receive-box">
        <div class="receive-line">
          <span class="receive-label">客户</span>
          <span class="receive-value">{{ receiveRow.receiverName || '—' }}</span>
        </div>
        <div class="receive-line">
          <span class="receive-label">回收商品</span>
          <span class="receive-value">{{ receiveRow.productSummary }} · {{ receiveRow.totalQuantity }} 件</span>
        </div>
        <div class="receive-line">
          <span class="receive-label">当前状态</span>
          <el-tag size="small" type="warning" effect="light">{{ receiveRow.statusText }}</el-tag>
        </div>
      </div>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        class="ship-tip"
        title="确认后回收单进入「待验货」，可到回收列表继续验货收购或退回；快递信息可在此补录。"
      />
      <el-form :model="receiveForm" label-width="86px">
        <el-form-item label="快递公司">
          <el-input v-model="receiveForm.expressCompany" maxlength="50" placeholder="客户寄回的快递公司，可空" />
        </el-form-item>
        <el-form-item label="快递单号">
          <el-input v-model="receiveForm.trackingNo" maxlength="60" placeholder="客户寄回的运单号，可空" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="receiveVisible = false">取消</el-button>
        <el-button type="primary" :loading="receiveSubmitting" @click="submitReceive">确认接收</el-button>
      </template>
    </el-dialog>

    <!-- 物流单编辑弹窗（仅历史手工「已创建 C」单保留：表头可改，明细沿用原单） -->
    <el-dialog
      v-model="editVisible"
      :title="`编辑物流单 · ${editForm.orderNo}`"
      width="900px"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <el-form :model="editForm" label-width="92px" class="order-form">
        <div class="form-section">基础信息</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="物流单号">
              <el-input v-model="editForm.orderNo" disabled />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="物流供应商">
              <el-select v-model="editForm.supplierCode" clearable placeholder="选择快递公司" style="width: 100%">
                <el-option v-for="s in dict.suppliers" :key="s.code" :label="s.label" :value="s.code" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="运单号">
              <el-input v-model="editForm.waybillNo" placeholder="快递单号，可后补" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section">发货地</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="省">
              <el-select v-model="editForm.originProvince" filterable placeholder="选择省份" style="width: 100%" @change="handleEditOriginProvinceChange">
                <el-option v-for="p in dict.provinces" :key="p.name" :label="p.name" :value="p.name" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="市">
              <el-select v-model="editForm.originCity" filterable placeholder="选择城市" style="width: 100%">
                <el-option v-for="c in editOriginCities" :key="c" :label="c" :value="c" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="区 / 县">
              <el-input v-model="editForm.originDistrict" placeholder="选填" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section">收货地</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="省" required>
              <el-select v-model="editForm.destProvince" filterable placeholder="选择省份" style="width: 100%" @change="handleEditDestProvinceChange">
                <el-option v-for="p in dict.provinces" :key="p.name" :label="p.name" :value="p.name" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="市">
              <el-select v-model="editForm.destCity" filterable placeholder="选择城市" style="width: 100%">
                <el-option v-for="c in editDestCities" :key="c" :label="c" :value="c" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="区 / 县">
              <el-input v-model="editForm.destDistrict" placeholder="选填" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="详细地址">
              <el-input v-model="editForm.destAddress" placeholder="街道、门牌号、楼栋" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section">收件人</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="姓名">
              <el-input v-model="editForm.receiverName" placeholder="收件人姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="电话">
              <el-input v-model="editForm.receiverPhone" placeholder="联系电话" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="运费（元）">
              <el-input-number v-model="editForm.freightAmount" :min="0" :precision="2" :step="1" style="width: 100%" controls-position="right" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section">手办明细（沿用原单明细，不可修改）</div>
        <el-table :data="editItems" size="small" border class="items-table">
          <el-table-column label="手办" min-width="240">
            <template #default="{ row }">
              <div class="cell-main">{{ row.productName }}</div>
              <div class="cell-sub">{{ row.productCode || '无货号' }}</div>
            </template>
          </el-table-column>
          <el-table-column prop="quantity" label="件数" width="80" align="center" />
          <el-table-column label="重量" width="100" align="right">
            <template #default="{ row }">{{ row.weightLabel }}</template>
          </el-table-column>
        </el-table>

        <el-form-item label="备注" class="remark-item">
          <el-input v-model="editForm.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editSubmitting" @click="submitEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page-container {
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* 统计卡 */
.stat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(170px, 1fr));
  gap: 14px;
}

.stat-card {
  position: relative;
  padding: 16px 20px;
  background: #fff;
  border-radius: 8px;
  border: 1px solid #ebeef5;
  border-left: 4px solid var(--card-color);
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.04);
  cursor: pointer;
  transition: transform 0.15s, box-shadow 0.15s;
}

.stat-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 18px 0 rgba(0, 0, 0, 0.08);
}

.stat-card.active {
  background: linear-gradient(180deg, #f5f9ff 0%, #ffffff 70%);
  border-color: var(--card-color);
}

.stat-label {
  font-size: 13px;
  color: #909399;
}

.stat-value {
  margin: 4px 0 2px;
  font-size: 26px;
  font-weight: 700;
  color: #303133;
  line-height: 1.1;
}

.stat-sub {
  font-size: 12px;
  color: #a8abb2;
}

/* 卡片与查询 */
.card {
  background-color: #fff;
  padding: 20px 24px;
  border-radius: 8px;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.05);
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 18px;
  gap: 16px;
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

.head-actions {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.head-tip {
  font-size: 12px;
  color: #909399;
  text-align: right;
  line-height: 1.5;
}

.query-form {
  display: flex;
  flex-wrap: wrap;
  gap: 16px 20px;
  align-items: flex-end;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.field label {
  font-size: 13px;
  color: #606266;
  font-weight: 500;
}

.field.actions {
  flex-direction: row;
  align-items: center;
  gap: 8px;
}

/* 表格 */
.table-card {
  padding-bottom: 12px;
}

:deep(.action-cell .cell) {
  white-space: nowrap;
  padding-left: 10px;
  padding-right: 10px;
}

:deep(.action-cell .el-button) {
  margin-left: 0;
  margin-right: 10px;
}

:deep(.action-cell .el-button:last-child) {
  margin-right: 0;
}

.no-btn {
  padding: 0;
  height: auto;
  font-size: 13px;
  font-weight: 500;
}

.cell-main {
  font-size: 13px;
  color: #303133;
  line-height: 1.5;
}

.cell-sub {
  font-size: 12px;
  color: #909399;
  line-height: 1.5;
}

.muted {
  color: #a8abb2;
}

.source-line {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.source-no {
  font-size: 12px;
  color: #909399;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 14px;
}

.pager-tip {
  font-size: 12px;
  color: #909399;
}

/* 详情抽屉 */
.detail-head {
  padding-bottom: 14px;
  margin-bottom: 14px;
  border-bottom: 1px solid #ebeef5;
}

.detail-no {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  margin-right: 8px;
}

.detail-source {
  margin-left: 6px;
}

.detail-route {
  margin-top: 8px;
  font-size: 13px;
  color: #606266;
}

.detail-desc {
  margin-bottom: 20px;
}

.detail-subtitle {
  margin: 0 0 10px;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.remark-text {
  white-space: pre-wrap;
  font-size: 12px;
  color: #606266;
  line-height: 1.6;
}

.drawer-actions {
  display: flex;
  gap: 10px;
  margin-top: 20px;
}

/* 表单 */
.form-section {
  margin: 4px 0 12px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  line-height: 1.2;
}

.ship-section {
  margin-top: 14px;
}

.ship-tip {
  margin-bottom: 12px;
}

.ship-items {
  margin-bottom: 14px;
}

.items-table {
  margin-bottom: 8px;
}

.remark-item {
  margin-top: 6px;
}

.receive-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 12px;
  padding: 12px 14px;
  background: #fafafa;
  border: 1px solid #ebeef5;
  border-radius: 6px;
}

.receive-line {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 13px;
}

.receive-label {
  width: 64px;
  color: #909399;
  flex-shrink: 0;
}

.receive-value {
  color: #303133;
  font-weight: 500;
}

@media (max-width: 1366px) {
  .head-tip {
    display: none;
  }
}
</style>
