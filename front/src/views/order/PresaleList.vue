<!-- 订单管理 → 预售订单（新货预告：先收定金，到货后收尾款；交期不定、不设时效） -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Clock /></el-icon>
          预售订单
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canWrite" type="primary" :icon="Plus" @click="goCreate">新增预售订单</el-button>
        </div>
      </div>
      <p class="page-desc">
        预告新货预售：客户先付一部分定金，货到后通知补尾款。交期不定、不受时效影响，系统不设到期或自动取消。
        状态流转「待付定金 → 已付定金 → 待付尾款 → 已完成」，待付定金 / 已付定金 / 待付尾款可取消；
        只有「待付定金」或「已取消」可删除，已收定金 / 已完成的订单请保留对账。
        客户手机号默认打码（如 138****8001），点操作栏眼睛查看完整号码、再点隐藏。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">预售单总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">含已取消，按预售下单时间累计</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">待付定金</div>
          <div class="kpi-value tone-orange">{{ summary.pendingDeposit }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">已登记预售，等待客户付定金</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">待付尾款</div>
          <div class="kpi-value tone-blue">{{ summary.pendingBalance }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">定金已收，货到后收尾款</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已完成</div>
          <div class="kpi-value tone-green">{{ summary.finishedCount }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">尾款已收清并交割</div>
        </div>
      </div>

      <!-- 资金概览：定金 / 尾款口径与后端 summary 一致 -->
      <div class="fund-bar">
        <div class="fund-item">
          <span class="fund-label">已收定金</span>
          <b class="fund-value">{{ money(summary.depositReceived) }}</b>
          <span class="fund-hint">已付定金 + 待付尾款 + 已完成</span>
        </div>
        <div class="fund-item">
          <span class="fund-label">待收尾款</span>
          <b class="fund-value tone-orange">{{ money(summary.balancePending) }}</b>
          <span class="fund-hint">已付定金 + 待付尾款</span>
        </div>
        <div class="fund-item">
          <span class="fund-label">已完成成交额</span>
          <b class="fund-value tone-green">{{ money(summary.finishedAmount) }}</b>
          <span class="fund-hint">仅已完成订单的总额</span>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="预售单号 / 商品 / 客户 / 电话"
          clearable
          style="width: 240px"
          :prefix-icon="Search"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.status" placeholder="订单状态" clearable style="width: 130px">
          <el-option v-for="item in statusOptions" :key="item.code" :label="item.label" :value="item.code" />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="预售起"
          end-placeholder="预售止"
          style="width: 250px"
        />
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="presale-table">
        <el-table-column label="预售单号 / 下单时间" min-width="170">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="w-name">{{ row.presaleNo }}</span>
              <span class="muted">{{ formatTime(row.presaleTime) }}</span>
              <span v-if="row.operator" class="muted ellipsis">经办人：{{ row.operator }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="预售商品" min-width="196">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="ellipsis" :title="row.productName">{{ row.productName }}</span>
              <span class="muted">
                <template v-if="row.productCode">{{ row.productCode }} · </template>
                {{ money(row.unitPrice) }} × {{ row.quantity }} 件
              </span>
              <span v-if="row.arrivalNote" class="muted ellipsis" :title="row.arrivalNote">
                到货说明：{{ row.arrivalNote }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="金额 / 定金 / 尾款" width="158" align="right">
          <template #default="{ row }">
            <div class="name-cell amount-cell">
              <span class="amount">{{ money(row.totalAmount) }}</span>
              <span class="muted">定金 {{ money(row.depositAmount) }}</span>
              <span class="muted">尾款 {{ money(row.balanceAmount) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="客户" min-width="132">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="customer-line">
                <span>{{ row.customerName || '—' }}</span>
                <el-tag v-if="row.customerId" size="small" type="primary" effect="plain">大客户</el-tag>
              </span>
              <span class="muted phone-text">{{ revealedPhones[row.id] || row.customerPhoneMasked || '未留电话' }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="88" align="center">
          <template #default="{ row }">
            <div class="status-cell">
              <el-tag :type="statusTagType(row.status)" effect="light" size="small">{{ row.statusText }}</el-tag>
              <span v-if="row.status === 'A' || row.status === 'B'" class="muted">交期不定</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="176" align="center" fixed="right">
          <template #default="{ row }">
            <div class="op-bar">
              <el-tooltip
                :content="
                  !row.customerPhoneMasked
                    ? '该客户未留电话'
                    : revealedPhones[row.id]
                      ? '隐藏完整手机号'
                      : '查看完整手机号'
                "
                placement="top"
                :show-after="200"
              >
                <el-button
                  class="op-icon phone-eye"
                  :class="{ active: !!revealedPhones[row.id] }"
                  circle
                  text
                  :loading="phoneLoadingId === row.id"
                  :disabled="!row.customerPhoneMasked"
                  :aria-label="revealedPhones[row.id] ? '隐藏手机号' : '查看手机号'"
                  @click="togglePhone(row)"
                >
                  <el-icon>
                    <Hide v-if="revealedPhones[row.id]" />
                    <View v-else />
                  </el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip content="查看详情" placement="top" :show-after="200">
                <el-button class="op-icon" circle text aria-label="查看详情" @click="openDetail(row)">
                  <el-icon><Document /></el-icon>
                </el-button>
              </el-tooltip>
              <template v-if="canWrite">
                <el-tooltip v-if="row.canEdit" content="编辑预售订单" placement="top" :show-after="200">
                  <el-button class="op-icon" circle text type="primary" aria-label="编辑预售订单" @click="goEdit(row)">
                    <el-icon><EditPen /></el-icon>
                  </el-button>
                </el-tooltip>
                <el-tooltip
                  v-if="row.nextStatus"
                  :content="row.nextStatusText || '推进状态'"
                  placement="top"
                  :show-after="200"
                >
                  <el-button
                    class="op-icon"
                    circle
                    text
                    type="success"
                    :aria-label="row.nextStatusText || '推进状态'"
                    @click="changeStatus(row, row.nextStatus, row.nextStatusText || '更新状态')"
                  >
                    <el-icon>
                      <Wallet v-if="row.nextStatus === 'A'" />
                      <Van v-else-if="row.nextStatus === 'B'" />
                      <CircleCheck v-else />
                    </el-icon>
                  </el-button>
                </el-tooltip>
                <el-tooltip
                  v-if="row.canCancel || row.canDelete"
                  content="更多操作"
                  placement="top"
                  :show-after="200"
                >
                  <el-dropdown trigger="click" placement="bottom-end" @command="onMoreCommand($event, row)">
                    <el-button class="op-icon" circle text aria-label="更多操作">
                      <el-icon><MoreFilled /></el-icon>
                    </el-button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item v-if="row.canCancel" command="cancel" :icon="CircleClose">
                          取消预售
                        </el-dropdown-item>
                        <el-dropdown-item v-if="row.canDelete" command="delete" divided :icon="Delete">
                          删除订单
                        </el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </el-tooltip>
              </template>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
          @current-change="fetchList"
        />
      </div>
    </div>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" title="预售订单详情" size="660px" destroy-on-close>
      <div v-if="detail" class="detail">
        <div class="detail-head">
          <div>
            <div class="detail-no">{{ detail.presaleNo }}</div>
            <div class="muted">{{ formatTime(detail.presaleTime) }} 预售登记</div>
          </div>
          <el-tag :type="statusTagType(detail.status)" effect="light">{{ detail.statusText }}</el-tag>
        </div>

        <el-descriptions :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="预售商品" :span="2">{{ detail.productName }}</el-descriptions-item>
          <el-descriptions-item label="SKU">{{ detail.productCode || '—' }}</el-descriptions-item>
          <el-descriptions-item label="预售价 / 件数">
            {{ money(detail.unitPrice) }} × {{ detail.quantity }} 件
          </el-descriptions-item>
          <el-descriptions-item label="订单总额">{{ money(detail.totalAmount) }}</el-descriptions-item>
          <el-descriptions-item label="定金">
            <b class="sum-deposit">{{ money(detail.depositAmount) }}</b>
          </el-descriptions-item>
          <el-descriptions-item label="尾款">
            <b class="sum-pay">{{ money(detail.balanceAmount) }}</b>
          </el-descriptions-item>
          <el-descriptions-item label="经办人">{{ detail.operator || '—' }}</el-descriptions-item>
          <el-descriptions-item label="到货说明" :span="2">
            {{ detail.arrivalNote || '—（交期不定，不设时效）' }}
          </el-descriptions-item>
          <el-descriptions-item label="客户">
            <span>{{ detail.customerName || '—' }}</span>
            <el-tag v-if="detail.customerId" size="small" type="primary" effect="plain" class="ml-6">大客户</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="客户电话">{{ detail.customerPhone || '—' }}</el-descriptions-item>
          <el-descriptions-item label="发货地址" :span="2">
            {{ warehouseText(detail.warehouseName, detail.warehouseAddress) }}
          </el-descriptions-item>
          <el-descriptions-item label="收货地址" :span="2">{{ detail.receiverAddress || '—' }}</el-descriptions-item>
          <el-descriptions-item label="预售时间">{{ formatTime(detail.presaleTime) }}</el-descriptions-item>
          <el-descriptions-item label="收定金时间">{{ formatTime(detail.depositTime) }}</el-descriptions-item>
          <el-descriptions-item label="到货时间">{{ formatTime(detail.arrivalTime) }}</el-descriptions-item>
          <el-descriptions-item label="收尾款时间">{{ formatTime(detail.balanceTime) }}</el-descriptions-item>
          <el-descriptions-item label="完成时间">{{ formatTime(detail.finishTime) }}</el-descriptions-item>
          <el-descriptions-item label="取消时间">{{ formatTime(detail.cancelTime) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.cancelReason" label="取消原因" :span="2">
            {{ detail.cancelReason }}
          </el-descriptions-item>
          <el-descriptions-item label="创建时间" :span="2">{{ formatTime(detail.createTime) }}</el-descriptions-item>
        </el-descriptions>

        <div v-if="detail.remark" class="detail-section-title">备注</div>
        <pre v-if="detail.remark" class="detail-remark">{{ detail.remark }}</pre>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  CircleCheck,
  CircleClose,
  Clock,
  Delete,
  Document,
  EditPen,
  Hide,
  MoreFilled,
  Plus,
  Refresh,
  Search,
  Van,
  View,
  Wallet
} from '@element-plus/icons-vue'
import {
  changePresaleOrderStatusApi,
  deletePresaleOrderApi,
  getPresaleDictsApi,
  getPresaleOrderApi,
  getPresaleSummaryApi,
  pagePresaleOrdersApi,
  type PresaleOrder,
  type PresaleOrderQueryParams,
  type PresaleSummary
} from '@/api/presale'
import { useUserStore } from '@/stores/user'
import { canMaintainSalesOrder } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()
/** 销售岗 + 主管级才能维护预售单；其他角色只读（与后端 requireWriter 同源） */
const canWrite = computed(() => canMaintainSalesOrder(userStore.userInfo))

/* ==================== 字典 ==================== */

const statusDict = ref<Record<string, string>>({})

const statusOptions = computed(() =>
  Object.entries(statusDict.value).map(([code, label]) => ({ code, label }))
)

/* ==================== 统计 ==================== */

const summary = ref<PresaleSummary>({
  total: 0,
  pendingDeposit: 0,
  depositPaid: 0,
  pendingBalance: 0,
  finishedCount: 0,
  depositReceived: 0,
  balancePending: 0,
  finishedAmount: 0
})

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<PresaleOrder[]>([])
const total = ref(0)

/** 日期区间与 query.startDate / endDate 双向同步，避免在模板里拆数组 */
const dateRange = ref<[string, string] | null>(null)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: ''
})

async function fetchList() {
  loading.value = true
  try {
    const params: PresaleOrderQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      status: query.status || undefined,
      startDate: dateRange.value?.[0] || undefined,
      endDate: dateRange.value?.[1] || undefined
    }
    const data = await pagePresaleOrdersApi(params)
    list.value = data.records
    total.value = data.total
    // 刷新 / 翻页 / 搜索后统一恢复打码，已展开的完整手机号需重新点眼睛
    revealedPhones.value = {}
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function fetchSummary() {
  try {
    summary.value = await getPresaleSummaryApi()
  } catch {
    /* 统计失败不影响列表使用 */
  }
}

async function fetchDicts() {
  try {
    const data = await getPresaleDictsApi()
    statusDict.value = data.statuses || {}
  } catch {
    // 兜底：字典接口挂了也要能看清状态，不能让整页空白
    statusDict.value = { P: '待付定金', A: '已付定金', B: '待付尾款', D: '已完成', X: '已取消' }
  }
}

async function refreshAll() {
  await Promise.all([fetchList(), fetchSummary(), fetchDicts()])
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.keyword = ''
  query.status = ''
  dateRange.value = null
  query.page = 1
  fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  fetchList()
}

/* ==================== 跳转新增 / 编辑 ==================== */

function goCreate() {
  router.push('/order/presale/create')
}

function goEdit(row: PresaleOrder) {
  router.push({ path: '/order/presale/create', query: { id: row.id } })
}

/* ==================== 状态流转 / 删除 ==================== */

async function changeStatus(row: PresaleOrder, target: string, actionText: string) {
  let remark: string | undefined
  const isCancel = target === 'X'
  const lines: Record<string, string> = {
    A: `确认已收到预售订单「${row.presaleNo}」的定金 ${money(row.depositAmount)}？`,
    B: `确认预售订单「${row.presaleNo}」的货已到？确认后进入「待付尾款」，等待客户补尾款 ${money(row.balanceAmount)}。`,
    D: `确认已收到预售订单「${row.presaleNo}」的尾款 ${money(row.balanceAmount)}？确认后订单完成。`
  }
  try {
    const result = await ElMessageBox.prompt(
      isCancel
        ? `确定取消预售订单「${row.presaleNo}」？取消后不再计入预售统计，请填写取消原因便于回查。`
        : `${lines[target] || `确认「${actionText}」？`}可以顺手写一句备注。`,
      isCancel ? '取消预售' : actionText,
      {
        confirmButtonText: isCancel ? '确认取消' : actionText,
        cancelButtonText: '再想想',
        inputPlaceholder: isCancel ? '取消原因（如：客户放弃预购）' : '备注（可空）',
        inputValue: '',
        type: 'warning'
      }
    )
    remark = (result as { value?: string }).value || undefined
  } catch {
    return
  }
  try {
    await changePresaleOrderStatusApi(row.id, target, remark)
    ElMessage.success(isCancel ? '已取消预售订单' : `已${actionText}`)
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    /* 拦截器已提示 */
  }
}

function onMoreCommand(command: string | number | object, row: PresaleOrder) {
  if (command === 'cancel') {
    changeStatus(row, 'X', '取消')
  } else if (command === 'delete') {
    handleDelete(row)
  }
}

async function handleDelete(row: PresaleOrder) {
  try {
    await ElMessageBox.confirm(
      `确定删除预售订单「${row.presaleNo}」？删除后不可恢复，请谨慎操作。`,
      '删除预售订单',
      {
        type: 'warning',
        confirmButtonText: '删除',
        cancelButtonText: '取消'
      }
    )
  } catch {
    return
  }
  try {
    await deletePresaleOrderApi(row.id)
    ElMessage.success('删除成功')
    // 删掉当前页最后一条时回退一页，避免停在空页
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 客户手机号：点操作栏眼睛查看 / 隐藏 ==================== */

/** 已展开完整手机号的记录：id → 完整号码（列表接口不下发明文，需要时调详情接口取） */
const revealedPhones = ref<Record<number, string>>({})
const phoneLoadingId = ref<number | null>(null)

async function togglePhone(row: PresaleOrder) {
  if (revealedPhones.value[row.id]) {
    const next = { ...revealedPhones.value }
    delete next[row.id]
    revealedPhones.value = next
    return
  }
  if (!row.customerPhoneMasked) return
  phoneLoadingId.value = row.id
  try {
    const full = await getPresaleOrderApi(row.id)
    if (full.customerPhone) {
      revealedPhones.value = { ...revealedPhones.value, [row.id]: full.customerPhone }
    } else {
      ElMessage.info('该客户未留电话')
    }
  } catch {
    /* 拦截器已提示 */
  } finally {
    phoneLoadingId.value = null
  }
}

/* ==================== 详情 ==================== */

const detailVisible = ref(false)
const detail = ref<PresaleOrder | null>(null)

async function openDetail(row: PresaleOrder) {
  detailVisible.value = true
  detail.value = row
  try {
    detail.value = await getPresaleOrderApi(row.id)
  } catch {
    /* 取不到详情就展示列表已有的字段 */
  }
}

/* ==================== 展示辅助 ==================== */

const STATUS_TAG: Record<string, 'primary' | 'success' | 'info' | 'warning' | 'danger'> = {
  P: 'warning',
  A: 'primary',
  B: 'danger',
  D: 'success',
  X: 'info'
}

function statusTagType(status: string) {
  return STATUS_TAG[status] || 'info'
}

/** 金额：¥1,299.00；空值显示 ——，不出现 NaN */
function money(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '—'
  return `¥${Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** 后端 LocalDateTime 是 ISO 串，统一显示成 yyyy-MM-dd HH:mm */
function formatTime(value?: string | null) {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

/** 详情里的发货地址：仓库名（地址），缺名称时显示 —— */
function warehouseText(name?: string | null, address?: string | null) {
  if (!name) return '—'
  return address ? `${name}（${address}）` : name
}

onMounted(() => {
  void refreshAll()
})
</script>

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
  gap: 12px;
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
  gap: 8px;
}

.page-desc {
  margin: 8px 0 18px;
  font-size: 13px;
  color: #909399;
  line-height: 1.6;
}

/* 指标卡 */
.kpi-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(150px, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}

.kpi {
  border-radius: 8px;
  padding: 14px 16px;
  border: 1px solid #f0f2f5;
  background: #fafcff;
}

.kpi-label {
  font-size: 12px;
  color: #909399;
}

.kpi-value {
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  margin: 6px 0 4px;
  line-height: 1.1;
}

.kpi-value.tone-green {
  color: #67c23a;
}
.kpi-value.tone-blue {
  color: #409eff;
}
.kpi-value.tone-orange {
  color: #e6a23c;
}

.kpi-unit {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  margin-left: 2px;
}

.kpi-sub {
  font-size: 11px;
  color: #a8abb2;
  line-height: 1.5;
}

/* 资金概览条 */
.fund-bar {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 18px;
  padding: 12px 16px;
  border: 1px solid #f0f2f5;
  border-radius: 8px;
  background: #fbfcfe;
}

.fund-item {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 10px;
  min-width: 0;
}

.fund-label {
  font-size: 12px;
  color: #909399;
  flex: 0 0 auto;
}

.fund-value {
  font-size: 16px;
  font-weight: 700;
  color: #303133;
  line-height: 1.2;
}

.fund-value.tone-orange {
  color: #e6a23c;
}

.fund-value.tone-green {
  color: #67c23a;
}

.fund-hint {
  font-size: 11px;
  color: #a8abb2;
  flex: 1 1 100%;
}

/* 筛选栏 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

.presale-table {
  width: 100%;
}

/* 列较多：收紧单元格左右留白，操作栏 5 个按钮（眼睛 / 详情 / 编辑 / 推进 / 更多）也不换行 */
.presale-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

/* 操作栏：统一正方形图标按钮，行高一致不忽高忽低 */
.op-bar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  height: 28px;
  line-height: 1;
  vertical-align: middle;
}

.op-bar .op-icon.el-button {
  width: 28px;
  height: 28px;
  min-height: 28px;
  padding: 0;
  margin: 0;
  border-radius: 8px;
  font-size: 16px;
}

.op-bar .op-icon.el-button + .op-icon.el-button {
  margin-left: 0;
}

.op-bar .op-icon.el-button:hover {
  background: #f0f2f5;
}

.op-bar .op-icon.el-button.is-text {
  color: #606266;
}

.op-bar .op-icon.el-button.is-text.el-button--primary {
  color: #409eff;
}

.op-bar .op-icon.el-button.is-text.el-button--success {
  color: #67c23a;
}

/* 手机号已展开（眼睛处于「隐藏」态）时用主色高亮，和普通操作区分 */
.op-bar .op-icon.phone-eye.active.el-button.is-text {
  color: #409eff;
  background: #ecf5ff;
}

.op-bar .op-icon.phone-eye.is-disabled.el-button.is-text {
  color: #c0c4cc;
}

.phone-text {
  font-variant-numeric: tabular-nums;
}

/* el-dropdown 默认 inline-flex + vertical-align:top 会把「更多」顶高，这里和相邻按钮同一基线 */
.op-bar :deep(.el-dropdown) {
  display: inline-flex;
  align-items: center;
  height: 28px;
  line-height: 1;
  vertical-align: middle;
}

/* 状态列：标签 + 「交期不定」小字 */
.status-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  line-height: 1.3;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.4;
  min-width: 0;
}

/* 客户名 + 「大客户」标签同一行，标签不换行、不挤压名字 */
.customer-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.customer-line > span:first-child {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.w-name {
  font-weight: 500;
  color: #303133;
}

.muted {
  font-size: 12px;
  color: #909399;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.amount-cell {
  align-items: flex-end;
}

.amount {
  font-weight: 600;
  color: #f56c6c;
  font-size: 14px;
}

.ml-6 {
  margin-left: 6px;
}

.sum-pay {
  color: #f56c6c;
  font-size: 15px;
}

.sum-deposit {
  color: #409eff;
  font-size: 15px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

/* 详情抽屉 */
.detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.detail-no {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 4px;
}

.detail-desc {
  margin-bottom: 18px;
}

.detail-section-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin: 18px 0 10px;
}

.detail-remark {
  margin: 0;
  padding: 10px 12px;
  background: #fafcff;
  border: 1px solid #f0f2f5;
  border-radius: 6px;
  font-size: 12px;
  color: #606266;
  white-space: pre-wrap;
  font-family: inherit;
}

@media (max-width: 1100px) {
  .kpi-row {
    grid-template-columns: repeat(2, minmax(150px, 1fr));
  }

  .fund-bar {
    grid-template-columns: 1fr;
    gap: 8px;
  }
}
</style>
