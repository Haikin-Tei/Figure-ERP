<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, Search, Van } from '@element-plus/icons-vue'
import {
  changeLogisticsOrderStatusApi,
  createLogisticsOrderApi,
  deleteLogisticsOrderApi,
  getLogisticsOrderApi,
  getLogisticsOrderDictApi,
  getLogisticsOrderSummaryApi,
  pageLogisticsOrdersApi,
  updateLogisticsOrderApi,
  type LogisticsOrder,
  type LogisticsOrderDict,
  type LogisticsOrderSaveParams,
  type LogisticsOrderStatusCode,
  type LogisticsOrderSummary
} from '@/api/logistics'
import { pageProductsApi } from '@/api/product'
import { useUserStore } from '@/stores/user'
import { canMaintainLogisticsOrder } from '@/utils/role'

const userStore = useUserStore()
/** 只有物流岗与管理级能新增 / 编辑 / 改状态；查询对所有登录用户开放 */
const canMaintain = computed(() => canMaintainLogisticsOrder(userStore.userInfo))

/* ---------------- 状态展示 ---------------- */

type TagType = 'info' | 'primary' | 'success' | 'warning' | 'danger'

const STATUS_META: Record<string, { text: string; type: TagType }> = {
  C: { text: '已创建', type: 'info' },
  T: { text: '运输中', type: 'primary' },
  A: { text: '已到达', type: 'success' },
  X: { text: '已取消', type: 'danger' }
}

function statusMeta(status: string) {
  return STATUS_META[status] ?? { text: status, type: 'info' as TagType }
}

/* ---------------- 字典 ---------------- */

const dict = ref<LogisticsOrderDict>({
  suppliers: [],
  statuses: [],
  provinces: [],
  origins: []
})

const statusOptions = computed(() => dict.value.statuses)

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

const summary = ref<LogisticsOrderSummary>({
  total: 0,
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
    label: '全部物流单',
    value: summary.value.total,
    sub: `本月新增 ${summary.value.monthCreated} 单`,
    color: '#409eff'
  },
  {
    key: 'C' as const,
    label: '已创建',
    value: summary.value.created,
    sub: '待发货',
    color: '#909399'
  },
  {
    key: 'T' as const,
    label: '运输中',
    value: summary.value.inTransit,
    sub: '在途包裹',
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
    summary.value = await getLogisticsOrderSummaryApi()
  } catch {
    // 统计失败不影响列表
  }
}

/* ---------------- 列表 ---------------- */

