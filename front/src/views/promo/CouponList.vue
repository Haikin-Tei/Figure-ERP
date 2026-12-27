<!-- 优惠管理 → 优惠券列表（历史发券与核销记录；核销 / 作废 / 详情） -->
<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Ticket /></el-icon>
          优惠券列表
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canManage" type="primary" :icon="Plus" @click="goCreate">创建优惠券</el-button>
        </div>
      </div>
      <p class="page-desc">
        查看历史发券与核销情况：每行一张已发到客户手上的券，含券码、券规则、所属客户、发放来源、有效期与核销记录。
        未使用且在有效期内的券可由销售岗或主管级及以上「核销」（按订单金额校验使用门槛并自动计算优惠金额）；
        主管级及以上可作废未使用的券；已核销 / 已过期 / 已作废的券不可再操作。查询全员开放。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">发放总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">含全部状态</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">未使用</div>
          <div class="kpi-value tone-green">{{ summary.unused }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">有效期内可用</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已核销</div>
          <div class="kpi-value tone-blue">{{ summary.used }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">已登记优惠</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已过期</div>
          <div class="kpi-value tone-orange">{{ summary.expired }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">未核销且已到期</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已作废</div>
          <div class="kpi-value tone-grey">{{ summary.voidCount }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">主管手工作废</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">累计核销优惠</div>
          <div class="kpi-value tone-red">¥{{ money(summary.usedDiscountAmount) }}</div>
          <div class="kpi-sub">已核销券优惠合计</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="券码 / 券名称 / 客户 / 手机号 / 核销订单号"
          clearable
          style="width: 280px"
          :prefix-icon="Search"
          class="coupon-keyword-input"
          @keyup.enter="handleSearch"
        />
        <el-select
          v-model="query.type"
          placeholder="券类型"
          clearable
          style="width: 116px"
          class="coupon-type-filter"
          @change="handleSearch"
        >
          <el-option label="满减券" value="FULL_REDUCTION" />
          <el-option label="折扣券" value="DISCOUNT" />
        </el-select>
        <el-select
          v-model="query.status"
          placeholder="券状态"
          clearable
          style="width: 116px"
          class="coupon-status-filter"
          @change="handleSearch"
        >
          <el-option label="未使用" value="U" />
          <el-option label="已核销" value="D" />
          <el-option label="已过期" value="E" />
          <el-option label="已作废" value="V" />
        </el-select>
        <el-select
          v-model="query.sourceType"
          placeholder="发放方式"
          clearable
          style="width: 116px"
          class="coupon-source-filter"
          @change="handleSearch"
        >
          <el-option label="指定客户" value="USER" />
          <el-option label="客群" value="GROUP" />
        </el-select>
        <el-button type="primary" :icon="Search" class="coupon-search-btn" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" class="coupon-reset-btn" @click="handleReset">重置</el-button>
        <el-tag
          v-if="query.couponId"
          closable
          type="info"
          class="coupon-scope-tag"
          @close="clearCouponScope"
        >
          仅看本次创建的券
        </el-tag>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="coupon-table">
        <el-table-column label="券码" width="144">
          <template #default="{ row }">
            <span class="code-text">{{ row.couponCode }}</span>
          </template>
        </el-table-column>

        <el-table-column label="券名称 / 规则" min-width="168">
          <template #default="{ row }">
            <div class="name-cell">
              <div class="name-top">
                <span class="coupon-name">{{ row.couponName }}</span>
                <el-tag
                  size="small"
                  effect="plain"
                  :type="row.couponType === 'DISCOUNT' ? 'warning' : 'primary'"
                >
                  {{ row.couponTypeText }}
                </el-tag>
              </div>
              <span class="rule-text" :title="row.ruleText">{{ row.ruleText }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="所属客户" width="116">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="customer-name">{{ row.customerName }}</span>
              <span class="muted small">{{ row.customerPhoneMasked || '未留电话' }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column v-if="!compact" label="发放信息" min-width="164">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="source-text" :title="row.sourceName">{{ row.sourceName || '—' }}</span>
              <span class="muted small">{{ dateTimeOf(row.issuedTime) }} · {{ row.issuedBy || '—' }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="有效期至" width="138">
          <template #default="{ row }">
            <div class="valid-cell">
              <span class="valid-end">{{ dateTimeOf(row.validEnd) }}</span>
              <span class="small muted">{{ row.notStarted ? '尚未到生效时间' : `起 ${dateTimeOf(row.validStart)}` }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="82" align="center">
          <template #default="{ row }">
            <el-tag :type="STATUS_TAG[row.status] || 'info'" size="small" effect="light">
              {{ row.statusText }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="核销 / 作废情况" min-width="168">
          <template #default="{ row }">
            <div v-if="row.status === 'D'" class="used-cell">
              <span class="used-discount">−¥{{ money(row.usedDiscountAmount) }}</span>
              <span class="muted small">
                订单 ¥{{ money(row.usedOrderAmount) }}{{ row.usedOrderNo ? ` · ${row.usedOrderNo}` : '' }}
              </span>
              <span class="muted small">{{ dateTimeOf(row.usedTime) }} · {{ row.usedBy || '—' }}</span>
            </div>
            <div v-else-if="row.status === 'V'" class="void-cell">
              <span class="void-text">已作废</span>
              <span class="muted small">{{ dateTimeOf(row.voidTime) }} · {{ row.voidBy || '—' }}</span>
              <span v-if="row.voidReason" class="muted small" :title="row.voidReason">原因：{{ row.voidReason }}</span>
            </div>
            <span v-else class="muted">未核销</span>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="108" align="center" fixed="right">
          <template #default="{ row }">
            <div class="op-bar">
              <el-tooltip content="查看详情" placement="top" :show-after="200">
                <el-button class="op-icon" circle text aria-label="查看详情" @click="openDetail(row)">
                  <el-icon><View /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canRedeem" content="核销优惠券" placement="top" :show-after="200">
                <el-button
                  class="op-icon"
                  circle
                  text
                  type="primary"
                  aria-label="核销优惠券"
                  @click="openRedeem(row)"
                >
                  <el-icon><CircleCheck /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canVoid" content="作废优惠券" placement="top" :show-after="200">
                <el-button
                  class="op-icon"
                  circle
                  text
                  type="danger"
                  aria-label="作废优惠券"
                  @click="handleVoid(row)"
                >
                  <el-icon><CircleClose /></el-icon>
                </el-button>
              </el-tooltip>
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

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" size="560px" destroy-on-close class="coupon-detail-drawer">
      <template #header>
        <div class="drawer-head">
          <span class="drawer-title">优惠券详情</span>
          <el-tag v-if="detail" :type="STATUS_TAG[detail.status] || 'info'" size="small" effect="light">
            {{ detail.statusText }}
          </el-tag>
        </div>
      </template>
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-descriptions :column="2" border size="small" class="detail-desc">
            <el-descriptions-item label="券码" :span="2">
              <span class="code-text">{{ detail.couponCode }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="券名称">{{ detail.couponName }}</el-descriptions-item>
            <el-descriptions-item label="券类型">{{ detail.couponTypeText }}</el-descriptions-item>
            <el-descriptions-item label="优惠规则" :span="2">{{ detail.ruleText }}</el-descriptions-item>
            <el-descriptions-item label="使用门槛">
              {{ Number(detail.thresholdAmount) > 0 ? `满 ${plainNumber(detail.thresholdAmount)} 元可用` : '无门槛' }}
            </el-descriptions-item>
            <el-descriptions-item label="最高优惠">
              {{ detail.couponType === 'DISCOUNT' ? `¥${money(detail.maxDiscount)}` : '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="所属客户">{{ detail.customerName }}</el-descriptions-item>
            <el-descriptions-item label="客户手机号">{{ detail.customerPhone || detail.customerPhoneMasked || '未留电话' }}</el-descriptions-item>
            <el-descriptions-item label="发放方式">{{ detail.sourceTypeText }}</el-descriptions-item>
            <el-descriptions-item label="发放来源">{{ detail.sourceName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="发放批次" :span="2">{{ detail.batchNo }}</el-descriptions-item>
            <el-descriptions-item label="发放时间">{{ dateTimeOf(detail.issuedTime) }}</el-descriptions-item>
            <el-descriptions-item label="发放人">{{ detail.issuedBy || '—' }}</el-descriptions-item>
            <el-descriptions-item label="有效期开始">{{ dateTimeOf(detail.validStart) }}</el-descriptions-item>
            <el-descriptions-item label="有效期结束">{{ dateTimeOf(detail.validEnd) }}</el-descriptions-item>
            <el-descriptions-item v-if="detail.remark" label="使用说明" :span="2">{{ detail.remark }}</el-descriptions-item>
          </el-descriptions>

          <template v-if="detail.status === 'D'">
            <div class="flow-tip">
              <div class="flow-tip-title">核销信息</div>
              <el-descriptions :column="2" border size="small" class="detail-desc">
                <el-descriptions-item label="核销时间">{{ dateTimeOf(detail.usedTime) }}</el-descriptions-item>
                <el-descriptions-item label="核销人">{{ detail.usedBy || '—' }}</el-descriptions-item>
                <el-descriptions-item label="订单号">{{ detail.usedOrderNo || '—' }}</el-descriptions-item>
                <el-descriptions-item label="订单金额">¥{{ money(detail.usedOrderAmount) }}</el-descriptions-item>
                <el-descriptions-item label="实际优惠">
                  <b class="sum-pay">¥{{ money(detail.usedDiscountAmount) }}</b>
                </el-descriptions-item>
                <el-descriptions-item label="核销备注">{{ detail.usedRemark || '—' }}</el-descriptions-item>
              </el-descriptions>
            </div>
          </template>

          <template v-else-if="detail.status === 'V'">
            <div class="flow-tip">
              <div class="flow-tip-title">作废信息</div>
              <el-descriptions :column="2" border size="small" class="detail-desc">
                <el-descriptions-item label="作废时间">{{ dateTimeOf(detail.voidTime) }}</el-descriptions-item>
                <el-descriptions-item label="作废人">{{ detail.voidBy || '—' }}</el-descriptions-item>
                <el-descriptions-item label="作废原因" :span="2">{{ detail.voidReason || '—' }}</el-descriptions-item>
              </el-descriptions>
            </div>
          </template>

          <template v-else>
            <div class="flow-tip">
              <div class="flow-tip-title">核销提示</div>
              <div v-if="detail.status === 'E'">该券已超过有效期，不能再核销。</div>
              <div v-else-if="detail.notStarted">该券尚未到生效时间（{{ dateTimeOf(detail.validStart) }} 起可用），暂不能核销。</div>
              <div v-else>
                该券尚未核销，可在核销时填写订单金额，由系统按券规则计算优惠金额并留下核销记录。
                满减券按固定金额减免；折扣券按「订单金额 ×（1 − 折扣率）」计算，四舍五入到分并受最高优惠封顶。
              </div>
            </div>
          </template>
        </template>
      </div>
    </el-drawer>

    <!-- 核销弹窗 -->
    <el-dialog
      v-model="redeemVisible"
      title="核销优惠券"
      width="520px"
      destroy-on-close
      class="redeem-dialog"
      @closed="resetRedeemForm"
    >
      <div v-if="redeemTarget" class="redeem-target">
        <div class="redeem-head">
          <b>{{ redeemTarget.couponName }}</b>
          <el-tag
            size="small"
            effect="plain"
            :type="redeemTarget.couponType === 'DISCOUNT' ? 'warning' : 'primary'"
          >
            {{ redeemTarget.couponTypeText }}
          </el-tag>
          <span class="code-text">{{ redeemTarget.couponCode }}</span>
        </div>
        <div class="redeem-rule">{{ redeemTarget.ruleText }}</div>
        <div class="redeem-rule muted">
          客户：{{ redeemTarget.customerName }}（{{ redeemTarget.customerPhoneMasked || '未留电话' }}）· 有效期至 {{ dateTimeOf(redeemTarget.validEnd) }}
        </div>
      </div>

      <el-form label-width="92px" class="redeem-form">
        <el-form-item label="订单金额" required>
          <el-input-number
            v-model="redeemForm.orderAmount"
            :min="0.01"
            :precision="2"
            :step="10"
            :controls="false"
            placeholder="输入本次订单金额（元）"
            class="redeem-amount-input"
            style="width: 100%"
          />
          <div class="form-tip">订单金额用于校验使用门槛，也是折扣券计算优惠的基数。</div>
        </el-form-item>
        <el-form-item label="关联订单号">
          <el-input
            v-model="redeemForm.orderNo"
            maxlength="64"
            placeholder="选填，如 SO202612260001"
            class="redeem-order-input"
          />
        </el-form-item>
        <el-form-item label="核销备注">
          <el-input
            v-model="redeemForm.remark"
            maxlength="255"
            placeholder="选填，如：客户到店消费"
            class="redeem-remark-input"
          />
        </el-form-item>
      </el-form>

      <div class="redeem-preview" :class="{ invalid: redeemBlocked }">
        <template v-if="redeemBlocked">
          <span class="redeem-preview-label">暂不可核销</span>
          <span class="redeem-block-text">{{ redeemErrorText }}</span>
        </template>
        <template v-else>
          <span class="redeem-preview-label">预计优惠金额</span>
          <b class="redeem-preview-value">¥{{ money(redeemPreviewDiscount) }}</b>
          <span class="redeem-preview-note">最终以提交时后端按券规则计算为准</span>
        </template>
      </div>

      <template #footer>
        <el-button @click="redeemVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="redeeming"
          :disabled="redeemBlocked"
          class="redeem-submit-btn"
          @click="handleRedeemSubmit"
        >
          确认核销
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheck, CircleClose, Plus, Refresh, Search, Ticket, View } from '@element-plus/icons-vue'
import {
  getCouponDetailApi,
  getCouponSummaryApi,
  pageCouponsApi,
  redeemCouponApi,
  voidCouponApi,
  type CouponIssue,
  type CouponIssueQueryParams,
  type CouponIssueStatus,
  type CouponIssueSummary,
  type CouponSourceType,
  type CouponType
} from '@/api/promo'
import { useUserStore } from '@/stores/user'
import { canMaintainCoupon } from '@/utils/role'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
/** 创建 / 作废限主管级及以上（与后端 CouponService 同源） */
const canManage = computed(() => canMaintainCoupon(userStore.userInfo))

/** ≤1366 宽度（常见 1280 屏）隐藏「发放信息」列，避免表格横向滚动；发放信息仍可在详情抽屉查看 */
const compact = ref(typeof window !== 'undefined' && window.innerWidth <= 1366)
function syncCompact() {
  compact.value = window.innerWidth <= 1366
}

const STATUS_TAG: Record<string, 'success' | 'primary' | 'warning' | 'danger' | 'info'> = {
  U: 'success',
  D: 'primary',
  E: 'warning',
  V: 'danger'
}

/* ==================== 统计 ==================== */

const summary = ref<CouponIssueSummary>({
  total: 0,
  unused: 0,
  used: 0,
  expired: 0,
  voidCount: 0,
  usedDiscountAmount: 0
})

async function fetchSummary() {
  try {
    summary.value = await getCouponSummaryApi()
  } catch {
    /* 统计失败不影响列表 */
  }
}

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<CouponIssue[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  type: undefined as CouponType | undefined,
  status: undefined as CouponIssueStatus | undefined,
  sourceType: undefined as CouponSourceType | undefined,
  couponId: undefined as number | undefined
})

async function fetchList() {
  loading.value = true
  try {
    const params: CouponIssueQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
      type: query.type,
      status: query.status,
      sourceType: query.sourceType,
      couponId: query.couponId
    }
    const data = await pageCouponsApi(params)
    if (data.records.length === 0 && query.page > 1 && data.total > 0) {
      query.page -= 1
      loading.value = false
      await fetchList()
      return
    }
    list.value = data.records
    total.value = data.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function refreshAll() {
  await Promise.all([fetchList(), fetchSummary()])
}

function handleSearch() {
  query.page = 1
  void fetchList()
}

function handleReset() {
  query.keyword = ''
  query.type = undefined
  query.status = undefined
  query.sourceType = undefined
  query.couponId = undefined
  query.page = 1
  void fetchList()
}

function clearCouponScope() {
  query.couponId = undefined
  query.page = 1
  void fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  void fetchList()
}

function goCreate() {
  router.push('/promo/coupon/create')
}

/* ==================== 详情抽屉 ==================== */

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<CouponIssue | null>(null)

async function openDetail(row: CouponIssue) {
  detail.value = null
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await getCouponDetailApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    detailLoading.value = false
  }
}

/* ==================== 核销 ==================== */

const redeemVisible = ref(false)
const redeeming = ref(false)
const redeemTarget = ref<CouponIssue | null>(null)
const redeemForm = reactive({
  orderAmount: undefined as number | undefined,
  orderNo: '',
  remark: ''
})

function openRedeem(row: CouponIssue) {
  redeemTarget.value = row
  redeemForm.orderAmount = undefined
  redeemForm.orderNo = ''
  redeemForm.remark = ''
  redeemVisible.value = true
}

function resetRedeemForm() {
  redeemTarget.value = null
  redeemForm.orderAmount = undefined
  redeemForm.orderNo = ''
  redeemForm.remark = ''
}

function isBlankNumber(value: unknown): boolean {
  return value === null || value === undefined || value === '' || Number.isNaN(Number(value))
}

function plainNumber(value?: number | null): string {
  if (value === null || value === undefined) return '0'
  return String(Number(Number(value).toFixed(2)))
}

const redeemBlocked = computed(() => {
  const target = redeemTarget.value
  if (!target) return true
  if (isBlankNumber(redeemForm.orderAmount)) return true
  const amount = Number(redeemForm.orderAmount)
  const threshold = Number(target.thresholdAmount || 0)
  return amount <= 0 || amount < threshold
})

const redeemErrorText = computed(() => {
  const target = redeemTarget.value
  if (!target) return ''
  if (isBlankNumber(redeemForm.orderAmount) || Number(redeemForm.orderAmount) <= 0) {
    return '请输入大于 0 的订单金额'
  }
  const threshold = Number(target.thresholdAmount || 0)
  if (Number(redeemForm.orderAmount) < threshold) {
    return `订单金额未达到使用门槛（满${plainNumber(threshold)}元可用）`
  }
  return ''
})

/** 仅用于弹窗内的优惠预览，最终优惠金额以后端返回为准 */
const redeemPreviewDiscount = computed(() => {
  const target = redeemTarget.value
  if (!target || isBlankNumber(redeemForm.orderAmount)) return 0
  const amount = Number(redeemForm.orderAmount)
  if (amount <= 0) return 0
  const threshold = Number(target.thresholdAmount || 0)
  if (amount < threshold) return 0
  let discount = 0
  if (target.couponType === 'DISCOUNT') {
    const rate = Number(target.discountRate || 0)
    discount = Math.round(amount * (1 - rate) * 100) / 100
    if (target.maxDiscount != null) discount = Math.min(discount, Number(target.maxDiscount))
  } else {
    discount = Number(target.reduceAmount || 0)
  }
  discount = Math.max(0, Math.min(discount, amount))
  return Math.round(discount * 100) / 100
})

async function handleRedeemSubmit() {
  const target = redeemTarget.value
  if (!target || redeemBlocked.value || redeeming.value) return
  redeeming.value = true
  try {
    const res = await redeemCouponApi(target.id, {
      orderAmount: Number(redeemForm.orderAmount),
      orderNo: redeemForm.orderNo.trim() || undefined,
      remark: redeemForm.remark.trim() || undefined
    })
    ElMessage.success(`核销成功，本次优惠 ¥${money(res.discountAmount)}`)
    redeemVisible.value = false
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  } finally {
    redeeming.value = false
  }
}

/* ==================== 作废 ==================== */

async function handleVoid(row: CouponIssue) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt(
      `确定作废这张券吗？作废后不可恢复，也不能再核销。\n券码 ${row.couponCode} · ${row.couponName} · 客户 ${row.customerName}`,
      '作废优惠券',
      {
        type: 'warning',
        confirmButtonText: '确认作废',
        cancelButtonText: '再想想',
        inputPlaceholder: '作废原因（选填）'
      }
    )
    reason = (result.value || '').trim()
  } catch {
    return
  }
  try {
    await voidCouponApi(row.id, { reason: reason || undefined })
    ElMessage.success('优惠券已作废')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 展示辅助 ==================== */

function money(value?: number | null): string {
  const n = typeof value === 'number' ? value : Number(value) || 0
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function dateTimeOf(value?: string | null): string {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

onMounted(async () => {
  window.addEventListener('resize', syncCompact)
  const raw = route.query.couponId
  const text = Array.isArray(raw) ? raw[0] : raw
  const n = text ? Number(text) : NaN
  if (Number.isFinite(n) && n > 0) {
    query.couponId = n
  }
  await refreshAll()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', syncCompact)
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
  grid-template-columns: repeat(6, minmax(120px, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.kpi {
  border-radius: 8px;
  padding: 12px 14px;
  border: 1px solid #f0f2f5;
  background: #fafcff;
  min-width: 0;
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
  white-space: nowrap;
}

.kpi-value.tone-blue {
  color: #409eff;
}

.kpi-value.tone-green {
  color: #67c23a;
}

.kpi-value.tone-orange {
  color: #e6a23c;
}

.kpi-value.tone-red {
  color: #f56c6c;
}

.kpi-value.tone-grey {
  color: #909399;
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
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 筛选栏 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}

.coupon-scope-tag {
  margin-left: 2px;
}

.coupon-table {
  width: 100%;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  line-height: 1.5;
}

.name-top {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.coupon-name {
  font-weight: 600;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.coupon-name + .el-tag {
  flex: 0 0 auto;
}

.rule-text {
  font-size: 12px;
  color: #909399;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.customer-name {
  font-weight: 500;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.source-text {
  font-size: 13px;
  color: #606266;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.code-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  color: #606266;
  letter-spacing: 0.2px;
}

.valid-cell,
.used-cell,
.void-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.45;
  min-width: 0;
}

.valid-end {
  font-size: 13px;
  color: #303133;
}

.used-discount {
  color: #f56c6c;
  font-weight: 600;
  font-size: 13px;
}

.void-text {
  color: #909399;
  font-weight: 500;
  font-size: 13px;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.muted.small {
  font-size: 11px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

/* 操作栏：圆形图标按钮（与其他列表一致） */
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

.op-bar .op-icon.el-button.is-text.el-button--danger {
  color: #f56c6c;
}

/* 详情抽屉 */
.drawer-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.drawer-title {
  font-size: 17px;
  font-weight: 600;
  color: #303133;
}

.detail-body {
  min-height: 200px;
}

.detail-desc {
  width: 100%;
}

.sum-pay {
  color: #f56c6c;
  font-size: 15px;
}

.flow-tip {
  margin-top: 16px;
  padding: 12px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
  font-size: 12px;
  color: #909399;
  line-height: 1.7;
}

.flow-tip-title {
  font-size: 13px;
  font-weight: 600;
  color: #606266;
  margin-bottom: 8px;
}

/* 核销弹窗 */
.redeem-target {
  padding: 10px 12px;
  margin-bottom: 14px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
  line-height: 1.7;
}

.redeem-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 14px;
  color: #303133;
}

.redeem-rule {
  font-size: 12px;
  color: #606266;
  word-break: break-word;
}

.redeem-rule.muted {
  color: #909399;
}

.redeem-form .form-tip {
  width: 100%;
  margin: 4px 0 0;
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.5;
}

.redeem-preview {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 10px;
  padding: 10px 14px;
  border: 1px solid #d9ecff;
  border-radius: 8px;
  background: #f5faff;
}

.redeem-preview.invalid {
  border-color: #fde2e2;
  background: #fef7f7;
}

.redeem-preview-label {
  font-size: 12px;
  color: #909399;
}

.redeem-preview-value {
  font-size: 22px;
  font-weight: 700;
  color: #f56c6c;
  line-height: 1.1;
}

.redeem-preview-note {
  font-size: 12px;
  color: #a8abb2;
}

.redeem-block-text {
  font-size: 13px;
  color: #f56c6c;
}

@media (max-width: 1280px) {
  .kpi-row {
    grid-template-columns: repeat(3, minmax(120px, 1fr));
  }
}
</style>
