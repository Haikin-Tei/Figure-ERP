<!-- 订单管理 → 拍卖订单（直播间一口价拍卖：多为二手拍品，一件一单，只记交易不扣库存） -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Trophy /></el-icon>
          拍卖订单
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canWrite" type="primary" :icon="Plus" @click="goCreate">新增拍卖订单</el-button>
        </div>
      </div>
      <p class="page-desc">
        记录直播间里一口价拍出的拍品订单：可上传展示图片，区分二手 / 全新，产品状态支持多选（全新未拆 / 已拆未摆 / 已摆无盒 / 有损缺件）；
        一件一单，只记交易、不扣库存。买家手机号默认打码，点眼睛可查看完整号码。
        状态流转「待发货 → 已发货 → 已完成」，待发货 / 已发货可取消；只有「待发货」可编辑，已履约的订单请保留对账。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">拍卖单总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">含二手与全新拍品</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">待发货</div>
          <div class="kpi-value tone-orange">{{ summary.pendingShip }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">直播间已成交，待安排出库</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已完成</div>
          <div class="kpi-value tone-blue">{{ summary.finishedCount }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">已发货并完成交割</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">累计成交额</div>
          <div class="kpi-value tone-green">{{ money(summary.totalAmount) }}</div>
          <div class="kpi-sub">待发货 / 已发货 / 已完成合计，不含已取消</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="拍卖单号 / 拍品 / 买家 / 电话 / 场次"
          clearable
          style="width: 260px"
          :prefix-icon="Search"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.status" placeholder="订单状态" clearable style="width: 130px">
          <el-option v-for="item in statusOptions" :key="item.code" :label="item.label" :value="item.code" />
        </el-select>
        <el-select v-model="query.secondHand" placeholder="拍品类型" clearable style="width: 130px">
          <el-option label="二手拍品" value="true" />
          <el-option label="全新拍品" value="false" />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="成交起"
          end-placeholder="成交止"
          style="width: 250px"
        />
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="auction-table">
        <el-table-column label="拍卖单号 / 成交时间" min-width="160">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="w-name">{{ row.auctionNo }}</span>
              <span class="muted">{{ formatTime(row.auctionTime) }}</span>
              <span v-if="row.auctionSession" class="muted ellipsis" :title="row.auctionSession">
                {{ row.auctionSession }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="展示图片" width="80" align="center">
          <template #default="{ row }">
            <el-image
              v-if="row.imageUrl"
              :src="row.imageUrl"
              :preview-src-list="[row.imageUrl]"
              preview-teleported
              fit="cover"
              class="thumb"
            />
            <span v-else class="no-thumb">无图</span>
          </template>
        </el-table-column>

        <el-table-column label="拍品" min-width="114">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="ellipsis" :title="row.productName">{{ row.productName }}</span>
              <span v-if="row.productCode" class="muted">{{ row.productCode }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="产品状态" min-width="112">
          <template #default="{ row }">
            <div class="status-tags">
              <el-tag size="small" :type="row.secondHand ? 'warning' : 'success'" effect="light">
                {{ row.secondHandText || (row.secondHand ? '二手' : '全新') }}
              </el-tag>
              <el-tag
                v-for="(text, idx) in row.productStatusTexts || []"
                :key="`${row.id}-${idx}`"
                size="small"
                type="info"
                effect="plain"
              >
                {{ text }}
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="成交金额" width="114" align="right">
          <template #default="{ row }">
            <div class="name-cell amount-cell">
              <span class="amount">{{ money(row.totalAmount) }}</span>
              <span class="muted">{{ money(row.price) }} × {{ row.quantity }} 件</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="买家" min-width="122">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="customer-line">
                <span>{{ row.customerName || '—' }}</span>
                <el-tag v-if="row.customerId" size="small" type="primary" effect="plain">大客户</el-tag>
              </span>
              <span v-if="row.customerPhoneMasked" class="phone-line">
                <span class="muted phone-text">{{ revealedPhones[row.id] || row.customerPhoneMasked }}</span>
              </span>
              <span v-else class="muted">未留电话</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="74" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" effect="light" size="small">{{ row.statusText }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="176" align="center" fixed="right">
          <template #default="{ row }">
            <div class="op-bar">
              <el-tooltip
                :content="
                  !row.customerPhoneMasked
                    ? '该买家未留电话'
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
                <el-tooltip v-if="row.canEdit" content="编辑拍卖订单" placement="top" :show-after="200">
                  <el-button class="op-icon" circle text type="primary" aria-label="编辑拍卖订单" @click="goEdit(row)">
                    <el-icon><EditPen /></el-icon>
                  </el-button>
                </el-tooltip>
                <el-tooltip
                  v-if="row.nextStatus"
                  :content="row.nextStatus === 'S' ? '发货确认' : '标记完成'"
                  placement="top"
                  :show-after="200"
                >
                  <el-button
                    class="op-icon"
                    circle
                    text
                    type="success"
                    :aria-label="row.nextStatus === 'S' ? '发货确认' : '标记完成'"
                    @click="changeStatus(row, row.nextStatus, row.nextStatusText || '更新状态')"
                  >
                    <el-icon>
                      <Van v-if="row.nextStatus === 'S'" />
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
                          取消订单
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
    <el-drawer v-model="detailVisible" title="拍卖订单详情" size="660px" destroy-on-close>
      <div v-if="detail" class="detail">
        <div class="detail-head">
          <div>
            <div class="detail-no">{{ detail.auctionNo }}</div>
            <div class="muted">
              {{ formatTime(detail.auctionTime) }} 成交{{ detail.auctionSession ? ` · ${detail.auctionSession}` : '' }}
            </div>
          </div>
          <el-tag :type="statusTagType(detail.status)" effect="light">{{ detail.statusText }}</el-tag>
        </div>

        <el-descriptions :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="展示图片" :span="2">
            <el-image
              v-if="detail.imageUrl"
              :src="detail.imageUrl"
              :preview-src-list="[detail.imageUrl]"
              preview-teleported
              fit="cover"
              class="detail-img"
            />
            <span v-else class="muted">未上传展示图片</span>
          </el-descriptions-item>
          <el-descriptions-item label="拍品" :span="2">{{ detail.productName }}</el-descriptions-item>
          <el-descriptions-item label="SKU">{{ detail.productCode || '—' }}</el-descriptions-item>
          <el-descriptions-item label="拍品类型">
            <el-tag size="small" :type="detail.secondHand ? 'warning' : 'success'" effect="light">
              {{ detail.secondHandText || (detail.secondHand ? '二手' : '全新') }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="产品状态" :span="2">
            <div v-if="(detail.productStatusTexts || []).length" class="status-tags">
              <el-tag
                v-for="(text, idx) in detail.productStatusTexts"
                :key="idx"
                size="small"
                type="info"
                effect="plain"
              >
                {{ text }}
              </el-tag>
            </div>
            <span v-else class="muted">未标注</span>
          </el-descriptions-item>
          <el-descriptions-item label="一口价">{{ money(detail.price) }}</el-descriptions-item>
          <el-descriptions-item label="件数">{{ detail.quantity }} 件</el-descriptions-item>
          <el-descriptions-item label="成交金额">
            <b class="sum-pay">{{ money(detail.totalAmount) }}</b>
          </el-descriptions-item>
          <el-descriptions-item label="经办人">{{ detail.operator || '—' }}</el-descriptions-item>
          <el-descriptions-item label="买家">
            <span>{{ detail.customerName || '—' }}</span>
            <el-tag v-if="detail.customerId" size="small" type="primary" effect="plain" class="ml-6">大客户</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="买家电话">{{ detail.customerPhone || '—' }}</el-descriptions-item>
          <el-descriptions-item label="发货地址" :span="2">
            {{ warehouseText(detail.warehouseName, detail.warehouseAddress) }}
          </el-descriptions-item>
          <el-descriptions-item label="收货地址" :span="2">{{ detail.receiverAddress || '—' }}</el-descriptions-item>
          <el-descriptions-item label="成交时间">{{ formatTime(detail.auctionTime) }}</el-descriptions-item>
          <el-descriptions-item label="发货时间">{{ formatTime(detail.shipTime) }}</el-descriptions-item>
          <el-descriptions-item label="完成时间">{{ formatTime(detail.finishTime) }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatTime(detail.createTime) }}</el-descriptions-item>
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
  Delete,
  Document,
  EditPen,
  Hide,
  MoreFilled,
  Plus,
  Refresh,
  Search,
  Trophy,
  Van,
  View
} from '@element-plus/icons-vue'
import {
  changeAuctionOrderStatusApi,
  deleteAuctionOrderApi,
  getAuctionDictsApi,
  getAuctionOrderApi,
  getAuctionSummaryApi,
  pageAuctionOrdersApi,
  type AuctionOrder,
  type AuctionOrderQueryParams,
  type AuctionSummary
} from '@/api/auction'
import { useUserStore } from '@/stores/user'
import { canMaintainSalesOrder } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()
/** 销售岗 + 主管级才能维护拍卖单；其他角色只读（与后端 requireWriter 同源） */
const canWrite = computed(() => canMaintainSalesOrder(userStore.userInfo))

/* ==================== 字典 ==================== */

const statusDict = ref<Record<string, string>>({})

const statusOptions = computed(() =>
  Object.entries(statusDict.value).map(([code, label]) => ({ code, label }))
)

/* ==================== 统计 ==================== */

const summary = ref<AuctionSummary>({ total: 0, pendingShip: 0, finishedCount: 0, totalAmount: 0 })

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<AuctionOrder[]>([])
const total = ref(0)

/** 日期区间与 query.startDate / endDate 双向同步，避免在模板里拆数组 */
const dateRange = ref<[string, string] | null>(null)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: '',
  /** '' 全部 / 'true' 二手 / 'false' 全新 */
  secondHand: ''
})

async function fetchList() {
  loading.value = true
  try {
    const params: AuctionOrderQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      status: query.status || undefined,
      secondHand: query.secondHand === '' ? undefined : query.secondHand === 'true',
      startDate: dateRange.value?.[0] || undefined,
      endDate: dateRange.value?.[1] || undefined
    }
    const data = await pageAuctionOrdersApi(params)
    list.value = data.records
    total.value = data.total
    // 重新拉列表后恢复打码：已展开的完整手机号不保留，避免旁人看到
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
    summary.value = await getAuctionSummaryApi()
  } catch {
    /* 统计失败不影响列表使用 */
  }
}