const loading = ref(false)
const list = ref<LogisticsOrder[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(10)

const query = reactive({
  keyword: '',
  status: '' as LogisticsOrderStatusCode | '',
  supplierCode: '',
  dateRange: [] as string[]
})

async function loadList() {
  loading.value = true
  try {
    const res = await pageLogisticsOrdersApi({
      page: pageNo.value,
      size: pageSize.value,
      keyword: query.keyword.trim() || undefined,
      status: query.status || undefined,
      supplierCode: query.supplierCode || undefined,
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
  query.status = ''
  query.supplierCode = ''
  query.dateRange = []
  doSearch()
}

/** 点统计卡 = 按该状态筛选；再点一次「全部」恢复 */
function pickStatus(key: string) {
  query.status = key as LogisticsOrderStatusCode | ''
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

/* ---------------- 详情抽屉 ---------------- */

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<LogisticsOrder | null>(null)

async function openDetail(row: LogisticsOrder) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = row
  try {
    detail.value = await getLogisticsOrderApi(row.id)
  } catch {
    ElMessage.error('物流单详情加载失败')
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 新增 / 编辑 ---------------- */

interface EditableItem {
  productId: number | undefined
  quantity: number
  remark: string
}

interface ProductOption {
  id: number
  name: string
  code?: string | null
  weightWithBox?: number
}

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const submitting = ref(false)
const productOptions = ref<ProductOption[]>([])
const productLoading = ref(false)

const form = reactive({
  id: null as number | null,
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
  operator: '',
  remark: '',
  items: [] as EditableItem[]
})

const originCities = computed(() => citiesOf(form.originProvince))
const destCities = computed(() => citiesOf(form.destProvince))

function emptyItem(): EditableItem {
  return { productId: undefined, quantity: 1, remark: '' }
}

function resetForm() {
  Object.assign(form, {
    id: null,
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
    freightAmount: undefined,
    operator: '',
    remark: '',
    items: [emptyItem()]
  })
}

/** 把已选商品塞进下拉：否则编辑时下拉里找不到它，只会显示一个数字 ID */
function ensureProductOptions(items?: Array<{ productId: number; productName?: string; productCode?: string | null; unitWeight?: number }>) {
  ;(items ?? []).forEach((item) => {
    if (!item.productId) return
    if (!productOptions.value.some((p) => p.id === item.productId)) {
      productOptions.value.push({
        id: item.productId,
        name: item.productName ?? `商品 #${item.productId}`,
        code: item.productCode,
        weightWithBox: item.unitWeight
      })
    }
  })
}

async function searchProducts(keyword: string) {
  productLoading.value = true
  try {
    const res = await pageProductsApi({
      page: 1,
      size: 30,
      name: keyword.trim() || undefined,
      status: 1
    })
    // 保留已选中的商品，避免搜索后已选项从列表里消失、显示成 ID
    const selectedIds = form.items.map((i) => i.productId).filter(Boolean) as number[]
    const kept = productOptions.value.filter((p) => selectedIds.includes(p.id))
    const merged = [...kept]
    res.records.forEach((p) => {
      if (!merged.some((m) => m.id === p.id)) {
        merged.push(p)
      }
    })
    productOptions.value = merged
  } catch {
    // 搜索失败保留原选项
  } finally {
    productLoading.value = false
  }
}

function openCreate() {
  dialogMode.value = 'create'
  resetForm()
  productOptions.value = []
  dialogVisible.value = true
  searchProducts('')
}

async function openEdit(row: LogisticsOrder) {
  try {
    const data = await getLogisticsOrderApi(row.id)
    dialogMode.value = 'edit'
    productOptions.value = []
    Object.assign(form, {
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
      operator: data.operator ?? '',
      remark: data.remark ?? '',
      items: (data.items ?? []).map((item) => ({
        productId: item.productId,
        quantity: item.quantity,
        remark: item.remark ?? ''
      }))
    })
    if (!form.items.length) {
      form.items = [emptyItem()]
    }
    ensureProductOptions(data.items)
    dialogVisible.value = true
    searchProducts('')
  } catch {
    ElMessage.error('物流单详情加载失败，无法编辑')
  }
}

function addItem() {
  form.items.push(emptyItem())
}

function removeItem(index: number) {
  if (form.items.length <= 1) return
  form.items.splice(index, 1)
}

function handleOriginProvinceChange(value: string) {
  const cities = citiesOf(value)
  form.originCity = cities[0] ?? value
  form.originDistrict = ''
}

function handleDestProvinceChange(value: string) {
  const cities = citiesOf(value)
  form.destCity = cities[0] ?? value
  form.destDistrict = ''
}

function productOf(productId?: number): ProductOption | undefined {
  if (!productId) return undefined
  return productOptions.value.find((p) => p.id === productId)
}

function itemWeight(row: EditableItem): number {
  const product = productOf(row.productId)
  return (product?.weightWithBox ?? 0) * (row.quantity || 0)
}

const formTotals = computed(() => {
  let quantity = 0
  let weight = 0
  form.items.forEach((item) => {
    quantity += item.quantity || 0
    weight += itemWeight(item)
  })
  return { quantity, weight, weightLabel: weightLabel(weight) }
})

async function submit() {
  if (!form.destProvince) {
    ElMessage.warning('请选择收货省份')
    return
  }
  const items = form.items.filter((item) => item.productId)
  if (!items.length) {
    ElMessage.warning('请至少添加一条手办明细')
    return
  }
  if (items.some((item) => !item.quantity || item.quantity <= 0)) {
    ElMessage.warning('明细件数必须大于 0')
    return
  }

  const payload: LogisticsOrderSaveParams = {
    orderNo: form.orderNo.trim() || undefined,
    supplierCode: form.supplierCode || undefined,
    waybillNo: form.waybillNo.trim() || undefined,
    originProvince: form.originProvince || undefined,
    originCity: form.originCity || undefined,
    originDistrict: form.originDistrict || undefined,
    destProvince: form.destProvince,
    destCity: form.destCity || undefined,
    destDistrict: form.destDistrict || undefined,
    destAddress: form.destAddress.trim() || undefined,
    receiverName: form.receiverName.trim() || undefined,
    receiverPhone: form.receiverPhone.trim() || undefined,
    freightAmount: form.freightAmount ?? null,
    operator: form.operator.trim() || undefined,
    remark: form.remark.trim() || undefined,
    items: items.map((item) => ({
      productId: item.productId as number,
      quantity: item.quantity,
      remark: item.remark.trim() || undefined
    }))
  }

  submitting.value = true
  try {
    if (form.id) {
      await updateLogisticsOrderApi(form.id, payload)
      ElMessage.success('保存成功')
    } else {
      await createLogisticsOrderApi(payload)
      ElMessage.success('新增成功')
    }
    dialogVisible.value = false
    await refresh()
  } finally {
    submitting.value = false
  }
}

/* ---------------- 状态操作 ---------------- */

async function advance(row: LogisticsOrder) {
  if (!row.nextStatus) return
  const action = row.nextStatusText ?? '更新状态'
  try {
    await ElMessageBox.confirm(
      `确定把物流单 ${row.orderNo} 标记为「${action}」吗？`,
      action,
      { type: 'warning', confirmButtonText: `确认${action}`, cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  await changeLogisticsOrderStatusApi(row.id, row.nextStatus)
  ElMessage.success(`已${action}`)
  await refresh()
}

async function cancelOrder(row: LogisticsOrder) {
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
  await changeLogisticsOrderStatusApi(row.id, 'X', remark.trim() || undefined)
  ElMessage.success('已取消')
  await refresh()
}

async function removeOrder(row: LogisticsOrder) {
  try {
    await ElMessageBox.confirm(
      `确定删除物流单 ${row.orderNo} 吗？删除后不可恢复。`,
      '删除物流单',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  await deleteLogisticsOrderApi(row.id)
  ElMessage.success('已删除')
  await refresh()
}

/* ---------------- 格式化 ---------------- */

function formatTime(value?: string | null) {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

function weightLabel(grams: number) {
  if (!grams || grams <= 0) return '—'
  if (grams < 1000) return `${grams} g`
  return `${Math.round(grams / 10) / 100} kg`
}

function money(value?: number | null) {
  if (value === null || value === undefined) return '—'
  return value.toFixed(2)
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
          <span class="head-tip">查询每个产品包裹的创建、运输与到达状态</span>
          <el-button v-if="canMaintain" type="primary" @click="openCreate">
            <el-icon><Plus /></el-icon>
            新增物流单
          </el-button>
        </div>
      </div>

      <div class="query-form">
        <div class="field">
          <label>关键字</label>
          <el-input
            v-model="query.keyword"
            placeholder="单号 / 运单号 / 收件人 / 电话 / 商品名"
            clearable
            style="width: 280px"
            @keyup.enter="doSearch"
          />
        </div>

        <div class="field">
          <label>状态</label>
          <el-select v-model="query.status" clearable placeholder="全部" style="width: 130px">
            <el-option v-for="s in statusOptions" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </div>

        <div class="field">
          <label>物流供应商</label>
          <el-select v-model="query.supplierCode" clearable placeholder="全部" style="width: 150px">
            <el-option v-for="s in dict.suppliers" :key="s.code" :label="s.label" :value="s.code" />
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

    <!-- 列表 -->
    <div class="card table-card">
      <el-table v-loading="loading" :data="list" row-key="id" stripe>
        <el-table-column label="物流单号" min-width="138">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">{{ row.orderNo }}</el-button>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="statusMeta(row.status).type" effect="light" size="small">
              {{ row.statusText }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="物流供应商 / 运单号" min-width="142">
          <template #default="{ row }">
            <div class="cell-main">{{ row.supplierName }}</div>
            <div class="cell-sub">{{ row.waybillNo || '未填运单号' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="路线" min-width="162">
          <template #default="{ row }">
            <div class="cell-main">{{ row.originLabel }} → {{ row.destLabel }}</div>
            <div class="cell-sub">{{ row.destAddress || '未填详细地址' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="手办" min-width="158">
          <template #default="{ row }">
            <div class="cell-main">{{ row.productSummary }}</div>
            <div class="cell-sub">{{ row.totalQuantity }} 件 · {{ row.weightLabel }}</div>
          </template>
        </el-table-column>

        <el-table-column label="收件人" min-width="104">
          <template #default="{ row }">
            <div class="cell-main">{{ row.receiverName || '—' }}</div>
            <div class="cell-sub">{{ row.receiverPhone || '' }}</div>
          </template>
        </el-table-column>

        <el-table-column prop="operator" label="经办人" width="92">
          <template #default="{ row }">{{ row.operator || '—' }}</template>
        </el-table-column>

        <el-table-column label="创建时间" width="140">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>

        <el-table-column label="操作" width="196" fixed="right" class-name="action-cell">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button
              v-if="canMaintain && row.nextStatus"
              link
              type="primary"
              @click="advance(row)"
            >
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
        </el-table-column>
      </el-table>

      <div class="pager">
        <span class="pager-tip">
          共 {{ total }} 条<template v-if="summary.cancelled">（其中已取消 {{ summary.cancelled }} 单）</template>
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
    <el-drawer v-model="detailVisible" title="物流单详情" size="560px">
      <div v-loading="detailLoading">
        <template v-if="detail">
          <div class="detail-head">
            <div>
              <span class="detail-no">{{ detail.orderNo }}</span>
              <el-tag :type="statusMeta(detail.status).type" effect="light" size="small">
                {{ detail.statusText }}
              </el-tag>
            </div>
            <div class="detail-route">{{ detail.originLabel }} → {{ detail.destLabel }}</div>
          </div>

          <el-descriptions :column="2" border size="small" class="detail-desc">
            <el-descriptions-item label="物流供应商">{{ detail.supplierName }}</el-descriptions-item>
            <el-descriptions-item label="运单号">{{ detail.waybillNo || '—' }}</el-descriptions-item>
            <el-descriptions-item label="件数 / 重量">
              {{ detail.totalQuantity }} 件 · {{ detail.weightLabel }}
            </el-descriptions-item>
            <el-descriptions-item label="运费">
              {{ detail.freightAmount === null || detail.freightAmount === undefined ? '—' : `¥${money(detail.freightAmount)}` }}
            </el-descriptions-item>
            <el-descriptions-item label="收件人">{{ detail.receiverName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="电话">{{ detail.receiverPhone || '—' }}</el-descriptions-item>
            <el-descriptions-item label="详细地址" :span="2">
              {{ detail.destAddress || '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="经办人">{{ detail.operator || '—' }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ formatTime(detail.createTime) }}</el-descriptions-item>
            <el-descriptions-item label="发货时间">{{ formatTime(detail.shipTime) }}</el-descriptions-item>
            <el-descriptions-item label="到达时间">{{ formatTime(detail.arriveTime) }}</el-descriptions-item>
            <el-descriptions-item label="备注" :span="2">
              <span class="remark-text">{{ detail.remark || '—' }}</span>
            </el-descriptions-item>
          </el-descriptions>

          <h3 class="detail-subtitle">手办明细（{{ detail.itemCount ?? detail.items?.length ?? 0 }} 款）</h3>
          <el-table :data="detail.items ?? []" size="small" border>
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

          <div class="drawer-actions">
            <el-button
              v-if="canMaintain && detail.nextStatus"
              type="primary"
              @click="advance(detail)"
            >
              {{ detail.nextStatusText }}
            </el-button>
            <el-button v-if="canMaintain && detail.canEdit" @click="openEdit(detail)">编辑</el-button>
          </div>
        </template>
      </div>
    </el-drawer>

    <!-- 新增 / 编辑弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'create' ? '新增物流单' : '编辑物流单'"
      width="900px"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <el-form :model="form" label-width="92px" class="order-form">
        <div class="form-section">基础信息</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="物流单号">
              <el-input v-model="form.orderNo" placeholder="留空自动生成" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="物流供应商">
              <el-select v-model="form.supplierCode" clearable placeholder="选择快递公司" style="width: 100%">
                <el-option v-for="s in dict.suppliers" :key="s.code" :label="s.label" :value="s.code" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="运单号">
              <el-input v-model="form.waybillNo" placeholder="快递单号，可后补" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section">发货地</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="省">
              <el-select v-model="form.originProvince" filterable placeholder="选择省份" style="width: 100%" @change="handleOriginProvinceChange">
                <el-option v-for="p in dict.provinces" :key="p.name" :label="p.name" :value="p.name" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="市">
              <el-select v-model="form.originCity" filterable placeholder="选择城市" style="width: 100%">
                <el-option v-for="c in originCities" :key="c" :label="c" :value="c" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="区 / 县">
              <el-input v-model="form.originDistrict" placeholder="选填" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section">收货地</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="省" required>
              <el-select v-model="form.destProvince" filterable placeholder="选择省份" style="width: 100%" @change="handleDestProvinceChange">
                <el-option v-for="p in dict.provinces" :key="p.name" :label="p.name" :value="p.name" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="市">
              <el-select v-model="form.destCity" filterable placeholder="选择城市" style="width: 100%">
                <el-option v-for="c in destCities" :key="c" :label="c" :value="c" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="区 / 县">
              <el-input v-model="form.destDistrict" placeholder="选填" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="详细地址">
              <el-input v-model="form.destAddress" placeholder="街道、门牌号、楼栋" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section">收件人</div>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="姓名">
              <el-input v-model="form.receiverName" placeholder="收件人姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="电话">
              <el-input v-model="form.receiverPhone" placeholder="联系电话" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="运费（元）">
              <el-input-number v-model="form.freightAmount" :min="0" :precision="2" :step="1" style="width: 100%" controls-position="right" />
            </el-form-item>
          </el-col>
        </el-row>

        <div class="form-section items-section">
          <span>手办明细</span>
          <el-button link type="primary" @click="addItem">
            <el-icon><Plus /></el-icon>
            添加一行
          </el-button>
        </div>

        <el-table :data="form.items" size="small" border class="items-table">
          <el-table-column label="手办（按名称搜索）" min-width="260">
            <template #default="{ row }">
              <el-select
                v-model="row.productId"
                filterable
                remote
                clearable
                :remote-method="searchProducts"
                :loading="productLoading"
                placeholder="输入商品名称搜索"
                style="width: 100%"
              >
                <el-option v-for="p in productOptions" :key="p.id" :label="p.name" :value="p.id">
                  <span>{{ p.name }}</span>
                  <span class="option-sub">{{ p.code || '' }}</span>
                </el-option>
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="件数" width="118">
            <template #default="{ row }">
              <el-input-number
                v-model="row.quantity"
                :min="1"
                :max="9999"
                size="small"
                controls-position="right"
                style="width: 90px"
              />
            </template>
          </el-table-column>
          <el-table-column label="重量" width="95" align="right">
            <template #default="{ row }">{{ weightLabel(itemWeight(row)) }}</template>
          </el-table-column>
          <el-table-column label="备注" min-width="140">
            <template #default="{ row }">
              <el-input v-model="row.remark" size="small" placeholder="选填" />
            </template>
          </el-table-column>
          <el-table-column label="" width="62" align="center">
            <template #default="{ $index }">
              <el-button link type="danger" :disabled="form.items.length <= 1" @click="removeItem($index)">
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="items-total">
          合计 {{ formTotals.quantity }} 件 · {{ formTotals.weightLabel }}
          <span class="items-total-tip">重量按商品档案的带盒重量自动计算</span>
        </div>

        <el-form-item label="备注" class="remark-item">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="选填" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">保存</el-button>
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
  grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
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
}

.head-tip {
  font-size: 12px;
  color: #909399;
}

.query-form {
  display: flex;
  flex-wrap: wrap;
  gap: 16px 24px;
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

/* 操作列：按钮一律单行排列，窄屏也不换行，避免「更多」掉到第二行 */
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

.items-section {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 6px;
  border-left-color: #67c23a;
}

.items-table {
  margin-bottom: 8px;
}

.items-total {
  text-align: right;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  padding: 4px 2px 10px;
}

.items-total-tip {
  margin-left: 10px;
  font-size: 12px;
  font-weight: 400;
  color: #909399;
}

.remark-item {
  margin-top: 6px;
}

.option-sub {
  float: right;
  color: #909399;
  font-size: 12px;
  margin-left: 12px;
}
</style>
