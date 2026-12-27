<!-- 回收系统 → 二手商品回收列表（回收单列表 / 查询 / 状态流转） -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><RefreshLeft /></el-icon>
          二手商品回收列表
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canWrite" type="primary" :icon="Plus" @click="goCreate">新增回收单</el-button>
        </div>
      </div>
      <p class="page-desc">
        客户把闲置手办卖回工作室的回收单据：客户同意 → 新建回收单（待收货）→ 客户寄货到工作室 →
        确认收货 → 验货通过则「验货收购」并打款给客户，不合适则「验货退回」。
        列表可按展示图片快速辨认回收商品；客户手机号默认打码，点操作栏眼睛可查看完整号码。
        待收货阶段可编辑或取消；已收购后的二次上架 / 拍卖不在本系统内。查询对所有登录用户开放。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">回收单总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">含已退回 / 已取消</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">待收货</div>
          <div class="kpi-value tone-orange">{{ summary.pendingReceive }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">等客户寄货到工作室</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">待验货</div>
          <div class="kpi-value tone-blue">{{ summary.pendingInspect }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">货已到工作室，等验货</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已收购</div>
          <div class="kpi-value tone-green">{{ summary.purchasedCount }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">累计打款 ¥{{ money(summary.purchasedAmount) }}</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="单号 / 客户 / 电话 / 商品 / 快递单号"
          clearable
          style="width: 260px"
          :prefix-icon="Search"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.status" placeholder="回收单状态" clearable style="width: 132px" @change="handleSearch">
          <el-option v-for="(label, code) in dicts.statuses" :key="code" :label="label" :value="code" />
        </el-select>
        <el-select v-model="query.itemCondition" placeholder="商品成色" clearable style="width: 132px" @change="handleSearch">
          <el-option v-for="(label, code) in dicts.conditions" :key="code" :label="label" :value="code" />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="建单开始"
          end-placeholder="建单结束"
          style="width: 240px"
          @change="handleSearch"
        />
        <el-select v-model="query.sortBy" style="width: 152px" @change="handleSearch">
          <el-option label="最近建单" value="createDesc" />
          <el-option label="最早建单" value="createAsc" />
          <el-option label="收购价从高到低" value="payAmountDesc" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="recycle-table">
        <el-table-column label="回收单号" min-width="140">
          <template #default="{ row }">
            <div class="no-cell">
              <span class="mono">{{ row.recycleNo }}</span>
              <span class="muted small">{{ dateTimeOf(row.createTime) }} 建单</span>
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

        <el-table-column label="客户" min-width="100">
          <template #default="{ row }">
            <div class="cust-cell">
              <span class="cust-name">{{ row.customerName }}</span>
              <span v-if="row.customerPhoneMasked" class="phone-line">
                <span class="phone-text">{{ revealedPhones[row.id] || row.customerPhoneMasked }}</span>
              </span>
              <span v-else class="muted">未留电话</span>
              <span v-if="row.customerId" class="muted small">已关联大客户档案</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="回收商品" min-width="136">
          <template #default="{ row }">
            <div class="item-cell">
              <span class="item-name" :title="row.itemName">{{ row.itemName }}</span>
              <div class="item-meta">
                <el-tag v-if="row.itemConditionText" size="small" type="info" effect="plain">
                  {{ row.itemConditionText }}
                </el-tag>
                <span class="muted">× {{ row.quantity }} 件</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="报价（元）" width="120">
          <template #default="{ row }">
            <div class="money-cell">
              <div v-if="row.payAmount !== null && row.payAmount !== undefined" class="pay-line">
                <span class="muted">收购价</span>
                <b class="pay-amount">¥{{ money(row.payAmount) }}</b>
              </div>
              <div class="muted small">期望 {{ row.expectedAmount != null ? `¥${money(row.expectedAmount)}` : '—' }}</div>
              <div class="muted small">初估 {{ row.offerAmount != null ? `¥${money(row.offerAmount)}` : '—' }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="寄回物流" min-width="110">
          <template #default="{ row }">
            <div v-if="row.trackingNo || row.expressCompany || row.receivedTime" class="logi-cell">
              <span v-if="row.expressCompany || row.trackingNo" class="logi-line">
                <span v-if="row.expressCompany" class="logi-company">{{ row.expressCompany }}</span>
                <span v-if="row.trackingNo" class="mono">{{ row.trackingNo }}</span>
              </span>
              <span v-if="row.receivedTime" class="muted small">收货 {{ dateTimeOf(row.receivedTime) }}</span>
            </div>
            <span v-else class="muted">未填</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="74" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small" effect="light">{{ row.statusText }}</el-tag>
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
              <el-tooltip v-if="row.canEdit" content="编辑回收单" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="primary" aria-label="编辑回收单" @click="goEdit(row)">
                  <el-icon><EditPen /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canReceive" content="确认收货" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="primary" aria-label="确认收货" @click="handleReceive(row)">
                  <el-icon><Box /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canInspect" content="验货处理" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="success" aria-label="验货处理" @click="openInspect(row)">
                  <el-icon><Finished /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canCancel" content="取消回收单" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="warning" aria-label="取消回收单" @click="handleCancel(row)">
                  <el-icon><CircleClose /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canDelete" content="删除回收单" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="danger" aria-label="删除回收单" @click="handleDelete(row)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </el-tooltip>
              <span v-if="!hasAnyAction(row)" class="muted">—</span>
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

    <!-- 验货处理弹窗：验货通过 → 收购打款；未通过 → 退回 -->
    <el-dialog v-model="inspectVisible" title="验货处理" width="540px" destroy-on-close @closed="resetInspect">
      <div v-if="inspectTarget" class="inspect-target">
        <span class="mono">{{ inspectTarget.recycleNo }}</span>
        <span class="inspect-target-text">
          {{ inspectTarget.customerName }} · {{ inspectTarget.itemName }} × {{ inspectTarget.quantity }} 件
        </span>
      </div>

      <el-form ref="inspectFormRef" :model="inspectForm" :rules="inspectRules" label-width="100px">
        <el-form-item label="验货结果" prop="result">
          <el-radio-group v-model="inspectForm.result" @change="handleInspectResultChange">
            <el-radio value="D">验货通过，收购并打款</el-radio>
            <el-radio value="J">验货未通过，退回客户</el-radio>
          </el-radio-group>
        </el-form-item>

        <template v-if="inspectForm.result === 'D'">
          <el-form-item label="最终收购价" prop="payAmount">
            <el-input-number
              v-model="inspectForm.payAmount"
              :min="0"
              :precision="2"
              :step="50"
              :controls="false"
              placeholder="打款金额"
              style="width: 200px"
            />
            <span class="field-tip">元 · 实际打款给客户的金额</span>
          </el-form-item>
          <el-form-item label="参考报价">
            <span class="muted">
              客户期望 {{ inspectTarget?.expectedAmount != null ? `¥${money(inspectTarget.expectedAmount)}` : '—' }}
              · 我方初估 {{ inspectTarget?.offerAmount != null ? `¥${money(inspectTarget.offerAmount)}` : '—' }}
            </span>
          </el-form-item>
          <div class="inspect-tip">
            确认后状态变为「已收购」，同时记录收购时间与打款时间；此操作不可回退。
          </div>
        </template>

        <template v-else>
          <el-form-item label="退回原因" prop="rejectReason">
            <el-input
              v-model="inspectForm.rejectReason"
              type="textarea"
              :rows="3"
              maxlength="255"
              show-word-limit
              placeholder="如：盒体压损、配件缺失，未达收购标准"
            />
          </el-form-item>
          <div class="inspect-tip">
            确认后状态变为「已退回」，退回原因会保留在单据里；此操作不可回退。
          </div>
        </template>
      </el-form>

      <template #footer>
        <el-button @click="inspectVisible = false">取消</el-button>
        <el-button
          :type="inspectForm.result === 'D' ? 'primary' : 'danger'"
          :loading="inspectSubmitting"
          @click="submitInspect"
        >
          {{ inspectForm.result === 'D' ? '确认收购并打款' : '确认退回' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" size="560px" destroy-on-close>
      <template #header>
        <div class="drawer-head">
          <span class="drawer-title">回收单详情</span>
          <span v-if="detail" class="mono detail-no">{{ detail.recycleNo }}</span>
          <el-tag v-if="detail" :type="statusTagType(detail.status)" size="small" effect="light">
            {{ detail.statusText }}
          </el-tag>
        </div>
      </template>

      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-alert
            v-if="detail.status === 'J'"
            type="error"
            :closable="false"
            show-icon
            class="detail-alert"
            :title="`已退回：${detail.rejectReason || '未填写退回原因'}`"
          />
          <el-alert
            v-else-if="detail.status === 'X'"
            type="info"
            :closable="false"
            show-icon
            class="detail-alert"
            title="已取消：建单后未发生实物往来，可在列表里删除"
          />

          <el-descriptions :column="2" border size="small" class="detail-desc">
            <el-descriptions-item label="客户">{{ detail.customerName }}</el-descriptions-item>
            <el-descriptions-item label="电话">{{ detail.customerPhone || '—' }}</el-descriptions-item>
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
            <el-descriptions-item label="回收商品" :span="2">{{ detail.itemName }}</el-descriptions-item>
            <el-descriptions-item label="成色">{{ detail.itemConditionText || '—' }}</el-descriptions-item>
            <el-descriptions-item label="件数">{{ detail.quantity }} 件</el-descriptions-item>
            <el-descriptions-item label="客户期望价">
              {{ detail.expectedAmount != null ? `¥${money(detail.expectedAmount)}` : '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="我方初估">
              {{ detail.offerAmount != null ? `¥${money(detail.offerAmount)}` : '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="最终收购价">
              <b v-if="detail.payAmount != null" class="sum-pay">¥{{ money(detail.payAmount) }}</b>
              <span v-else class="muted">未定价</span>
            </el-descriptions-item>
            <el-descriptions-item label="客户档案">
              {{ detail.customerId ? '已关联大客户档案' : '散客（未关联）' }}
            </el-descriptions-item>
            <el-descriptions-item label="快递公司">{{ detail.expressCompany || '—' }}</el-descriptions-item>
            <el-descriptions-item label="快递单号">
              <span class="mono">{{ detail.trackingNo || '—' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="建单人">{{ detail.operator || '—' }}</el-descriptions-item>
            <el-descriptions-item label="建单时间">{{ dateTimeOf(detail.createTime) || '—' }}</el-descriptions-item>
            <el-descriptions-item label="确认收货">{{ dateTimeOf(detail.receivedTime) || '—' }}</el-descriptions-item>
            <el-descriptions-item label="收购时间">{{ dateTimeOf(detail.purchasedTime) || '—' }}</el-descriptions-item>
            <el-descriptions-item label="打款时间">{{ dateTimeOf(detail.payTime) || '—' }}</el-descriptions-item>
            <el-descriptions-item v-if="detail.rejectReason" label="退回原因" :span="2">
              {{ detail.rejectReason }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.remark" label="备注" :span="2">
              {{ detail.remark }}
            </el-descriptions-item>
          </el-descriptions>

          <div class="flow-tip">
            <div class="flow-tip-title">流程说明</div>
            <div>待收货 → 客户寄货到工作室 → 确认收货（待验货）→ 验货收购（打款）或验货退回；已收购后可二次上架 / 拍卖（不在本系统内）。</div>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Box,
  CircleClose,
  Delete,
  Document,
  EditPen,
  Finished,
  Hide,
  Plus,
  Refresh,
  RefreshLeft,
  Search,
  View
} from '@element-plus/icons-vue'
import {
  changeRecycleOrderStatusApi,
  deleteRecycleOrderApi,
  getRecycleOrderApi,
  getRecycleOrderDictsApi,
  getRecycleOrderSummaryApi,
  pageRecycleOrdersApi,
  type RecycleOrder,
  type RecycleOrderQueryParams,
  type RecycleSummary
} from '@/api/recycle'
import { useUserStore } from '@/stores/user'
import { canMaintainRecycle } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()
/** 销售岗 + 主管级才能写（与后端 RecycleOrderService#requireWriter 同源） */
const canWrite = computed(() => canMaintainRecycle(userStore.userInfo))

/* ==================== 字典 ==================== */

const dicts = reactive({
  statuses: {} as Record<string, string>,
  conditions: {} as Record<string, string>
})

async function loadDicts() {
  try {
    const data = await getRecycleOrderDictsApi()
    dicts.statuses = data.statuses || {}
    dicts.conditions = data.conditions || {}
  } catch {
    /* 字典失败不影响列表展示（状态 / 成色中文由后端字段带出） */
  }
}

/* ==================== 统计 ==================== */

const summary = ref<RecycleSummary>({
  total: 0,
  pendingReceive: 0,
  pendingInspect: 0,
  purchasedCount: 0,
  purchasedAmount: 0
})

async function fetchSummary() {
  try {
    summary.value = await getRecycleOrderSummaryApi()
  } catch {
    /* 统计失败不影响列表 */
  }
}

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<RecycleOrder[]>([])
const total = ref(0)
const dateRange = ref<[string, string] | null>(null)
/** 点操作栏眼睛后展开的完整手机号（key = 回收单 id）；刷新 / 翻页清空恢复打码 */
const revealedPhones = ref<Record<number, string>>({})
const phoneLoadingId = ref<number | null>(null)

async function togglePhone(row: RecycleOrder) {
  if (revealedPhones.value[row.id]) {
    const next = { ...revealedPhones.value }
    delete next[row.id]
    revealedPhones.value = next
    return
  }
  if (!row.customerPhoneMasked) return
  phoneLoadingId.value = row.id
  try {
    const detail = await getRecycleOrderApi(row.id)
    if (detail.customerPhone) {
      revealedPhones.value = { ...revealedPhones.value, [row.id]: detail.customerPhone }
    } else {
      ElMessage.info('该客户未留电话')
    }
  } catch {
    /* 拦截器已提示 */
  } finally {
    phoneLoadingId.value = null
  }
}

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: undefined as string | undefined,
  itemCondition: undefined as string | undefined,
  sortBy: 'createDesc'
})

async function fetchList() {
  loading.value = true
  try {
    const params: RecycleOrderQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
      status: query.status || undefined,
      itemCondition: query.itemCondition || undefined,
      startDate: dateRange.value?.[0] || undefined,
      endDate: dateRange.value?.[1] || undefined,
      sortBy: query.sortBy
    }
    const data = await pageRecycleOrdersApi(params)
    // 删掉当页最后一条后页码可能越界：回到上一页重取
    if (data.records.length === 0 && query.page > 1 && data.total > 0) {
      query.page -= 1
      loading.value = false
      await fetchList()
      return
    }
    list.value = data.records
    total.value = data.total
    revealedPhones.value = {}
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
  query.itemCondition = undefined
  query.sortBy = 'createDesc'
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
  router.push('/recycle/create')
}

function goEdit(row: RecycleOrder) {
  router.push({ path: '/recycle/create', query: { id: row.id } })
}

/* ==================== 显示辅助 ==================== */

const STATUS_TAG: Record<string, 'primary' | 'success' | 'info' | 'warning' | 'danger'> = {
  P: 'warning',
  R: 'primary',
  D: 'success',
  J: 'danger',
  X: 'info'
}

function statusTagType(status: string) {
  return STATUS_TAG[status] || 'info'
}

/** 金额：1,299.00（不带 ¥，模板里按需要加）；空值显示 0.00 */
function money(value?: number | null): string {
  const n = typeof value === 'number' ? value : Number(value) || 0
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/** 日期时间：后端给 ISO 字符串（2026-12-18T09:30:00），截成 2026-12-18 09:30 */
function dateTimeOf(value?: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}

function hasAnyAction(row: RecycleOrder): boolean {
  return Boolean(row.canEdit || row.canReceive || row.canInspect || row.canCancel || row.canDelete)
}

/* ==================== 状态流转 ==================== */

async function handleReceive(row: RecycleOrder) {
  try {
    await ElMessageBox.confirm(
      `确认工作室已收到「${row.customerName}」寄来的「${row.itemName}」吗？确认后进入「待验货」，等待验货收购或退回。`,
      '确认收货',
      { type: 'info', confirmButtonText: '确认收货', cancelButtonText: '再看看' }
    )
  } catch {
    return
  }
  try {
    await changeRecycleOrderStatusApi(row.id, { status: 'R' })
    ElMessage.success('已确认收货，进入待验货')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

async function handleCancel(row: RecycleOrder) {
  try {
    await ElMessageBox.confirm(
      `确定取消回收单「${row.recycleNo}」吗？取消后不会发生货物往来，可在「已取消」状态里删除。`,
      '取消回收单',
      { type: 'warning', confirmButtonText: '取消回收单', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  try {
    await changeRecycleOrderStatusApi(row.id, { status: 'X' })
    ElMessage.success('回收单已取消')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

async function handleDelete(row: RecycleOrder) {
  try {
    await ElMessageBox.confirm(
      `确定删除已取消的回收单「${row.recycleNo}」吗？删除后不可恢复，只建议清理录错的单。`,
      '删除回收单',
      { type: 'warning', confirmButtonText: '删除回收单', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  try {
    await deleteRecycleOrderApi(row.id)
    ElMessage.success('回收单已删除')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 验货处理弹窗 ==================== */

const inspectVisible = ref(false)
const inspectSubmitting = ref(false)
const inspectFormRef = ref<FormInstance>()
const inspectTarget = ref<RecycleOrder | null>(null)

const inspectForm = reactive({
  /** D 验货收购 / J 验货退回 */
  result: 'D' as 'D' | 'J',
  /** 最终收购价；默认带出初估报价，没有则留空让人必填 */
  payAmount: null as number | null,
  rejectReason: ''
})

const inspectRules: FormRules = {
  payAmount: [
    {
      validator: (_rule, value, callback) => {
        if (inspectForm.result !== 'D') return callback()
        if (value === null || value === undefined || value === '') {
          return callback(new Error('请填写最终收购（打款）金额'))
        }
        if (Number(value) < 0) return callback(new Error('收购价不能为负数'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  rejectReason: [
    {
      validator: (_rule, value, callback) => {
        if (inspectForm.result !== 'J') return callback()
        if (!String(value || '').trim()) return callback(new Error('请填写退回原因'))
        callback()
      },
      trigger: 'blur'
    }
  ]
}

function openInspect(row: RecycleOrder) {
  inspectTarget.value = row
  inspectForm.result = 'D'
  inspectForm.payAmount = row.offerAmount ?? null
  inspectForm.rejectReason = ''
  inspectVisible.value = true
  nextTick(() => inspectFormRef.value?.clearValidate())
}

function handleInspectResultChange() {
  inspectFormRef.value?.clearValidate(['payAmount', 'rejectReason'])
}

function resetInspect() {
  inspectTarget.value = null
  inspectForm.result = 'D'
  inspectForm.payAmount = null
  inspectForm.rejectReason = ''
  inspectFormRef.value?.clearValidate()
}

async function submitInspect() {
  if (!inspectTarget.value || !inspectFormRef.value) return
  const valid = await inspectFormRef.value.validate().catch(() => false)
  if (!valid) return

  inspectSubmitting.value = true
  try {
    if (inspectForm.result === 'D') {
      const amount = Number(inspectForm.payAmount)
      await changeRecycleOrderStatusApi(inspectTarget.value.id, { status: 'D', payAmount: amount })
      ElMessage.success(`已收购，打款 ¥${money(amount)}`)
    } else {
      await changeRecycleOrderStatusApi(inspectTarget.value.id, {
        status: 'J',
        rejectReason: inspectForm.rejectReason.trim()
      })
      ElMessage.success('已标记退回')
    }
    inspectVisible.value = false
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  } finally {
    inspectSubmitting.value = false
  }
}

/* ==================== 详情抽屉 ==================== */

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<RecycleOrder | null>(null)

async function openDetail(row: RecycleOrder) {
  detail.value = null
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await getRecycleOrderApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    detailLoading.value = false
  }
}

onMounted(async () => {
  void loadDicts()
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

.recycle-table {
  width: 100%;
}

.recycle-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

.no-cell,
.cust-cell,
.item-cell,
.money-cell,
.logi-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  line-height: 1.5;
}

.cust-name {
  font-weight: 600;
  color: #303133;
}

/* 展示图片列：缩略图可点击放大，无图占位 */
.thumb {
  width: 48px;
  height: 48px;
  border-radius: 6px;
  display: block;
  border: 1px solid #f0f2f5;
  cursor: zoom-in;
}

.no-thumb {
  width: 48px;
  height: 48px;
  margin: 0 auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  border: 1px dashed #dcdfe6;
  background: #fafafa;
  color: #c0c4cc;
  font-size: 11px;
}

/* 客户手机号：默认打码，查看后显示完整号码 */
.phone-line {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  max-width: 100%;
}

.phone-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  color: #606266;
}

.item-name {
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.item-meta {
  display: flex;
  align-items: center;
  gap: 6px;
}

.logi-line {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.logi-company {
  color: #606266;
  font-size: 12px;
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

/* 操作栏：圆形图标按钮，统一 28px 高、垂直居中（与订单列表同一套样式） */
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

/* 手机号已展开（眼睛处于「隐藏」态）时用主色高亮，和普通操作区分 */
.op-bar .op-icon.phone-eye.active.el-button.is-text {
  color: #409eff;
  background: #ecf5ff;
}

.op-bar .op-icon.phone-eye.is-disabled.el-button.is-text {
  color: #c0c4cc;
}

/* 验货处理弹窗 */
.inspect-target {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f5f7fa;
  line-height: 1.5;
}

.inspect-target-text {
  font-size: 13px;
  color: #303133;
}

.field-tip {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
}

.inspect-tip {
  margin: 4px 0 0 100px;
  font-size: 12px;
  color: #e6a23c;
  line-height: 1.6;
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

.detail-img {
  width: 96px;
  height: 96px;
  border-radius: 8px;
  display: block;
  border: 1px solid #f0f2f5;
  cursor: zoom-in;
}

.sum-pay {
  color: #67c23a;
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