async function fetchDicts() {
  try {
    const data = await getAuctionDictsApi()
    statusDict.value = data.statuses || {}
  } catch {
    // 兜底：字典接口挂了也要能看清状态，不能让整页空白
    statusDict.value = { P: '待发货', S: '已发货', D: '已完成', X: '已取消' }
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
  query.secondHand = ''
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
  router.push('/order/auction/create')
}

function goEdit(row: AuctionOrder) {
  router.push({ path: '/order/auction/create', query: { id: row.id } })
}

/* ==================== 状态流转 / 删除 ==================== */

async function changeStatus(row: AuctionOrder, target: string, actionText: string) {
  let remark: string | undefined
  try {
    const result = await ElMessageBox.prompt(
      target === 'X'
        ? `确定取消拍卖订单「${row.auctionNo}」？取消后不再计入累计成交额，拍品可重新上拍。`
        : `确认「${actionText}」拍卖订单「${row.auctionNo}」？可以顺手写一句备注。`,
      `${actionText}拍卖订单`,
      {
        confirmButtonText: actionText,
        cancelButtonText: '取消',
        inputPlaceholder: target === 'X' ? '取消原因（可空）' : '备注（可空）',
        inputValue: '',
        type: 'warning'
      }
    )
    remark = (result as { value?: string }).value || undefined
  } catch {
    return
  }
  try {
    await changeAuctionOrderStatusApi(row.id, target, remark)
    ElMessage.success(`已${actionText}`)
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    /* 拦截器已提示 */
  }
}

function onMoreCommand(command: string | number | object, row: AuctionOrder) {
  if (command === 'cancel') {
    changeStatus(row, 'X', '取消')
  } else if (command === 'delete') {
    handleDelete(row)
  }
}

async function handleDelete(row: AuctionOrder) {
  try {
    await ElMessageBox.confirm(
      `确定删除拍卖订单「${row.auctionNo}」？删除后不可恢复，请谨慎操作。`,
      '删除拍卖订单',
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
    await deleteAuctionOrderApi(row.id)
    ElMessage.success('删除成功')
    // 删掉当前页最后一条时回退一页，避免停在空页
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 买家手机号：点操作栏眼睛查看 / 隐藏 ==================== */

/** 已展开完整手机号的记录：id → 完整号码（列表接口不下发明文，需要时调详情接口取） */
const revealedPhones = ref<Record<number, string>>({})
const phoneLoadingId = ref<number | null>(null)

async function togglePhone(row: AuctionOrder) {
  if (revealedPhones.value[row.id]) {
    const next = { ...revealedPhones.value }
    delete next[row.id]
    revealedPhones.value = next
    return
  }
  if (!row.customerPhoneMasked) return
  phoneLoadingId.value = row.id
  try {
    const detail = await getAuctionOrderApi(row.id)
    const full = detail.customerPhone
    if (full) {
      revealedPhones.value = { ...revealedPhones.value, [row.id]: full }
    } else {
      ElMessage.info('该买家未留电话')
    }
  } catch {
    /* 错误提示由请求拦截器统一弹出 */
  } finally {
    phoneLoadingId.value = null
  }
}

/* ==================== 详情 ==================== */

const detailVisible = ref(false)
const detail = ref<AuctionOrder | null>(null)

async function openDetail(row: AuctionOrder) {
  detailVisible.value = true
  detail.value = row
  try {
    detail.value = await getAuctionOrderApi(row.id)
  } catch {
    /* 取不到详情就展示列表已有的字段 */
  }
}

/* ==================== 展示辅助 ==================== */

const STATUS_TAG: Record<string, 'primary' | 'success' | 'info' | 'warning' | 'danger'> = {
  P: 'warning',
  S: 'primary',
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
  margin-bottom: 18px;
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

/* 筛选栏 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

.auction-table {
  width: 100%;
}

/* 列较多：收紧单元格左右内边距，1280 宽度下也能完整展示状态列 */
.auction-table :deep(.el-table__cell .cell) {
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

/* el-dropdown 默认 inline-flex + vertical-align:top 会把「更多」顶高，这里和相邻按钮同一基线 */
.op-bar :deep(.el-dropdown) {
  display: inline-flex;
  align-items: center;
  height: 28px;
  line-height: 1;
  vertical-align: middle;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.4;
  min-width: 0;
}

/* 拍品名下面的「二手 / 成色 / SKU」标签行 */
.tag-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
  min-width: 0;
}

.tag-line .el-tag {
  flex: 0 0 auto;
}

/* 展示图片缩略图 / 无图占位 */
.thumb {
  display: block;
  width: 48px;
  height: 48px;
  margin: 0 auto;
  border-radius: 6px;
  border: 1px solid #f0f2f5;
  overflow: hidden;
  cursor: pointer;
}

.no-thumb {
  display: inline-block;
  width: 48px;
  height: 48px;
  line-height: 46px;
  border-radius: 6px;
  border: 1px dashed #e4e7ed;
  font-size: 11px;
  color: #c0c4cc;
  text-align: center;
}

/* 产品状态列：二手/全新 + 多选状态标签，可换行不挤压 */
.status-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  line-height: 1.4;
}

.status-tags .el-tag {
  flex: 0 0 auto;
}

/* 买家手机号（默认打码，查看后显示完整号码） */
.phone-line {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  min-width: 0;
}

.phone-text {
  font-variant-numeric: tabular-nums;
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

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.ml-6 {
  margin-left: 6px;
}

.sum-pay {
  color: #f56c6c;
  font-size: 15px;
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

.detail-img {
  width: 96px;
  height: 96px;
  border-radius: 6px;
  border: 1px solid #f0f2f5;
  overflow: hidden;
  cursor: pointer;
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
}
</style>
