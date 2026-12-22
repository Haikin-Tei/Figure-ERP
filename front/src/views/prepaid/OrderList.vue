<!-- 储值卡充值 → 储值卡购买记录（售卡订单列表 / 查询 / 一次延期 / 作废 / 删除） -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><CreditCard /></el-icon>
          储值卡购买记录
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canWrite" type="primary" :icon="Plus" @click="goCreate">客户购买储值卡</el-button>
        </div>
      </div>
      <p class="page-desc">
        客户购买储值卡生成的售卡订单与卡号（一张卡一条记录）：金额、有效期、可延期月数按售卡时模板快照执行，
        到期时间自购买时间起算；状态由后端按到期时间推导为「生效中 / 已过期 / 长期有效 / 已作废」，售后退卡后为「已退卡」。
        每张卡可申请一次延期（按模板的可延期月数）；作废后不可恢复，仅已作废的订单可删除。
        消费登记 / 退货回退 / 退卡结算在「储值卡售后」办理；查询对所有登录用户开放，售卡 / 延期 / 作废 / 删除限销售岗或主管级及以上。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row kpi-five">
        <div class="kpi">
          <div class="kpi-label">售卡总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">已作废 {{ summary.cancelledCount }} 张 · 已退卡 {{ summary.refundedCount }} 张</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">生效中</div>
          <div class="kpi-value tone-green">{{ summary.activeCount }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">未到期、不含长期有效</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已过期</div>
          <div class="kpi-value tone-orange">{{ summary.expiredCount }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">仍可申请一次延期（如模板允许）</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">长期有效</div>
          <div class="kpi-value tone-blue">{{ summary.longTermCount }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">无到期日、不支持延期</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">累计实收</div>
          <div class="kpi-value tone-amber">¥{{ money(summary.totalPayAmount) }}</div>
          <div class="kpi-sub">赠送 ¥{{ money(summary.totalBonusAmount) }}（仅未作废卡；已退卡 ¥{{ money(summary.refundedAmount) }}）</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="订单号 / 卡号 / 客户 / 电话 / 模板名称"
          clearable
          style="width: 250px"
          :prefix-icon="Search"
          class="order-keyword-input"
          @keyup.enter="handleSearch"
        />
        <el-select
          v-model="query.status"
          placeholder="卡状态"
          clearable
          style="width: 128px"
          class="order-status-filter"
          @change="handleSearch"
        >
          <el-option v-for="(label, code) in dicts.statuses" :key="code" :label="label" :value="code" />
        </el-select>
        <el-select
          v-model="query.templateId"
          placeholder="储值卡模板"
          clearable
          style="width: 176px"
          class="order-template-filter"
          @change="handleSearch"
        >
          <el-option
            v-for="t in templateOptions"
            :key="t.id"
            :label="templateOptionLabel(t)"
            :value="t.id"
          />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="购买开始"
          end-placeholder="购买结束"
          style="width: 236px"
          class="order-date-range"
          @change="handleSearch"
        />
        <el-select v-model="query.sortBy" style="width: 176px" class="order-sort-select" @change="handleSearch">
          <el-option label="购买时间倒序" value="buyTimeDesc" />
          <el-option label="购买时间正序" value="buyTimeAsc" />
          <el-option label="实付金额从高到低" value="payAmountDesc" />
        </el-select>
        <el-button type="primary" :icon="Search" class="order-search-btn" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" class="order-reset-btn" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="order-table">
        <el-table-column label="卡号 / 订单号" min-width="196">
          <template #default="{ row }">
            <div class="no-cell">
              <span class="card-no mono">{{ row.cardNo }}</span>
              <span class="muted small mono">{{ row.orderNo }}</span>
              <span class="muted small">购买 {{ dateTimeOf(row.buyTime) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="储值卡模板" min-width="148">
          <template #default="{ row }">
            <div class="cell-col">
              <span class="tpl-name">{{ row.templateName }}</span>
              <span class="muted small">到账 ¥{{ money(row.totalAmount) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="客户" min-width="148">
          <template #default="{ row }">
            <div class="cell-col">
              <span class="cust-name">{{ row.customerName }}</span>
              <span class="muted">{{ row.customerPhone || '—' }}</span>
              <span v-if="row.customerId" class="muted small">已关联大客户档案</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="金额（元）" width="150">
          <template #default="{ row }">
            <div class="cell-col money-cell">
              <div class="pay-line">
                <span class="muted">实付</span>
                <b class="pay-amount">¥{{ money(row.payAmount) }}</b>
              </div>
              <span v-if="Number(row.bonusAmount) > 0" class="muted small">赠送 +¥{{ money(row.bonusAmount) }}</span>
              <span v-else class="muted small">无赠送</span>
              <span class="muted small">到账 ¥{{ money(row.totalAmount) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="有效期 / 到期" min-width="204">
          <template #default="{ row }">
            <div class="cell-col">
              <div class="valid-line">
                <el-tag v-if="row.longTerm" type="primary" size="small" effect="light">长期有效</el-tag>
                <span v-else class="expire-text">{{ dateTimeOf(row.expireTime) }} 到期</span>
                <el-tag v-if="row.extended" type="warning" size="small" effect="plain">已延期</el-tag>
              </div>
              <span class="muted small">{{ ruleText(row) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="116" align="center">
          <template #default="{ row }">
            <div class="status-cell">
              <el-tag :type="statusTagType(row.displayStatus)" size="small" effect="light">
                {{ row.statusText }}
              </el-tag>
              <span class="muted small">{{ statusSubText(row) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="156" align="center" fixed="right">
          <template #default="{ row }">
            <div class="op-bar">
              <el-tooltip content="查看详情" placement="top" :show-after="200">
                <el-button class="op-icon" circle text aria-label="查看详情" @click="openDetail(row)">
                  <el-icon><View /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canExtend" content="申请延期" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="primary" aria-label="申请延期" @click="handleExtend(row)">
                  <el-icon><Timer /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canCancel" content="作废储值卡" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="warning" aria-label="作废储值卡" @click="handleCancel(row)">
                  <el-icon><CircleClose /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canDelete" content="删除订单" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="danger" aria-label="删除订单" @click="handleDelete(row)">
                  <el-icon><Delete /></el-icon>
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
    <el-drawer v-model="detailVisible" size="560px" destroy-on-close>
      <template #header>
        <div class="drawer-head">
          <span class="drawer-title">售卡订单详情</span>
          <span v-if="detail" class="mono detail-no">{{ detail.cardNo }}</span>
          <el-tag v-if="detail" :type="statusTagType(detail.displayStatus)" size="small" effect="light">
            {{ detail.statusText }}
          </el-tag>
        </div>
      </template>

      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-alert
            v-if="detail.status === 'C'"
            type="error"
            :closable="false"
            show-icon
            class="detail-alert"
            :title="`已作废：${detail.cancelReason || '未填写作废原因'}`"
          />
          <el-alert
            v-else-if="detail.status === 'R'"
            type="info"
            :closable="false"
            show-icon
            class="detail-alert"
            :title="`已退卡：退款 ¥${money(detail.refundAmount)}${detail.refundTypeText ? `（${detail.refundTypeText}）` : ''}${detail.refundTime ? ` · ${dateTimeOf(detail.refundTime)}` : ''}`"
          />
          <el-alert
            v-else-if="detail.displayStatus === 'E'"
            type="warning"
            :closable="false"
            show-icon
            class="detail-alert"
            :title="`已过期 ${Math.abs(Number(detail.daysLeft || 0))} 天${detail.canExtend ? '，仍可申请一次延期' : ''}`"
          />

          <el-descriptions :column="2" border size="small" class="detail-desc">
            <el-descriptions-item label="卡号">
              <span class="mono">{{ detail.cardNo }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="订单号">
              <span class="mono">{{ detail.orderNo }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="储值卡模板" :span="2">{{ detail.templateName }}</el-descriptions-item>
            <el-descriptions-item label="客户">{{ detail.customerName }}</el-descriptions-item>
            <el-descriptions-item label="电话">{{ detail.customerPhone || '—' }}</el-descriptions-item>
            <el-descriptions-item label="客户档案">
              {{ detail.customerId ? '已关联大客户档案' : '散客（未关联）' }}
            </el-descriptions-item>
            <el-descriptions-item label="经办人">{{ detail.operator || '—' }}</el-descriptions-item>
            <el-descriptions-item label="实付金额">¥{{ money(detail.payAmount) }}</el-descriptions-item>
            <el-descriptions-item label="赠送金额">¥{{ money(detail.bonusAmount) }}</el-descriptions-item>
            <el-descriptions-item label="到账金额">
              <b class="sum-pay">¥{{ money(detail.totalAmount) }}</b>
            </el-descriptions-item>
            <el-descriptions-item label="有效期">{{ detail.validityText }}</el-descriptions-item>
            <el-descriptions-item label="延期规则" :span="2">
              {{ detail.extendable ? `每张卡可申请一次延期，顺延 ${detail.extendMonths} 个月` : '不支持延期' }}
            </el-descriptions-item>
            <el-descriptions-item label="延期情况" :span="2">
              <template v-if="detail.extended">
                <el-tag type="warning" size="small" effect="plain">已延期</el-tag>
                办理时间 {{ dateTimeOf(detail.extendTime) || '—' }}
              </template>
              <span v-else class="muted">未延期{{ detail.extendable ? '（可申请一次）' : '' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="购买时间">{{ dateTimeOf(detail.buyTime) }}</el-descriptions-item>
            <el-descriptions-item label="到期时间">
              {{ detail.longTerm ? '长期有效（无到期日）' : dateTimeOf(detail.expireTime) }}
            </el-descriptions-item>
            <el-descriptions-item label="建单时间">{{ dateTimeOf(detail.createTime) || '—' }}</el-descriptions-item>
            <el-descriptions-item label="当前状态">
              {{ detail.statusText }}（{{ statusSubText(detail) }}）
            </el-descriptions-item>
            <el-descriptions-item
              v-if="Number(detail.consumedAmount) > 0 || Number(detail.returnedAmount) > 0 || detail.status === 'R'"
              label="消费 / 退货回退"
            >
              已消费 ¥{{ money(detail.consumedAmount) }} / 回退 ¥{{ money(detail.returnedAmount) }}
            </el-descriptions-item>
            <el-descriptions-item
              v-if="Number(detail.consumedAmount) > 0 || Number(detail.returnedAmount) > 0 || detail.status === 'R'"
              label="剩余余额"
            >
              ¥{{ money(detail.balanceAmount) }}<span class="muted">（{{ detail.discountText }}）</span>
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.status === 'R'" label="退卡金额">
              ¥{{ money(detail.refundAmount) }}<span class="muted">（{{ detail.refundTypeText || '—' }}）</span>
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.status === 'R'" label="退卡时间">
              {{ dateTimeOf(detail.refundTime) || '—' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.status === 'R'" label="退卡原因" :span="2">
              {{ detail.refundReason || '未填写' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.status === 'R'" label="退卡经办人">
              {{ detail.refundOperator || '—' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.status === 'C'" label="作废时间">
              {{ dateTimeOf(detail.cancelTime) || '—' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.status === 'C'" label="作废原因" :span="2">
              {{ detail.cancelReason || '未填写' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.remark" label="备注" :span="2">
              {{ detail.remark }}
            </el-descriptions-item>
          </el-descriptions>

          <div class="flow-tip">
            <div class="flow-tip-title">规则说明</div>
            <div>
              金额与有效期为售卡时模板快照，模板后来调整不影响本卡。
              {{ detail.longTerm ? '本卡长期有效，没有到期日，不支持延期。' : `到期时间 = 购买时间 + ${detail.validityText}${detail.extended ? ` + 延期 ${detail.extendMonths} 个月` : ''}。` }}
              {{ detail.extendable ? '每张卡仅可申请一次延期（未到期的从原到期日顺延，已过期的从申请时间起算）。' : '' }}
              作废后不可恢复，仅「已作废」的订单可删除；售后退卡后为「已退卡」（未消费全额退实付 / 已消费按折扣比例退剩余余额），
              消费登记、退货回退与退卡结算在「储值卡售后」办理。
            </div>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  CircleClose,
  CreditCard,
  Delete,
  Plus,
  Refresh,
  Search,
  Timer,
  View
} from '@element-plus/icons-vue'
import {
  cancelPrepaidOrderApi,
  deletePrepaidOrderApi,
  extendPrepaidOrderApi,
  getPrepaidOrderApi,
  getPrepaidOrderDictsApi,
  getPrepaidOrderSummaryApi,
  getPrepaidTemplateOptionsApi,
  pagePrepaidOrdersApi,
  type PrepaidOrder,
  type PrepaidOrderQueryParams,
  type PrepaidOrderSummary,
  type PrepaidTemplateOption
} from '@/api/prepaid'
import { useUserStore } from '@/stores/user'
import { canMaintainPrepaidOrder } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()
/** 售卡订单维护限销售岗 + 主管级及以上（与后端 requireWriter 同源） */
const canWrite = computed(() => canMaintainPrepaidOrder(userStore.userInfo))

/* ==================== 字典 / 模板下拉 ==================== */

const dicts = reactive({
  statuses: {} as Record<string, string>
})

const templateOptions = ref<PrepaidTemplateOption[]>([])

async function loadDicts() {
  try {
    const data = await getPrepaidOrderDictsApi()
    dicts.statuses = data.statuses || {}
  } catch {
    /* 字典失败不影响列表展示（状态中文由后端字段带出） */
  }
}

async function loadTemplateOptions() {
  try {
    // 筛选下拉要覆盖已停用的历史模板，否则按模板筛不到老订单
    templateOptions.value = await getPrepaidTemplateOptionsApi(true)
  } catch {
    templateOptions.value = []
  }
}

function templateOptionLabel(t: PrepaidTemplateOption): string {
  return `${t.name} · 到账 ¥${money(t.totalAmount)}`
}

/* ==================== 统计 ==================== */

const summary = ref<PrepaidOrderSummary>({
  total: 0,
  activeCount: 0,
  expiredCount: 0,
  longTermCount: 0,
  cancelledCount: 0,
  totalPayAmount: 0,
  totalBonusAmount: 0,
  refundedCount: 0,
  refundedAmount: 0
})

async function fetchSummary() {
  try {
    summary.value = await getPrepaidOrderSummaryApi()
  } catch {
    /* 统计失败不影响列表 */
  }
}

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<PrepaidOrder[]>([])
const total = ref(0)
const dateRange = ref<[string, string] | null>(null)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: undefined as string | undefined,
  templateId: undefined as number | undefined,
  sortBy: 'buyTimeDesc'
})

async function fetchList() {
  loading.value = true
  try {
    const params: PrepaidOrderQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
      status: query.status || undefined,
      templateId: query.templateId,
      startDate: dateRange.value?.[0] || undefined,
      endDate: dateRange.value?.[1] || undefined,
      sortBy: query.sortBy
    }
    const data = await pagePrepaidOrdersApi(params)
    // 删掉当页最后一条后页码可能越界：回到上一页重取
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
  query.status = undefined
  query.templateId = undefined
  query.sortBy = 'buyTimeDesc'
  dateRange.value = null
  query.page = 1
  void fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  void fetchList()
}

function goCreate() {
  router.push('/prepaid/order/create')
}

/* ==================== 一次延期 / 作废 / 删除 ==================== */

async function handleExtend(row: PrepaidOrder) {
  try {
    await ElMessageBox.confirm(
      `确定为「${row.customerName}」的储值卡「${row.cardNo}」申请一次延期吗？` +
        `将按模板规则顺延 ${row.extendMonths} 个月（当前到期时间 ${dateTimeOf(row.expireTime)}）。` +
        `每张卡只能申请一次延期，延期后不可撤销。`,
      '申请延期',
      { type: 'warning', confirmButtonText: '确认延期', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  try {
    await extendPrepaidOrderApi(row.id)
    ElMessage.success(`已申请延期，到期时间顺延 ${row.extendMonths} 个月`)
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

async function handleCancel(row: PrepaidOrder) {
  let reason = ''
  try {
    const res = await ElMessageBox.prompt(
      `确定作废「${row.customerName}」的储值卡「${row.cardNo}」吗？作废后不可恢复，可填写作废原因（选填）。`,
      '作废储值卡',
      {
        type: 'warning',
        confirmButtonText: '作废储值卡',
        cancelButtonText: '再想想',
        inputPlaceholder: '作废原因（选填，最多 255 个字符）',
        inputValidator: (value: string) => !value || value.length <= 255 || '作废原因最多 255 个字符'
      }
    )
    reason = res.value || ''
  } catch {
    return
  }
  try {
    await cancelPrepaidOrderApi(row.id, reason)
    ElMessage.success('储值卡已作废')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

async function handleDelete(row: PrepaidOrder) {
  try {
    await ElMessageBox.confirm(
      `确定删除已作废的售卡订单「${row.orderNo}」（卡号 ${row.cardNo}）吗？删除后不可恢复。`,
      '删除订单',
      { type: 'warning', confirmButtonText: '删除订单', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  try {
    await deletePrepaidOrderApi(row.id)
    ElMessage.success('售卡订单已删除')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 详情抽屉 ==================== */

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<PrepaidOrder | null>(null)

async function openDetail(row: PrepaidOrder) {
  detail.value = null
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await getPrepaidOrderApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    detailLoading.value = false
  }
}

/* ==================== 展示辅助 ==================== */

const STATUS_TAG: Record<string, 'primary' | 'success' | 'info' | 'warning' | 'danger'> = {
  A: 'success',
  E: 'warning',
  L: 'primary',
  C: 'info',
  R: 'info'
}

function statusTagType(displayStatus: string) {
  return STATUS_TAG[displayStatus] || 'info'
}

/** 状态下方小字：剩余 / 已过期天数、长期有效、作废时间 */
function statusSubText(row: PrepaidOrder): string {
  if (row.displayStatus === 'C') {
    return row.cancelTime ? `作废 ${dateTimeOf(row.cancelTime).slice(0, 10)}` : '已作废'
  }
  if (row.displayStatus === 'R') {
    return row.refundTime ? `退卡 ${dateTimeOf(row.refundTime).slice(0, 10)}` : '已退卡'
  }
  if (row.longTerm) return '无到期日'
  const days = Number(row.daysLeft || 0)
  if (row.displayStatus === 'E') return `已过期 ${Math.abs(days)} 天`
  return `剩余 ${days} 天`
}

/** 有效期列第二行：有效期 + 延期规则 + 是否已延期 */
function ruleText(row: PrepaidOrder): string {
  if (row.longTerm) return '无到期日 · 不支持延期'
  const rule = row.extendable ? `可延期 ${row.extendMonths} 个月（限 1 次）` : '不支持延期'
  const extended = row.extended ? ` · 已延期 ${dateTimeOf(row.extendTime).slice(0, 10)}` : ''
  return `${row.validityText} · ${rule}${extended}`
}

function money(value?: number | null): string {
  const n = typeof value === 'number' ? value : Number(value) || 0
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function dateTimeOf(value?: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}

onMounted(async () => {
  void loadDicts()
  void loadTemplateOptions()
  await refreshAll()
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
  margin-bottom: 16px;
}

.kpi-row.kpi-five {
  grid-template-columns: repeat(5, minmax(140px, 1fr));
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
  font-size: 24px;
  font-weight: 700;
  color: #303133;
  margin: 6px 0 4px;
  line-height: 1.1;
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
.kpi-value.tone-amber {
  color: #d48806;
  font-size: 21px;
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

.order-table {
  width: 100%;
}

.no-cell,
.cell-col,
.status-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  line-height: 1.5;
}

.status-cell {
  align-items: center;
}

.card-no {
  font-weight: 600;
  color: #303133;
}

.tpl-name,
.cust-name {
  font-weight: 600;
  color: #303133;
}

.pay-line {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.pay-amount {
  color: #67c23a;
  font-size: 15px;
}

.valid-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
}

.expire-text {
  color: #303133;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.muted.small {
  font-size: 11px;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

/* 操作栏：圆形图标按钮，统一 28px 高、垂直居中（与订单 / 回收列表同一套样式） */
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

.op-bar .op-icon.el-button.is-text.el-button--warning {
  color: #e6a23c;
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

.detail-no {
  color: #606266;
}

.detail-body {
  min-height: 200px;
}

.detail-alert {
  margin-bottom: 12px;
}

.detail-desc {
  width: 100%;
}

.sum-pay {
  color: #e6a23c;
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
  margin-bottom: 4px;
}
</style>
