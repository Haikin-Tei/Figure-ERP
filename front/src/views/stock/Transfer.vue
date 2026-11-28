<template>
  <div class="transfer-container">
    <!-- 1. 顶部统计 -->
    <el-row :gutter="16" class="stat-row">
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">转储单总数</div>
          <div class="stat-value">{{ summary.totalCount ?? 0 }}</div>
          <div class="stat-tip">含已作废的单据</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月转储单</div>
          <div class="stat-value">{{ summary.monthCount ?? 0 }}</div>
          <div class="stat-tip">本月已生效的转储笔数</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月转储件数</div>
          <div class="stat-value in">{{ summary.monthQuantity ?? 0 }}</div>
          <div class="stat-tip">明细数量合计</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月转储成本</div>
          <div class="stat-value amount">{{ money(summary.monthCost) }}</div>
          <div class="stat-tip">按源库位加权均价结转</div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 2. 筛选栏 -->
    <el-card shadow="never" class="filter-card">
      <div class="filter-bar">
        <el-input
          v-model="filterKeyword"
          placeholder="单号 / 经办人 / 手办名称"
          clearable
          style="width: 210px"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />

        <el-select v-model="filterFromWarehouseId" placeholder="源仓库" clearable filterable style="width: 150px" @change="handleSearch">
          <el-option
            v-for="w in warehouseOptions"
            :key="w.id"
            :label="`${w.warehouseName} (${w.warehouseCode})`"
            :value="w.id"
          />
        </el-select>

        <el-select v-model="filterToWarehouseId" placeholder="目标仓库" clearable filterable style="width: 150px" @change="handleSearch">
          <el-option
            v-for="w in warehouseOptions"
            :key="w.id"
            :label="`${w.warehouseName} (${w.warehouseCode})`"
            :value="w.id"
          />
        </el-select>

        <el-select v-model="filterStatus" placeholder="单据状态" clearable style="width: 112px" @change="handleSearch">
          <el-option v-for="s in statusOptions" :key="s.code" :label="s.label" :value="s.code" />
        </el-select>

        <el-date-picker
          v-model="filterDateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 225px"
          @change="handleSearch"
        />

        <el-button type="primary" @click="handleSearch">
          <el-icon><Search /></el-icon>
          查询
        </el-button>
        <el-button @click="handleReset">
          <el-icon><RefreshLeft /></el-icon>
          重置
        </el-button>

        <div class="flex-grow"></div>

        <el-button type="primary" :disabled="!canManage" @click="handleCreate">
          <el-icon><Sort /></el-icon>
          新建转储
        </el-button>
      </div>
    </el-card>

    <el-alert
      v-if="!canManage"
      type="info"
      show-icon
      :closable="false"
      style="margin-bottom: 12px"
      title="当前账号只能查看转储记录，新建 / 作废请联系管理员或主管"
    />

    <!-- 3. 列表 -->
    <BaseTable
      :data="list"
      :columns="columns"
      :loading="loading"
      :pagination="true"
      :total="total"
      :current-page="query.page"
      :page-size="query.size"
      @pagination-change="handlePaginationChange"
    >
      <template #transferNo="scope">
        <div class="no-cell">
          <span class="order-no">{{ scope.row.transferNo }}</span>
        </div>
        <div class="time-sub">{{ formatTime(scope.row.transferTime) }}</div>
      </template>

      <template #status="scope">
        <el-tag size="small" :type="scope.row.status === 'X' ? 'info' : 'success'">
          {{ scope.row.statusText || (scope.row.status === 'X' ? '已作废' : '已转储') }}
        </el-tag>
      </template>

      <template #productSummary="scope">
        <span class="product-summary">{{ scope.row.productSummary || '-' }}</span>
      </template>

      <template #totalQuantity="scope">
        <div class="amount-cell">
          <span class="qty">{{ scope.row.totalQuantity ?? 0 }}<span class="unit"> 件</span></span>
          <span class="amount-text">{{ money(scope.row.totalCost) }}</span>
        </div>
      </template>

      <!-- 源 → 目标：上下两行加箭头，比并排两列更省横向空间 -->
      <template #route="scope">
        <div class="route-cell">
          <div class="route-line">
            <span class="route-tag from">源</span>
            <span class="route-text">{{ scope.row.fromWarehouseName || '仓库已删除' }}</span>
            <span class="route-sub">{{ scope.row.fromShelfCode || '未指定货架' }}</span>
          </div>
          <div class="route-line">
            <span class="route-tag to">到</span>
            <span class="route-text">{{ scope.row.toWarehouseName || '仓库已删除' }}</span>
            <span class="route-sub">{{ scope.row.toShelfCode || '未指定货架' }}</span>
          </div>
        </div>
      </template>

      <template #operator="scope">
        <span class="ellipsis-text">{{ scope.row.operator || '-' }}</span>
      </template>

      <template #remark="scope">
        <el-tooltip :content="scope.row.remark || '—'" placement="top" :show-after="400">
          <span class="ellipsis-text">{{ scope.row.remark || '-' }}</span>
        </el-tooltip>
      </template>

      <template #action="scope">
        <el-button link type="primary" size="small" @click="handleDetail(scope.row)">详情</el-button>
        <el-button
          v-if="canManage && scope.row.status !== 'X'"
          link
          type="danger"
          size="small"
          @click="handleCancel(scope.row)"
        >
          作废
        </el-button>
      </template>
    </BaseTable>

    <!-- 4. 新建转储 -->
    <el-dialog
      v-model="formVisible"
      title="新建转储"
      width="1010px"
      top="6vh"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-alert
        type="info"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        title="转储保存即生效、两端库存同时变动，不能修改；填错了请作废（作废会把两端库存反向回滚）。"
      />

      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="源仓库" prop="fromWarehouseId">
              <el-select
                v-model="form.fromWarehouseId"
                placeholder="从哪个仓库搬出"
                filterable
                style="width: 100%"
                @change="handleFromWarehouseChange"
              >
                <el-option
                  v-for="w in warehouseOptions"
                  :key="w.id"
                  :label="`${w.warehouseName} (${w.warehouseCode})`"
                  :value="w.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="源货架">
              <el-select
                v-model="form.fromShelfId"
                placeholder="可不选，表示未指定货架那一层"
                clearable
                filterable
                :disabled="!form.fromWarehouseId"
                style="width: 100%"
                @change="refreshStockRows"
              >
                <el-option v-for="s in fromShelfOptions" :key="s.id" :label="s.shelfCode" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="目标仓库" prop="toWarehouseId">
              <el-select
                v-model="form.toWarehouseId"
                placeholder="搬到哪个仓库（如退货库）"
                filterable
                style="width: 100%"
                @change="handleToWarehouseChange"
              >
                <el-option
                  v-for="w in warehouseOptions"
                  :key="w.id"
                  :label="`${w.warehouseName} (${w.warehouseCode})${w.isReturn === 'Y' ? ' · 退货仓' : ''}`"
                  :value="w.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="目标货架">
              <el-select
                v-model="form.toShelfId"
                placeholder="可不选"
                clearable
                filterable
                :disabled="!form.toWarehouseId"
                style="width: 100%"
              >
                <el-option v-for="s in toShelfOptions" :key="s.id" :label="s.shelfCode" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="转储时间">
              <el-date-picker
                v-model="form.transferTime"
                type="datetime"
                placeholder="默认当前时间"
                value-format="YYYY-MM-DD HH:mm:ss"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="经办人">
              <el-input v-model="form.operator" placeholder="默认当前登录用户" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="转储原因">
              <el-input v-model="form.remark" placeholder="如「外箱破损，转退货库」" maxlength="500" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <!-- 手办明细：只能从源库位现有的货里挑 -->
      <div class="items-head">
        <span class="items-title">手办明细</span>
        <span class="items-tip">
          只能从源库位现有的库存里挑，数量不能超过可用件数；成本按源库位均价结转
        </span>
        <div class="flex-grow"></div>
        <el-button
          type="primary"
          plain
          size="small"
          style="min-width: 96px"
          :disabled="!form.fromWarehouseId"
          @click="addItem"
        >
          添加手办
        </el-button>
      </div>

      <el-table v-loading="stockRowsLoading" :data="form.items" border size="small" class="items-table">
        <el-table-column label="手办" min-width="250">
          <template #default="{ row }">
            <el-select
              v-model="row.productId"
              placeholder="从源库位现有库存中选择"
              filterable
              clearable
              :disabled="!form.fromWarehouseId"
              style="width: 100%"
              @change="(v: number) => handleProductChange(row, v)"
            >
              <el-option
                v-for="s in stockRows"
                :key="s.productId"
                :label="s.productCode ? `${s.productName}（${s.productCode}）` : s.productName"
                :value="s.productId"
              >
                <span class="option-name">{{ s.productName }}</span>
                <span class="option-extra">
                  <span v-if="s.productOffline" class="offline-tag">已下架</span>
                  可用 {{ s.quantity }} 件
                </span>
              </el-option>
            </el-select>
          </template>
        </el-table-column>

        <el-table-column label="可用" width="90" align="center">
          <template #default="{ row }">
            <span :class="row.available ? 'available' : 'muted'">{{ row.available ?? 0 }} 件</span>
          </template>
        </el-table-column>

        <el-table-column label="数量" width="120" align="center">
          <template #default="{ row }">
            <el-input-number
              v-model="row.quantity"
              :min="1"
              :max="Math.max(row.available || 1, 1)"
              size="small"
              controls-position="right"
            />
          </template>
        </el-table-column>

        <el-table-column label="成本单价" width="120" align="right">
          <template #default="{ row }">
            <span class="muted">{{ money(row.unitCost) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="小计" width="110" align="right">
          <template #default="{ row }">
            <span class="amount-text">{{ money(rowAmount(row)) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="备注" min-width="140">
          <template #default="{ row }">
            <el-input v-model="row.remark" placeholder="选填" maxlength="255" size="small" />
          </template>
        </el-table-column>

        <el-table-column label="操作" width="70" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" size="small" @click="removeItem($index)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="items-total">
        共 <b>{{ form.items.length }}</b> 款、<b>{{ formTotalQuantity }}</b> 件，成本合计
        <b class="amount-text">{{ money(formTotalAmount) }}</b>
      </div>

      <template #footer>
        <span class="dialog-footer">
          <el-button @click="formVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="handleSave">确认转储</el-button>
        </span>
      </template>
    </el-dialog>

    <!-- 5. 详情抽屉 -->
    <el-drawer v-model="detailVisible" title="转储单详情" size="760px">
      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-alert
            v-if="detail.status === 'X'"
            type="info"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            title="该转储单已作废，两端库存已回滚到转储前的状态"
          />

          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="转储单号">{{ detail.transferNo }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag size="small" :type="detail.status === 'X' ? 'info' : 'success'">
                {{ detail.statusText || (detail.status === 'X' ? '已作废' : '已转储') }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="源库位">
              {{ detail.fromWarehouseName || '仓库已删除' }} / {{ detail.fromShelfCode || '未指定货架' }}
            </el-descriptions-item>
            <el-descriptions-item label="目标库位">
              {{ detail.toWarehouseName || '仓库已删除' }} / {{ detail.toShelfCode || '未指定货架' }}
            </el-descriptions-item>
            <el-descriptions-item label="转储时间">{{ formatTime(detail.transferTime) }}</el-descriptions-item>
            <el-descriptions-item label="经办人">{{ detail.operator || '-' }}</el-descriptions-item>
            <el-descriptions-item label="转储原因" :span="2">{{ detail.remark || '-' }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ formatTime(detail.createTime) }}</el-descriptions-item>
            <el-descriptions-item label="更新时间">{{ formatTime(detail.updateTime) }}</el-descriptions-item>
          </el-descriptions>

          <div class="detail-title">手办明细</div>
          <el-table :data="detail.items || []" border size="small">
            <el-table-column label="手办" min-width="220">
              <template #default="{ row }">
                <div class="detail-product">{{ row.productName }}</div>
                <div v-if="row.productCode" class="muted">{{ row.productCode }}</div>
              </template>
            </el-table-column>
            <el-table-column label="数量" width="90" align="center" prop="quantity" />
            <el-table-column label="成本单价" width="120" align="right">
              <template #default="{ row }">{{ money(row.unitCost) }}</template>
            </el-table-column>
            <el-table-column label="小计" width="120" align="right">
              <template #default="{ row }">
                <span class="amount-text">{{ money(row.amount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="备注" min-width="130">
              <template #default="{ row }">{{ row.remark || '-' }}</template>
            </el-table-column>
          </el-table>

          <div class="items-total">
            共 <b>{{ detail.itemCount ?? 0 }}</b> 款、<b>{{ detail.totalQuantity ?? 0 }}</b> 件，成本合计
            <b class="amount-text">{{ money(detail.totalCost) }}</b>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { Search, RefreshLeft, Sort } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import BaseTable from '@/components/common/BaseTable.vue'
import type { Column } from '@/types/common'
import {
  cancelTransferApi,
  createTransferApi,
  getTransferApi,
  getTransferDictsApi,
  getTransferSummaryApi,
  pageTransfersApi,
  type TransferOrder,
  type TransferSaveParams,
  type TransferSummary
} from '@/api/transfer'
import type { DictOption } from '@/api/inbound'
import { getStockRowsApi, type StockRow } from '@/api/stock'
import { pageWarehousesApi, type Warehouse } from '@/api/warehouse'
import { pageShelvesApi, type Shelf } from '@/api/shelf'
import { useUserStore } from '@/stores/user'
import { canManageBusiness } from '@/utils/role'

const route = useRoute()
const userStore = useUserStore()

/** 管理员和主管可以新建 / 作废转储，普通员工只读 */
const canManage = computed(() => canManageBusiness(userStore.userInfo))

/* ---------------- 字典 ---------------- */
const statusOptions = ref<DictOption[]>([
  { code: 'C', label: '已转储' },
  { code: 'X', label: '已作废' }
])

async function fetchDicts() {
  try {
    const d = await getTransferDictsApi()
    if (d.statuses?.length) statusOptions.value = d.statuses
  } catch {
    // 用本地兜底字典，页面照常可用
  }
}

/* ---------------- 展示格式化 ---------------- */
const money = (value?: number | string | null) => {
  const num = Number(value ?? 0)
  return `¥${(Number.isFinite(num) ? num : 0).toFixed(2)}`
}

const formatTime = (value?: string | null) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

function nowText() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}:${pad(d.getSeconds())}`
}

/* ---------------- 下拉选项 ---------------- */
const warehouseOptions = ref<Warehouse[]>([])
const shelfOptionsAll = ref<Shelf[]>([])

const fromShelfOptions = computed(() =>
  shelfOptionsAll.value.filter((s) => !form.fromWarehouseId || s.warehouseId === form.fromWarehouseId)
)
const toShelfOptions = computed(() =>
  shelfOptionsAll.value.filter((s) => !form.toWarehouseId || s.warehouseId === form.toWarehouseId)
)

async function fetchOptions() {
  const [warehouses, shelves] = await Promise.all([
    pageWarehousesApi({ page: 1, size: 200 }).catch(() => null),
    pageShelvesApi({ page: 1, size: 500 }).catch(() => null)
  ])
  warehouseOptions.value = warehouses?.records ?? []
  shelfOptionsAll.value = shelves?.records ?? []
}

/* ---------------- 统计 ---------------- */
const summary = ref<TransferSummary>({
  totalCount: 0,
  monthCount: 0,
  monthQuantity: 0,
  monthCost: 0
})

async function fetchSummary() {
  try {
    summary.value = await getTransferSummaryApi()
  } catch {
    // 统计失败不影响列表展示
  }
}

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const list = ref<TransferOrder[]>([])
const total = ref(0)

const query = reactive({ page: 1, size: 10 })
const filterKeyword = ref('')
const filterFromWarehouseId = ref<number | undefined>(undefined)
const filterToWarehouseId = ref<number | undefined>(undefined)
const filterStatus = ref('')
const filterDateRange = ref<[string, string] | null>(null)

const columns = ref<Column[]>([
  { prop: 'transferNo', label: '转储单号 / 时间', minWidth: 185 },
  { prop: 'status', label: '状态', width: 88, align: 'center' },
  { prop: 'productSummary', label: '手办', minWidth: 165 },
  { prop: 'totalQuantity', label: '数量 / 成本', width: 130, align: 'right' },
  { prop: 'route', label: '源库位 → 目标库位', minWidth: 245 },
  { prop: 'operator', label: '经办人', width: 96 },
  { prop: 'remark', label: '转储原因', minWidth: 130 },
  { prop: 'action', label: '操作', width: 105, align: 'center', fixed: 'right' }
])

async function fetchList() {
  loading.value = true
  try {
    const [start, end] = filterDateRange.value ?? []
    const data = await pageTransfersApi({
      page: query.page,
      size: query.size,
      keyword: filterKeyword.value.trim() || undefined,
      fromWarehouseId: filterFromWarehouseId.value || undefined,
      toWarehouseId: filterToWarehouseId.value || undefined,
      status: filterStatus.value || undefined,
      startDate: start || undefined,
      endDate: end || undefined
    })
    list.value = data.records
    total.value = data.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const handleSearch = () => {
  query.page = 1
  fetchList()
}

const handleReset = () => {
  filterKeyword.value = ''
  filterFromWarehouseId.value = undefined
  filterToWarehouseId.value = undefined
  filterStatus.value = ''
  filterDateRange.value = null
  query.page = 1
  fetchList()
}

const handlePaginationChange = ({ page, limit }: { page: number; limit: number }) => {
  query.page = page
  query.size = limit
  fetchList()
}

/* ---------------- 新建转储 ---------------- */
interface ItemRow {
  productId?: number
  quantity: number
  unitCost: number | null
  remark: string
  /** 源库位可用件数，仅用于展示与前端限流 */
  available?: number
}

interface TransferForm {
  fromWarehouseId: number | undefined
  fromShelfId: number | null
  toWarehouseId: number | undefined
  toShelfId: number | null
  transferTime: string
  operator: string
  remark: string
  items: ItemRow[]
}

const formVisible = ref(false)
const formRef = ref<FormInstance>()
const saving = ref(false)

const form = reactive<TransferForm>({
  fromWarehouseId: undefined,
  fromShelfId: null,
  toWarehouseId: undefined,
  toShelfId: null,
  transferTime: '',
  operator: '',
  remark: '',
  items: []
})

const rules = reactive<FormRules>({
  fromWarehouseId: [{ required: true, message: '请选择源仓库', trigger: 'change' }],
  toWarehouseId: [{ required: true, message: '请选择目标仓库', trigger: 'change' }]
})

const stockRows = ref<StockRow[]>([])
const stockRowsLoading = ref(false)

/** 源仓库 / 货架一变就重拉可转储的库存：换了库位还留着上一处的货，提交时必然报库存不足 */
async function refreshStockRows() {
  if (!form.fromWarehouseId) {
    stockRows.value = []
    return
  }
  stockRowsLoading.value = true
  try {
    stockRows.value = await getStockRowsApi({
      warehouseId: form.fromWarehouseId,
      shelfId: form.fromShelfId || null
    })
  } catch {
    stockRows.value = []
  } finally {
    stockRowsLoading.value = false
  }

  const ids = new Set(stockRows.value.map((r) => r.productId))
  form.items.forEach((item) => {
    if (item.productId && !ids.has(item.productId)) {
      item.productId = undefined
      item.available = undefined
      item.unitCost = null
      item.quantity = 1
    } else if (item.productId) {
      const hit = stockRows.value.find((r) => r.productId === item.productId)
      item.available = hit?.quantity
      item.unitCost = hit?.avgCost ?? null
      if (item.available && item.quantity > item.available) item.quantity = item.available
    }
  })
}

const newItemRow = (): ItemRow => ({ productId: undefined, quantity: 1, unitCost: null, remark: '' })

function resetForm() {
  Object.assign(form, {
    fromWarehouseId: filterFromWarehouseId.value,
    fromShelfId: null,
    toWarehouseId: filterToWarehouseId.value,
    toShelfId: null,
    transferTime: nowText(),
    operator: userStore.displayName || '',
    remark: '',
    items: [newItemRow()]
  })
  stockRows.value = []
}

const handleCreate = () => {
  resetForm()
  formVisible.value = true
  if (form.fromWarehouseId) refreshStockRows()
}

function handleFromWarehouseChange() {
  if (form.fromShelfId && !fromShelfOptions.value.some((s) => s.id === form.fromShelfId)) {
    form.fromShelfId = null
  }
  refreshStockRows()
}

function handleToWarehouseChange() {
  if (form.toShelfId && !toShelfOptions.value.some((s) => s.id === form.toShelfId)) {
    form.toShelfId = null
  }
}

function addItem() {
  form.items.push(newItemRow())
}

function removeItem(index: number) {
  form.items.splice(index, 1)
}

/** 选品后带出可用量与成本单价，数量上限也就有了 */
function handleProductChange(row: ItemRow, value: number) {
  if (!value) {
    row.productId = undefined
    row.available = undefined
    row.unitCost = null
    return
  }
  const hit = stockRows.value.find((r) => r.productId === value)
  row.available = hit?.quantity ?? 0
  row.unitCost = hit?.avgCost ?? null
  if (row.quantity > row.available) row.quantity = Math.max(row.available, 1)
}

const rowAmount = (row: ItemRow) => (row.unitCost ?? 0) * (row.quantity || 0)
const formTotalQuantity = computed(() => form.items.reduce((sum, i) => sum + (i.quantity || 0), 0))
const formTotalAmount = computed(() => form.items.reduce((sum, i) => sum + rowAmount(i), 0))

function validateForm(): boolean {
  if (!form.fromWarehouseId || !form.toWarehouseId) {
    ElMessage.warning('请选择源仓库和目标仓库')
    return false
  }
  if (form.fromWarehouseId === form.toWarehouseId && (form.fromShelfId || null) === (form.toShelfId || null)) {
    ElMessage.warning('源库位和目标库位是同一处，不需要转储')
    return false
  }
  if (form.items.length === 0) {
    ElMessage.warning('请至少添加一条手办明细')
    return false
  }
  const seen = new Set<number>()
  for (let i = 0; i < form.items.length; i++) {
    const row = form.items[i] as ItemRow
    if (!row.productId) {
      ElMessage.warning(`第 ${i + 1} 行：请选择手办`)
      return false
    }
    if (!row.quantity || row.quantity < 1) {
      ElMessage.warning(`第 ${i + 1} 行：转储数量必须大于 0`)
      return false
    }
    if (row.available !== undefined && row.quantity > row.available) {
      ElMessage.warning(`第 ${i + 1} 行：源库位只有 ${row.available} 件，不够转储 ${row.quantity} 件`)
      return false
    }
    if (seen.has(row.productId)) {
      ElMessage.warning(`第 ${i + 1} 行：同一款手办不能重复添加`)
      return false
    }
    seen.add(row.productId)
  }
  return true
}

const handleSave = async () => {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  if (!validateForm()) return

  const payload: TransferSaveParams = {
    fromWarehouseId: form.fromWarehouseId as number,
    fromShelfId: form.fromShelfId || null,
    toWarehouseId: form.toWarehouseId as number,
    toShelfId: form.toShelfId || null,
    // 日期选择器给的是「2026-11-10 10:30:00」，后端按 ISO-8601 解析，提交前把空格换成 T
    transferTime: form.transferTime ? form.transferTime.replace(' ', 'T') : undefined,
    operator: form.operator.trim() || undefined,
    remark: form.remark.trim() || undefined,
    items: form.items.map((i) => ({
      productId: i.productId as number,
      quantity: i.quantity,
      remark: i.remark.trim() || undefined
    }))
  }

  saving.value = true
  try {
    await createTransferApi(payload)
    ElMessage.success('转储成功，两端库存已更新')
    formVisible.value = false
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示（如源库位库存不足、源与目标相同）
  } finally {
    saving.value = false
  }
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<TransferOrder | null>(null)

async function handleDetail(row: TransferOrder) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getTransferApi(row.id)
  } catch {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 作废 ---------------- */
const handleCancel = async (row: TransferOrder) => {
  try {
    await ElMessageBox.confirm(
      `确定作废转储单「${row.transferNo}」吗？作废后货源会从「${row.toWarehouseName || '目标仓库'}」退回「${
        row.fromWarehouseName || '源仓库'
      }」，出入库记录里对应的两条台账也会一并作废。`,
      '作废确认',
      { type: 'warning', confirmButtonText: '作废', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await cancelTransferApi(row.id)
    ElMessage.success('已作废，库存已回滚')
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示
  }
}

onMounted(async () => {
  // 从出入库记录页点「查看来源转储单」跳过来时，带着单号做初始筛选
  const kw = route.query.keyword
  if (typeof kw === 'string' && kw) filterKeyword.value = kw
  await Promise.all([fetchOptions(), fetchDicts()])
  await Promise.all([fetchList(), fetchSummary()])
})
</script>

<style scoped>
.transfer-container {
  padding: 16px;
  background-color: #f5f7fa;
  min-height: 100%;
}

.stat-row {
  margin-bottom: 16px;
}

.stat-card {
  border-radius: 6px;
}

.stat-label {
  color: #909399;
  font-size: 13px;
}

.stat-value {
  margin-top: 6px;
  font-size: 26px;
  font-weight: 600;
  color: #303133;
  line-height: 1.2;
}

.stat-value.in {
  color: #67c23a;
}

.stat-value.amount {
  font-size: 22px;
  color: #f56c6c;
}

.stat-tip {
  margin-top: 4px;
  color: #b1b3b8;
  font-size: 12px;
}

.filter-card {
  margin-bottom: 12px;
  border-radius: 6px;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.flex-grow {
  flex: 1;
  min-width: 0;
}

.no-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.order-no {
  font-weight: 600;
  color: #303133;
}

.time-sub {
  margin-top: 2px;
  color: #909399;
  font-size: 12px;
  line-height: 1.4;
}

.product-summary {
  color: #606266;
}

.qty {
  font-weight: 600;
  color: #303133;
}

.unit {
  color: #909399;
  font-size: 12px;
  font-weight: 400;
}

.amount-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.5;
}

.amount-text {
  color: #f56c6c;
  font-weight: 600;
}

.ellipsis-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

/* 源 → 目标：两行小卡片，一眼看清货从哪搬到哪 */
.route-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.5;
}

.route-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.route-tag {
  flex: none;
  padding: 0 4px;
  border-radius: 2px;
  font-size: 11px;
  line-height: 16px;
}

.route-tag.from {
  color: #e6a23c;
  background: #fdf6ec;
}

.route-tag.to {
  color: #67c23a;
  background: #f0f9eb;
}

.route-text {
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.route-sub {
  flex: none;
  color: #909399;
  font-size: 12px;
}

.items-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 4px 0 10px;
}

.items-title {
  flex: none;
  font-weight: 600;
  color: #303133;
}

.items-tip {
  color: #909399;
  font-size: 12px;
}

.items-table {
  width: 100%;
}

.items-total {
  margin-top: 10px;
  text-align: right;
  color: #606266;
  font-size: 13px;
}

.detail-title {
  margin: 18px 0 10px;
  font-weight: 600;
  color: #303133;
}

.detail-product {
  color: #303133;
}

.available {
  font-weight: 600;
  color: #67c23a;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.option-name {
  color: #303133;
}

.option-extra {
  float: right;
  margin-left: 12px;
  color: #909399;
  font-size: 12px;
}

.offline-tag {
  margin-right: 6px;
  color: #e6a23c;
}
</style>
