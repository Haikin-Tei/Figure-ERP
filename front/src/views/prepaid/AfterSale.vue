<!-- 储值卡充值 → 储值卡售后（消费登记 / 退货回退 / 退卡结算 / 流水） -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Wallet /></el-icon>
          储值卡售后
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button :icon="Back" @click="goOrders">购买记录</el-button>
        </div>
      </div>
      <p class="page-desc">
        处理储值卡的消费登记、退货回退与退卡结算：未消费（或消费已全部退货回退）全额退实付；
        已消费按「实付 ÷ 到账」的折扣比例退还剩余余额（如充 200 送 50，剩余 50 × 8 折 = 退 40）；
        用卡消费的订单发生退货时，先把消费金额回退到卡内再按净消费重算。已过期 / 已作废 / 已退卡不可退卡。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row kpi-five">
        <div class="kpi">
          <div class="kpi-label">售后卡总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">未作废（含已过期 / 已退卡）</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">未消费待退</div>
          <div class="kpi-value tone-green">{{ summary.unusedPending }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">全额退实付金额</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已消费待退</div>
          <div class="kpi-value tone-orange">{{ summary.usedPending }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">按折扣比例退剩余余额</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已退卡</div>
          <div class="kpi-value tone-blue">{{ summary.refundedCount }}<span class="kpi-unit">张</span></div>
          <div class="kpi-sub">退卡后不可恢复</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">累计退卡金额</div>
          <div class="kpi-value tone-amber">¥{{ money(summary.refundedAmount) }}</div>
          <div class="kpi-sub">已结算退款合计</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="卡号 / 订单号 / 客户 / 电话 / 模板名称"
          clearable
          style="width: 250px"
          :prefix-icon="Search"
          class="aftersale-keyword-input"
          @keyup.enter="handleSearch"
        />
        <el-select
          v-model="query.status"
          placeholder="卡状态"
          clearable
          style="width: 128px"
          class="aftersale-status-filter"
          @change="handleSearch"
        >
          <el-option label="生效中" value="A" />
          <el-option label="已过期" value="E" />
          <el-option label="长期有效" value="L" />
          <el-option label="已退卡" value="R" />
        </el-select>
        <el-select
          v-model="query.consumeState"
          placeholder="消费情况"
          clearable
          style="width: 156px"
          class="aftersale-consume-filter"
          @change="handleSearch"
        >
          <el-option label="未消费（净消费 = 0）" value="UNUSED" />
          <el-option label="已消费（净消费 &gt; 0）" value="USED" />
        </el-select>
        <el-select v-model="query.sortBy" style="width: 176px" class="aftersale-sort-select" @change="handleSearch">
          <el-option label="购买时间倒序" value="buyTimeDesc" />
          <el-option label="购买时间正序" value="buyTimeAsc" />
          <el-option label="已消费金额从高到低" value="consumedDesc" />
        </el-select>
        <el-button type="primary" :icon="Search" class="aftersale-search-btn" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" class="aftersale-reset-btn" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="aftersale-table">
        <el-table-column label="卡号 / 订单号" min-width="196">
          <template #default="{ row }">
            <div class="no-cell">
              <span class="card-no mono">{{ row.cardNo }}</span>
              <span class="muted small mono">{{ row.orderNo }}</span>
              <span class="muted small">购买 {{ dateTimeOf(row.buyTime) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="客户" min-width="132">
          <template #default="{ row }">
            <div class="cell-col">
              <span class="cust-name">{{ row.customerName }}</span>
              <span class="muted">{{ row.customerPhone || '—' }}</span>
              <span v-if="row.customerId" class="muted small">已关联大客户档案</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="储值卡模板" min-width="146">
          <template #default="{ row }">
            <div class="cell-col">
              <span class="tpl-name">{{ row.templateName }}</span>
              <span class="muted small">{{ row.longTerm ? '长期有效' : `${row.validityText} · 到期 ${dateTimeOf(row.expireTime).slice(0, 10)}` }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="充值（元）" width="138">
          <template #default="{ row }">
            <div class="cell-col">
              <span class="muted small">实付 ¥{{ money(row.payAmount) }}</span>
              <span class="muted small">赠送 +¥{{ money(row.bonusAmount) }}</span>
              <span class="muted small">到账 ¥{{ money(row.totalAmount) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="消费与余额" min-width="170">
          <template #default="{ row }">
            <div class="cell-col">
              <span class="muted small">已消费 ¥{{ money(row.consumedAmount) }}</span>
              <span v-if="Number(row.returnedAmount) > 0" class="muted small return-line">退货回退 +¥{{ money(row.returnedAmount) }}</span>
              <span class="balance-line">余额 <b class="balance-amount">¥{{ money(row.balanceAmount) }}</b></span>
              <span class="muted small">{{ row.discountText }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="可退金额" width="158">
          <template #default="{ row }">
            <div v-if="row.displayStatus === 'R'" class="cell-col refund-cell">
              <span class="refund-amount refunded">已退 ¥{{ money(row.refundAmount) }}</span>
              <el-tag v-if="row.refundTypeText" type="info" size="small" effect="plain">{{ row.refundTypeText }}</el-tag>
            </div>
            <div v-else class="cell-col refund-cell">
              <span class="refund-amount">¥{{ money(row.refundableAmount) }}</span>
              <el-tag
                size="small"
                effect="plain"
                :type="row.refundMode === 'FULL' ? 'success' : 'warning'"
                class="refund-mode-tag"
              >
                {{ row.refundMode === 'FULL' ? '全额退' : '按比例退' }}
              </el-tag>
              <el-tooltip v-if="row.refundBlockReason" :content="row.refundBlockReason" placement="top" :show-after="200">
                <span class="muted small block-reason">{{ row.refundBlockReason }}</span>
              </el-tooltip>
              <span v-else class="muted small">× {{ row.discountText }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="114" align="center">
          <template #default="{ row }">
            <div class="status-cell">
              <el-tag :type="statusTagType(row.displayStatus)" size="small" effect="light">
                {{ row.statusText }}
              </el-tag>
              <span class="muted small">{{ statusSubText(row) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="164" align="center" fixed="right">
          <template #default="{ row }">
            <div class="op-bar">
              <el-tooltip v-if="row.canConsume" content="登记消费" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="primary" aria-label="登记消费" @click="openConsume(row)">
                  <el-icon><ShoppingCart /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canRollback" content="退货回退" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="warning" aria-label="退货回退" @click="openRollback(row)">
                  <el-icon><RefreshLeft /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip
                v-if="row.displayStatus !== 'R'"
                :content="row.canRefund ? '办理退卡' : (row.refundBlockReason || '当前不可退卡')"
                placement="top"
                :show-after="200"
              >
                <span class="op-wrap">
                  <el-button
                    class="op-icon refund-btn"
                    circle
                    text
                    type="danger"
                    aria-label="办理退卡"
                    :disabled="!row.canRefund"
                    @click="openRefund(row)"
                  >
                    <el-icon><Wallet /></el-icon>
                  </el-button>
                </span>
              </el-tooltip>
              <el-tooltip content="消费 / 退货 / 退卡流水" placement="top" :show-after="200">
                <el-button class="op-icon" circle text aria-label="查看流水" @click="openFlows(row)">
                  <el-icon><Tickets /></el-icon>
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

    <!-- 登记消费弹窗 -->
    <el-dialog v-model="consumeVisible" title="登记消费" width="500px" destroy-on-close class="consume-dialog">
      <div v-if="consumeTarget" class="dlg-summary">
        <span class="mono">{{ consumeTarget.cardNo }}</span>
        <span>{{ consumeTarget.customerName }}</span>
        <span class="dlg-balance">当前余额 <b>¥{{ money(consumeTarget.balanceAmount) }}</b></span>
      </div>
      <el-form ref="consumeFormRef" :model="consumeForm" :rules="consumeRules" label-width="96px">
        <el-form-item label="消费金额" prop="amount">
          <el-input-number
            v-model="consumeForm.amount"
            :min="0"
            :precision="2"
            :step="10"
            :controls="false"
            placeholder="按面额从余额扣减"
            class="consume-amount-input"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="消费时间" prop="flowTime">
          <el-date-picker
            v-model="consumeForm.flowTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="YYYY-MM-DD HH:mm:ss"
            placeholder="默认当前时间"
            class="consume-time-picker"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="consumeForm.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="选填，如：到店消费购买手办"
            class="consume-remark-input"
          />
        </el-form-item>
      </el-form>
      <div class="dlg-tip">消费按到账面额扣减（含赠送部分），金额不能超过当前余额；消费后不可修改流水。</div>
      <template #footer>
        <el-button @click="consumeVisible = false">取消</el-button>
        <el-button type="primary" class="consume-save-btn" :loading="consumeSaving" @click="submitConsume">保存</el-button>
      </template>
    </el-dialog>

    <!-- 退货回退弹窗 -->
    <el-dialog v-model="rollbackVisible" title="登记退货回退" width="500px" destroy-on-close class="rollback-dialog">
      <div v-if="rollbackTarget" class="dlg-summary">
        <span class="mono">{{ rollbackTarget.cardNo }}</span>
        <span>{{ rollbackTarget.customerName }}</span>
        <span class="dlg-balance">可回退 <b>¥{{ money(netConsumedOf(rollbackTarget)) }}</b></span>
      </div>
      <el-form ref="rollbackFormRef" :model="rollbackForm" :rules="rollbackRules" label-width="104px">
        <el-form-item label="回退金额" prop="amount">
          <el-input-number
            v-model="rollbackForm.amount"
            :min="0"
            :precision="2"
            :step="10"
            :controls="false"
            placeholder="退货把消费金额退回卡内"
            class="rollback-amount-input"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="退货时间" prop="flowTime">
          <el-date-picker
            v-model="rollbackForm.flowTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="YYYY-MM-DD HH:mm:ss"
            placeholder="默认当前时间"
            class="rollback-time-picker"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="rollbackForm.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="选填，如：商品退货，金额退回卡内"
            class="rollback-remark-input"
          />
        </el-form-item>
      </el-form>
      <div class="dlg-tip">
        退款金额回补到卡内余额（不超过已消费未回退金额）；回退后按净消费重算可退金额，若全部回退则回到全额退。
      </div>
      <template #footer>
        <el-button @click="rollbackVisible = false">取消</el-button>
        <el-button type="primary" class="rollback-save-btn" :loading="rollbackSaving" @click="submitRollback">保存</el-button>
      </template>
    </el-dialog>

    <!-- 办理退卡弹窗 -->
    <el-dialog v-model="refundVisible" title="办理退卡" width="620px" destroy-on-close class="refund-dialog">
      <div v-loading="refundLoading" class="refund-body">
        <template v-if="refundPreview">
          <div class="refund-card-head">
            <span class="mono card-no">{{ refundPreview.cardNo }}</span>
            <span>{{ refundPreview.customerName }}</span>
            <el-tag :type="statusTagType(refundPreview.displayStatus)" size="small" effect="light">
              {{ refundPreview.statusText }}
            </el-tag>
          </div>

          <el-descriptions :column="2" border size="small" class="refund-desc">
            <el-descriptions-item label="实付金额">¥{{ money(refundPreview.payAmount) }}</el-descriptions-item>
            <el-descriptions-item label="赠送金额">¥{{ money(refundPreview.bonusAmount) }}</el-descriptions-item>
            <el-descriptions-item label="到账金额">¥{{ money(refundPreview.totalAmount) }}</el-descriptions-item>
            <el-descriptions-item label="折扣">{{ refundPreview.discountText }}</el-descriptions-item>
            <el-descriptions-item label="已消费金额">¥{{ money(refundPreview.consumedAmount) }}</el-descriptions-item>
            <el-descriptions-item label="退货回退">+¥{{ money(refundPreview.returnedAmount) }}</el-descriptions-item>
            <el-descriptions-item label="净消费金额">¥{{ money(refundPreview.netConsumedAmount) }}</el-descriptions-item>
            <el-descriptions-item label="剩余余额">
              <b class="balance-amount">¥{{ money(refundPreview.balanceAmount) }}</b>
            </el-descriptions-item>
            <el-descriptions-item label="退卡方式" :span="2">
              <el-tag
                size="small"
                effect="plain"
                :type="refundPreview.refundMode === 'FULL' ? 'success' : 'warning'"
              >
                {{ refundPreview.refundModeText }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="计算过程" :span="2">
              <span class="refund-rule-text">{{ refundPreview.refundRuleText }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="应退金额" :span="2">
              <span class="refund-preview-amount">¥{{ money(refundPreview.refundableAmount) }}</span>
            </el-descriptions-item>
          </el-descriptions>

          <el-alert
            v-if="!refundPreview.canRefund"
            type="error"
            :closable="false"
            show-icon
            class="refund-block-alert"
            :title="refundPreview.blockReason || '当前不可退卡'"
          />

          <template v-else>
            <div class="refund-reason-label">退卡原因（选填）</div>
            <el-input
              v-model="refundReason"
              type="textarea"
              :rows="2"
              maxlength="255"
              show-word-limit
              placeholder="如：客户不再购买"
              class="refund-reason-input"
            />
            <div class="refund-note">
              确认后按上方应退金额退款，卡状态变为「已退卡」并记一条退卡流水；退卡后不可撤销。
            </div>
          </template>
        </template>
      </div>
      <template #footer>
        <el-button @click="refundVisible = false">取消</el-button>
        <el-button
          type="danger"
          class="refund-confirm-btn"
          :disabled="!refundPreview?.canRefund"
          :loading="refunding"
          @click="submitRefund"
        >
          确认退卡
        </el-button>
      </template>
    </el-dialog>

    <!-- 流水抽屉 -->
    <el-drawer v-model="flowVisible" size="560px" destroy-on-close>
      <template #header>
        <div class="drawer-head">
          <span class="drawer-title">储值卡流水</span>
          <span v-if="flowCard" class="mono detail-no">{{ flowCard.cardNo }}</span>
        </div>
      </template>
      <div v-loading="flowLoading" class="flow-body">
        <div v-if="flowCard" class="flow-summary">
          <div><span>客户</span><b>{{ flowCard.customerName }}</b></div>
          <div><span>剩余余额</span><b class="balance-amount">¥{{ money(flowCard.balanceAmount) }}</b></div>
          <div><span>已消费</span><b>¥{{ money(flowCard.consumedAmount) }}</b></div>
          <div><span>退货回退</span><b>¥{{ money(flowCard.returnedAmount) }}</b></div>
        </div>
        <el-table :data="flows" class="flow-table" size="small" border empty-text="暂无流水记录">
          <el-table-column label="时间" width="132">
            <template #default="{ row }">
              <span class="mono small">{{ dateTimeOf(row.flowTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="96">
            <template #default="{ row }">
              <el-tag size="small" effect="plain" :type="flowTagType(row.type)">{{ row.typeText }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="金额" width="100" align="right">
            <template #default="{ row }">
              <span class="flow-amount" :class="flowAmountClass(row.type)">
                {{ flowAmountPrefix(row.type) }}¥{{ money(row.amount) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="备注" min-width="110">
            <template #default="{ row }">{{ row.remark || '—' }}</template>
          </el-table-column>
          <el-table-column label="经办人" width="82" prop="operator" />
        </el-table>
        <div v-if="flowCard" class="flow-tip">
          <div class="flow-tip-title">流水口径</div>
          <div>
            消费扣款按面额减少余额（含赠送部分）；退货回退把消费金额回补到卡内；
            退卡结算按「未消费全额退实付 / 已消费按折扣比例退剩余余额」一次结清并标记为已退卡。
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  Back,
  Refresh,
  RefreshLeft,
  Search,
  ShoppingCart,
  Tickets,
  Wallet
} from '@element-plus/icons-vue'
import {
  consumePrepaidCardApi,
  getPrepaidAfterSaleSummaryApi,
  getPrepaidCardFlowsApi,
  getPrepaidRefundPreviewApi,
  pagePrepaidAfterSaleApi,
  refundPrepaidCardApi,
  rollbackPrepaidCardApi,
  type PrepaidAfterSaleQueryParams,
  type PrepaidAfterSaleSummary,
  type PrepaidCardFlow,
  type PrepaidOrder,
  type PrepaidRefundPreview
} from '@/api/prepaid'

const router = useRouter()

/* ==================== 展示辅助 ==================== */

const STATUS_TAG: Record<string, 'primary' | 'success' | 'info' | 'warning' | 'danger'> = {
  A: 'success',
  E: 'warning',
  L: 'primary',
  R: 'info'
}

function statusTagType(displayStatus: string) {
  return STATUS_TAG[displayStatus] || 'info'
}

/** 状态下方小字：剩余 / 已过期天数、长期有效、退卡日期 */
function statusSubText(row: PrepaidOrder): string {
  if (row.displayStatus === 'R') {
    return row.refundTime ? `退卡 ${dateTimeOf(row.refundTime).slice(0, 10)}` : '已退卡'
  }
  if (row.longTerm) return '无到期日'
  const days = Number(row.daysLeft || 0)
  if (row.displayStatus === 'E') return `已过期 ${Math.abs(days)} 天`
  return `剩余 ${days} 天`
}

function flowTagType(type: string): 'success' | 'warning' | 'info' | 'danger' {
  if (type === 'C') return 'danger'
  if (type === 'T') return 'success'
  return 'info'
}

function flowAmountPrefix(type: string): string {
  if (type === 'C') return '-'
  if (type === 'T') return '+'
  return ''
}

function flowAmountClass(type: string): string {
  if (type === 'C') return 'out'
  if (type === 'T') return 'in'
  return 'settle'
}

function netConsumedOf(row: PrepaidOrder): number {
  return Math.max(Number(row.consumedAmount || 0) - Number(row.returnedAmount || 0), 0)
}

function money(value?: number | null): string {
  const n = typeof value === 'number' ? value : Number(value) || 0
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function dateTimeOf(value?: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}

function pad(n: number): string {
  return String(n).padStart(2, '0')
}

function nowStr(): string {
  const d = new Date()
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

function goOrders() {
  router.push('/prepaid/order/list')
}

/* ==================== 统计 / 列表 ==================== */

const summary = ref<PrepaidAfterSaleSummary>({
  total: 0,
  unusedPending: 0,
  usedPending: 0,
  refundedCount: 0,
  refundedAmount: 0
})

const loading = ref(false)
const list = ref<PrepaidOrder[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: undefined as string | undefined,
  consumeState: undefined as string | undefined,
  sortBy: 'buyTimeDesc'
})

async function fetchSummary() {
  try {
    summary.value = await getPrepaidAfterSaleSummaryApi()
  } catch {
    /* 统计失败不影响列表 */
  }
}

async function fetchList() {
  loading.value = true
  try {
    const params: PrepaidAfterSaleQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
      status: query.status || undefined,
      consumeState: query.consumeState || undefined,
      sortBy: query.sortBy
    }
    const data = await pagePrepaidAfterSaleApi(params)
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
  query.consumeState = undefined
  query.sortBy = 'buyTimeDesc'
  query.page = 1
  void fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  void fetchList()
}

/* ==================== 登记消费 ==================== */

const consumeVisible = ref(false)
const consumeSaving = ref(false)
const consumeTarget = ref<PrepaidOrder | null>(null)
const consumeFormRef = ref<FormInstance>()
const consumeForm = reactive({
  amount: undefined as number | undefined,
  flowTime: '',
  remark: ''
})

const consumeRules: FormRules = {
  amount: [
    {
      validator: (_rule, value, callback) => {
        if (value === undefined || value === null || value === ('' as unknown)) {
          callback(new Error('请填写消费金额'))
          return
        }
        const n = Number(value)
        if (!(n > 0)) {
          callback(new Error('消费金额必须大于 0'))
          return
        }
        if (consumeTarget.value && n > Number(consumeTarget.value.balanceAmount || 0)) {
          callback(new Error(`消费金额不能超过当前余额 ¥${money(consumeTarget.value.balanceAmount)}`))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ]
}

async function openConsume(row: PrepaidOrder) {
  consumeTarget.value = row
  consumeForm.amount = undefined
  consumeForm.flowTime = nowStr()
  consumeForm.remark = ''
  consumeVisible.value = true
  await nextTick()
  consumeFormRef.value?.clearValidate()
}

async function submitConsume() {
  const target = consumeTarget.value
  if (!target) return
  const ok = await consumeFormRef.value?.validate().catch(() => false)
  if (!ok) return
  consumeSaving.value = true
  try {
    await consumePrepaidCardApi(target.id, {
      amount: Number(consumeForm.amount),
      flowTime: consumeForm.flowTime || undefined,
      remark: consumeForm.remark.trim() || undefined
    })
    ElMessage.success('消费已登记')
    consumeVisible.value = false
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  } finally {
    consumeSaving.value = false
  }
}

/* ==================== 退货回退 ==================== */

const rollbackVisible = ref(false)
const rollbackSaving = ref(false)
const rollbackTarget = ref<PrepaidOrder | null>(null)
const rollbackFormRef = ref<FormInstance>()
const rollbackForm = reactive({
  amount: undefined as number | undefined,
  flowTime: '',
  remark: ''
})

const rollbackRules: FormRules = {
  amount: [
    {
      validator: (_rule, value, callback) => {
        if (value === undefined || value === null || value === ('' as unknown)) {
          callback(new Error('请填写回退金额'))
          return
        }
        const n = Number(value)
        if (!(n > 0)) {
          callback(new Error('回退金额必须大于 0'))
          return
        }
        const net = rollbackTarget.value ? netConsumedOf(rollbackTarget.value) : 0
        if (n > net) {
          callback(new Error(`回退金额不能超过已消费未回退金额 ¥${money(net)}`))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ]
}

async function openRollback(row: PrepaidOrder) {
  rollbackTarget.value = row
  rollbackForm.amount = undefined
  rollbackForm.flowTime = nowStr()
  rollbackForm.remark = ''
  rollbackVisible.value = true
  await nextTick()
  rollbackFormRef.value?.clearValidate()
}

async function submitRollback() {
  const target = rollbackTarget.value
  if (!target) return
  const ok = await rollbackFormRef.value?.validate().catch(() => false)
  if (!ok) return
  rollbackSaving.value = true
  try {
    await rollbackPrepaidCardApi(target.id, {
      amount: Number(rollbackForm.amount),
      flowTime: rollbackForm.flowTime || undefined,
      remark: rollbackForm.remark.trim() || undefined
    })
    ElMessage.success('退货回退已登记')
    rollbackVisible.value = false
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  } finally {
    rollbackSaving.value = false
  }
}

/* ==================== 办理退卡 ==================== */

const refundVisible = ref(false)
const refundLoading = ref(false)
const refunding = ref(false)
const refundReason = ref('')
const refundPreview = ref<PrepaidRefundPreview | null>(null)

async function openRefund(row: PrepaidOrder) {
  refundPreview.value = null
  refundReason.value = ''
  refundVisible.value = true
  refundLoading.value = true
  try {
    refundPreview.value = await getPrepaidRefundPreviewApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    refundLoading.value = false
  }
}

async function submitRefund() {
  const preview = refundPreview.value
  if (!preview || !preview.canRefund) return
  refunding.value = true
  try {
    await refundPrepaidCardApi(preview.cardId, refundReason.value.trim() || undefined)
    ElMessage.success(`退卡成功，退款 ¥${money(preview.refundableAmount)}`)
    refundVisible.value = false
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  } finally {
    refunding.value = false
  }
}

/* ==================== 流水抽屉 ==================== */

const flowVisible = ref(false)
const flowLoading = ref(false)
const flowCard = ref<PrepaidOrder | null>(null)
const flows = ref<PrepaidCardFlow[]>([])

async function openFlows(row: PrepaidOrder) {
  flowCard.value = row
  flows.value = []
  flowVisible.value = true
  flowLoading.value = true
  try {
    flows.value = await getPrepaidCardFlowsApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    flowLoading.value = false
  }
}

onMounted(async () => {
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

.aftersale-table {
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

.balance-line {
  color: #606266;
  font-size: 12px;
}

.balance-amount {
  color: #e6a23c;
  font-size: 14px;
}

.return-line {
  color: #67c23a;
}

.refund-cell {
  align-items: flex-start;
}

.refund-amount {
  font-weight: 700;
  font-size: 15px;
  color: #f56c6c;
  font-variant-numeric: tabular-nums;
}

.refund-amount.refunded {
  color: #909399;
}

.block-reason {
  max-width: 140px;
  white-space: normal;
  line-height: 1.35;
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

/* 操作栏（与订单 / 回收列表同一套样式） */
.op-bar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  height: 28px;
  line-height: 1;
  vertical-align: middle;
}

.op-wrap {
  display: inline-flex;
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

.op-bar .op-icon.el-button.is-text.el-button--warning {
  color: #e6a23c;
}

.op-bar .op-icon.el-button.is-text.el-button--danger {
  color: #f56c6c;
}

.op-bar .op-icon.el-button.is-text.is-disabled {
  color: #c0c4cc;
}

/* 弹窗 */
.dlg-summary {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  padding: 10px 12px;
  margin-bottom: 14px;
  background: #fafcff;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  font-size: 13px;
  color: #303133;
}

.dlg-balance {
  margin-left: auto;
  color: #606266;
  font-size: 12px;
}

.dlg-balance b {
  color: #e6a23c;
  font-size: 15px;
}

.dlg-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}

.refund-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  font-size: 13px;
  color: #303133;
}

.refund-desc {
  width: 100%;
}

.refund-rule-text {
  color: #606266;
  line-height: 1.6;
}

.refund-preview-amount {
  font-size: 22px;
  font-weight: 700;
  color: #f56c6c;
  font-variant-numeric: tabular-nums;
}

.refund-block-alert {
  margin-top: 12px;
}

.refund-reason-label {
  margin: 14px 0 6px;
  font-size: 13px;
  color: #606266;
}

.refund-note {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}

/* 流水抽屉 */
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

.flow-body {
  min-height: 200px;
}

.flow-summary {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px 16px;
  padding: 12px;
  margin-bottom: 12px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
  font-size: 12px;
  color: #909399;
}

.flow-summary div {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}

.flow-summary b {
  color: #303133;
  font-size: 13px;
}

.flow-amount {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.flow-amount.out {
  color: #f56c6c;
}

.flow-amount.in {
  color: #67c23a;
}

.flow-amount.settle {
  color: #409eff;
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

.small {
  font-size: 11px;
}
</style>
