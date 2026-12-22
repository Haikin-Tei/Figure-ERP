<!-- 目录维护 → 大客户目录维护 -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><User /></el-icon>
          大客户目录维护
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canMaintain" type="primary" :icon="Plus" @click="openCreate">新增大客户</el-button>
        </div>
      </div>
      <p class="page-desc">
        长期维护的客户档案：姓名、手机号、生日、常用地址。列表里手机号默认打码、生日只显示月日与年代（如 90后 / 95后），
        需要查看完整资料时点操作栏「查看」；生日列会提示「还有几天」，方便提前备礼或发祝福；
        点「购买记录」能看到这位客户以前买过什么。
        不做删除，客户不买了就「停止维护」——档案与历史订单都保留。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">客户总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">位</span></div>
          <div class="kpi-sub">含已停止维护 {{ summary.stopped }} 位</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">维护中</div>
          <div class="kpi-value tone-blue">{{ summary.maintaining }}<span class="kpi-unit">位</span></div>
          <div class="kpi-sub">仍在服务名单内</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">本月生日</div>
          <div class="kpi-value tone-orange">{{ summary.birthdayThisMonth }}<span class="kpi-unit">位</span></div>
          <div class="kpi-sub">该备礼 / 发祝福了</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">有成交客户</div>
          <div class="kpi-value tone-green">{{ summary.withOrders }}<span class="kpi-unit">位</span></div>
          <div class="kpi-sub">建了档案还没下单的 {{ Math.max(0, summary.total - summary.withOrders) }} 位</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="姓名 / 手机号 / 备注"
          clearable
          style="width: 210px"
          :prefix-icon="Search"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.status" placeholder="维护状态" clearable style="width: 132px">
          <el-option label="维护中" :value="1" />
          <el-option label="停止维护" :value="0" />
        </el-select>
        <el-select v-model="query.birthMonth" placeholder="生日月份" clearable style="width: 130px">
          <el-option v-for="m in 12" :key="m" :label="`${m} 月`" :value="m" />
        </el-select>
        <!-- 排序改了即时生效：这类控件用户预期是「选完就变」，不该还要再点一次查询 -->
        <el-select v-model="query.sortBy" style="width: 158px" @change="handleSearch">
          <el-option label="最近录入" value="createDesc" />
          <el-option label="生日临近" value="birthdayAsc" />
          <el-option label="姓名 A→Z" value="nameAsc" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="cus-table">
        <el-table-column label="客户" min-width="170">
          <template #default="{ row }">
            <div class="name-cell">
              <div class="name-line">
                <span class="w-name">{{ row.name }}</span>
                <el-tag v-if="row.birthdaySoon && row.status === 1" type="danger" size="small" effect="light">
                  {{ row.daysToBirthday === 0 ? '今天生日' : '生日将至' }}
                </el-tag>
              </div>
              <span v-if="row.remark" class="muted ellipsis" :title="row.remark">{{ row.remark }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="手机号" width="128">
          <template #default="{ row }">
            <span class="mono">{{ row.phoneMasked || '—' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="生日" width="136">
          <template #default="{ row }">
            <template v-if="row.birthdayText">
              <div class="birth-line">
                <span class="birthday">{{ row.birthdayText }}</span>
                <span v-if="row.generationText" class="generation">{{ row.generationText }}</span>
              </div>
              <div class="birth-tip" :class="{ soon: row.birthdaySoon }">{{ birthdayTip(row) }}</div>
            </template>
            <span v-else class="muted">未填</span>
          </template>
        </el-table-column>

        <el-table-column label="常用地址" min-width="160">
          <template #default="{ row }">
            <span class="muted ellipsis" :title="row.fullAddress || ''">{{ row.fullAddress || '—' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="成交" width="150">
          <template #default="{ row }">
            <div class="deal-cell">
              <div v-if="row.orderCount">
                <span class="deal-count">{{ row.orderCount }}</span>
                <span class="muted"> 笔 · ¥{{ money(row.orderAmount) }}</span>
              </div>
              <div v-else class="muted">暂无成交</div>
              <div v-if="row.lastOrderTime" class="muted small">最近 {{ dateOf(row.lastOrderTime) }}</div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small" effect="light">
              {{ row.statusText }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="232" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openView(row)">查看</el-button>
            <el-button link type="primary" size="small" @click="openHistory(row)">购买记录</el-button>
            <el-button
              v-if="row.canEdit"
              link
              type="primary"
              size="small"
              :loading="editLoadingId === row.id"
              @click="openEdit(row)"
            >
              编辑
            </el-button>
            <el-button
              v-if="row.canStop"
              link
              :type="row.status === 1 ? 'warning' : 'success'"
              size="small"
              @click="toggleStatus(row)"
            >
              {{ row.status === 1 ? '停止维护' : '恢复维护' }}
            </el-button>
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

    <!-- 新增 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑大客户' : '新增大客户'"
      width="640px"
      destroy-on-close
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="客户姓名" prop="name">
              <el-input v-model="form.name" maxlength="80" placeholder="如：沈亦舟" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="手机号" prop="phone" label-width="78px">
              <el-input v-model="form.phone" maxlength="30" placeholder="生日祝福与订单匹配用" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="生日" prop="birthday">
          <el-date-picker
            v-model="form.birthday"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选填，填了才会进生日提醒"
            :disabled-date="disableFuture"
            style="width: 240px"
          />
          <div class="form-tip">
            存完整日期（含年份）。列表里只显示「月-日」与年代称呼（如 90后 / 95后），不露年份与具体岁数；
            点「查看」打开详情后才能看到完整生日和具体年龄。
          </div>
        </el-form-item>

        <el-form-item label="所在地">
          <el-cascader
            v-model="form.areaCodes"
            :options="areaOptions"
            :props="areaCascaderProps"
            :loading="areaLoading"
            placeholder="省 / 市 / 区"
            clearable
            filterable
            class="region-cascader"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="详细地址" prop="address">
          <el-input v-model="form.address" maxlength="200" placeholder="街道 / 门牌，寄礼品用" />
        </el-form-item>

        <el-form-item label="维护状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">维护中</el-radio>
            <el-radio :value="0">停止维护</el-radio>
          </el-radio-group>
          <div class="form-tip">
            停止维护后档案和历史订单都保留，但不再参与生日提醒，也不出现在录单的客户下拉里。
          </div>
        </el-form-item>

        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="如：只收日版初版、忌烟味、习惯周末收货"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 客户详情（「查看」弹窗：显示完整手机号与具体生日 / 年龄） -->
    <el-dialog
      v-model="viewVisible"
      :title="viewCustomer ? `客户详情 · ${viewCustomer.name}` : '客户详情'"
      width="660px"
      destroy-on-close
    >
      <div v-loading="viewLoading" class="view-body">
        <el-descriptions v-if="viewCustomer" :column="2" border label-width="96px">
          <el-descriptions-item label="手机号">
            <template v-if="viewCustomer.phone">
              <span class="mono view-phone">{{ viewCustomer.phone }}</span>
              <span class="view-hint">列表已打码</span>
            </template>
            <span v-else class="muted">未填</span>
          </el-descriptions-item>
          <el-descriptions-item label="维护状态">
            <el-tag :type="viewCustomer.status === 1 ? 'success' : 'info'" size="small" effect="light">
              {{ viewCustomer.statusText }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="完整生日">
            <template v-if="viewCustomer.birthday">
              <span class="birthday-full">{{ dateOf(viewCustomer.birthday) }}</span>
              <span class="view-hint">{{ viewCustomer.generationText || '' }}</span>
            </template>
            <span v-else class="muted">未填</span>
          </el-descriptions-item>
          <el-descriptions-item label="具体年龄">
            <template v-if="viewCustomer.age !== null && viewCustomer.age !== undefined">
              <span class="birthday-full">{{ viewCustomer.age }} 岁</span>
            </template>
            <span v-else class="muted">—</span>
          </el-descriptions-item>
          <el-descriptions-item label="下次生日">
            <template v-if="viewCustomer.daysToBirthday !== null && viewCustomer.daysToBirthday !== undefined">
              <span :class="{ 'view-soon': viewCustomer.birthdaySoon }">{{ birthdayTip(viewCustomer) }}</span>
            </template>
            <span v-else class="muted">—</span>
          </el-descriptions-item>
          <el-descriptions-item label="成交情况">
            <template v-if="viewCustomer.orderCount">
              {{ viewCustomer.orderCount }} 笔 · ¥{{ money(viewCustomer.orderAmount) }}
            </template>
            <span v-else class="muted">暂无成交</span>
          </el-descriptions-item>
          <el-descriptions-item label="常用地址" :span="2">
            {{ viewCustomer.fullAddress || '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="最近成交">
            {{ dateOf(viewCustomer.lastOrderTime) || '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="建档时间">
            {{ dateTimeOf(viewCustomer.createTime) }}
          </el-descriptions-item>
          <el-descriptions-item label="备注" :span="2">
            {{ viewCustomer.remark || '—' }}
          </el-descriptions-item>
        </el-descriptions>
        <el-empty v-else-if="!viewLoading" description="客户信息加载失败，请关闭后重试" :image-size="80" />
      </div>
      <template #footer>
        <el-button @click="viewVisible = false">关闭</el-button>
        <el-button v-if="viewCustomer" @click="openHistory(viewCustomer)">购买记录</el-button>
        <el-button v-if="viewCustomer?.canEdit" type="primary" @click="openEdit(viewCustomer)">编辑</el-button>
      </template>
    </el-dialog>

    <!-- 购买记录抽屉 -->
    <el-drawer v-model="drawerVisible" size="760px" :destroy-on-close="true">
      <template #header>
        <div class="drawer-head">
          <span class="drawer-title">{{ currentCustomer?.name }}</span>
          <el-tag v-if="currentCustomer" :type="currentCustomer.status === 1 ? 'success' : 'info'" size="small">
            {{ currentCustomer.statusText }}
          </el-tag>
        </div>
      </template>

      <div v-loading="historyLoading" class="history-body">
        <div class="history-summary">
          <div class="hs-item">
            <div class="hs-label">成交笔数</div>
            <div class="hs-value">{{ history?.orderCount ?? 0 }}<span class="kpi-unit">笔</span></div>
          </div>
          <div class="hs-item">
            <div class="hs-label">累计实付</div>
            <div class="hs-value small tone-green">¥{{ money(history?.totalAmount) }}</div>
          </div>
          <div class="hs-item">
            <div class="hs-label">首次成交</div>
            <div class="hs-value small">{{ dateOf(history?.firstOrderTime) || '—' }}</div>
          </div>
          <div class="hs-item">
            <div class="hs-label">最近成交</div>
            <div class="hs-value small">{{ dateOf(history?.lastOrderTime) || '—' }}</div>
          </div>
        </div>

        <el-alert
          v-if="history && history.orders.length > history.orderCount"
          type="info"
          :closable="false"
          show-icon
          class="cancel-tip"
          title="汇总不含已取消订单"
          description="下面列表里已取消的单据仍会显示并标注「已取消」，方便核对，只是不计入成交笔数与累计金额。"
        />

        <el-table
          v-if="history && history.orders.length"
          :data="history.orders"
          border
          stripe
          size="small"
          class="history-table"
        >
          <el-table-column type="expand">
            <template #default="{ row }">
              <div class="line-box">
                <div class="line-head">{{ row.orderNo }} · 商品明细</div>
                <el-table :data="row.lines || []" size="small" border>
                  <el-table-column label="商品" min-width="180">
                    <template #default="{ row: line }">
                      <span>{{ line.productName }}</span>
                      <span v-if="line.productCode" class="muted sku">{{ line.productCode }}</span>
                    </template>
                  </el-table-column>
                  <el-table-column prop="quantity" label="件数" width="70" align="right" />
                  <el-table-column label="单价" width="100" align="right">
                    <template #default="{ row: line }">¥{{ money(line.unitPrice) }}</template>
                  </el-table-column>
                  <el-table-column label="小计" width="110" align="right">
                    <template #default="{ row: line }">¥{{ money(line.amount) }}</template>
                  </el-table-column>
                </el-table>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="订单号" min-width="150">
            <template #default="{ row }">
              <span class="mono">{{ row.orderNo }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="channelText" label="渠道" width="96" />
          <el-table-column label="状态" width="86" align="center">
            <template #default="{ row }">
              <el-tag :type="statusTag(row.status)" size="small" effect="light">{{ row.statusText }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="下单时间" width="150">
            <template #default="{ row }">{{ dateTimeOf(row.orderTime) }}</template>
          </el-table-column>
          <el-table-column label="件数" width="62" align="right">
            <template #default="{ row }">{{ row.totalQuantity ?? 0 }}</template>
          </el-table-column>
          <el-table-column label="实付" width="102" align="right">
            <template #default="{ row }">¥{{ money(row.payAmount) }}</template>
          </el-table-column>
        </el-table>

        <el-empty v-else-if="!historyLoading" description="这位客户还没有成交记录" :image-size="90" />
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh, Search, User } from '@element-plus/icons-vue'
import {
  createKeyCustomerApi,
  getKeyCustomerApi,
  getKeyCustomerSummaryApi,
  pageKeyCustomersApi,
  updateKeyCustomerApi,
  updateKeyCustomerStatusApi,
  type KeyCustomer,
  type KeyCustomerQueryParams,
  type KeyCustomerSaveParams,
  type KeyCustomerSummary
} from '@/api/customer'
import { getCustomerPurchaseHistoryApi, type CustomerPurchaseHistory } from '@/api/order'
import { useUserStore } from '@/stores/user'
import { canManageBusiness, isSalesRole } from '@/utils/role'
import {
  areaCascaderProps,
  areaRegionOf,
  codesOfNames,
  loadAreaOptions,
  type AreaOption
} from '@/utils/chinaArea'

const userStore = useUserStore()
/** 销售岗或主管级及以上：能新增 / 编辑客户档案（与后端 requireWriter 同一口径） */
const canMaintain = computed(
  () => isSalesRole(userStore.userInfo) || canManageBusiness(userStore.userInfo)
)

/* ==================== 统计 ==================== */

const emptySummary: KeyCustomerSummary = {
  total: 0,
  maintaining: 0,
  stopped: 0,
  birthdayThisMonth: 0,
  withOrders: 0
}
const summary = ref<KeyCustomerSummary>({ ...emptySummary })

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<KeyCustomer[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: undefined as number | undefined,
  birthMonth: undefined as number | undefined,
  sortBy: 'createDesc'
})

async function fetchList() {
  loading.value = true
  try {
    const params: KeyCustomerQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      status: typeof query.status === 'number' ? query.status : undefined,
      birthMonth: typeof query.birthMonth === 'number' ? query.birthMonth : undefined,
      sortBy: query.sortBy
    }
    const data = await pageKeyCustomersApi(params)
    list.value = data.records
    total.value = data.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function fetchSummary() {
  try {
    summary.value = await getKeyCustomerSummaryApi()
  } catch {
    /* 统计失败不影响列表 */
  }
}

async function refreshAll() {
  await Promise.all([fetchList(), fetchSummary()])
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.keyword = ''
  query.status = undefined
  query.birthMonth = undefined
  query.sortBy = 'createDesc'
  query.page = 1
  fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  fetchList()
}

/* ==================== 显示辅助 ==================== */

function money(value?: number | null): string {
  const n = typeof value === 'number' ? value : 0
  return n.toFixed(2)
}

/** 只取日期部分：后端给的是 ISO 字符串，截前 10 位最省事 */
function dateOf(value?: string | null): string {
  return value ? value.slice(0, 10) : ''
}

function dateTimeOf(value?: string | null): string {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

/** 生日提示：今天 / 明天 / 还有 N 天 */
function birthdayTip(row: KeyCustomer): string {
  const d = row.daysToBirthday
  if (d === null || d === undefined) return ''
  if (d === 0) return '就是今天'
  if (d === 1) return '明天'
  return `还有 ${d} 天`
}

function statusTag(status: string): 'success' | 'info' | 'warning' | 'danger' {
  if (status === 'P') return 'warning'
  if (status === 'S') return 'success'
  if (status === 'D') return 'info'
  return 'danger'
}

/* ==================== 省市区三级联动 ==================== */

const areaOptions = ref<AreaOption[]>([])
const areaLoading = ref(false)
let areaRequest: Promise<AreaOption[]> | null = null

/** 省市区数据是静态文件，全站共用一份缓存；加载失败不阻塞建档（所在地选填） */
function ensureAreaOptions(): Promise<AreaOption[]> {
  if (areaOptions.value.length) return Promise.resolve(areaOptions.value)
  if (!areaRequest) {
    areaLoading.value = true
    areaRequest = loadAreaOptions()
      .then((list) => {
        areaOptions.value = list
        return list
      })
      .catch(() => {
        ElMessage.error('省市区数据加载失败，刷新页面重试')
        return [] as AreaOption[]
      })
      .finally(() => {
        areaLoading.value = false
      })
  }
  return areaRequest
}

/* ==================== 新增 / 编辑 ==================== */

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  phone: '',
  birthday: null as string | null,
  areaCodes: [] as string[],
  address: '',
  remark: '',
  status: 1
})

const rules: FormRules = {
  name: [{ required: true, message: '请填写客户姓名', trigger: 'blur' }],
  phone: [
    {
      validator: (_r, value, cb) => {
        const v = String(value || '').trim()
        if (!v) return cb()
        if (!/^[0-9+\-\s]{6,30}$/.test(v)) cb(new Error('手机号只能包含数字、空格、+ 和 -'))
        else cb()
      },
      trigger: 'blur'
    }
  ]
}

/** 生日不能选未来：后端也会拦，前端先挡住，省一次报错 */
function disableFuture(date: Date): boolean {
  return date.getTime() > Date.now()
}

function openCreate() {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

const editLoadingId = ref<number | null>(null)

/**
 * 编辑回填要完整手机号与生日，而列表接口已脱敏（不下发明文手机号、生日只给 MM-dd），
 * 所以先调详情接口 CUS-05 拿完整资料再打开弹窗。
 */
async function openEdit(row: KeyCustomer) {
  if (editLoadingId.value !== null) return
  editLoadingId.value = row.id
  try {
    const detail = await getKeyCustomerApi(row.id)
    const options = await ensureAreaOptions()
    viewVisible.value = false
    editingId.value = detail.id
    Object.assign(form, {
      name: detail.name,
      phone: detail.phone || '',
      birthday: detail.birthday ? detail.birthday.slice(0, 10) : null,
      areaCodes: codesOfNames(options, [detail.province, detail.city, detail.district]),
      address: detail.address || '',
      remark: detail.remark || '',
      status: detail.status
    })
    dialogVisible.value = true
  } catch {
    /* 拦截器已提示 */
  } finally {
    editLoadingId.value = null
  }
}

function resetForm() {
  editingId.value = null
  Object.assign(form, {
    name: '',
    phone: '',
    birthday: null,
    areaCodes: [],
    address: '',
    remark: '',
    status: 1
  })
  formRef.value?.clearValidate()
}

async function handleSubmit() {
  const v = formRef.value
  if (!v) return
  try {
    await v.validate()
  } catch {
    return
  }

  const region = areaRegionOf(form.areaCodes, areaOptions.value)
  const payload: KeyCustomerSaveParams = {
    name: form.name.trim(),
    phone: form.phone.trim(),
    birthday: form.birthday || null,
    province: region.province,
    city: region.city,
    district: region.district,
    address: form.address.trim(),
    remark: form.remark.trim(),
    status: form.status
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updateKeyCustomerApi(editingId.value, payload)
      ElMessage.success('已保存')
    } else {
      await createKeyCustomerApi(payload)
      ElMessage.success('已新增')
    }
    dialogVisible.value = false
    await refreshAll()
  } catch {
    /* 错误提示由请求拦截器统一弹出 */
  } finally {
    submitting.value = false
  }
}

/* ==================== 停止 / 恢复维护 ==================== */

async function toggleStatus(row: KeyCustomer) {
  const next = row.status === 1 ? 0 : 1
  const action = next === 1 ? '恢复维护' : '停止维护'
  const tip =
    next === 1
      ? '恢复后重新出现在录单的客户下拉里，也会重新参与生日提醒。'
      : '停止后档案和历史订单都会保留，但不再参与生日提醒，也不会出现在录单的客户下拉里。'
  try {
    // 确认按钮直接写动作名（停止维护 / 恢复维护），避免「确定」看不出点下去会发生什么
    await ElMessageBox.confirm(`确定${action}「${row.name}」吗？${tip}`, action, {
      type: 'warning',
      confirmButtonText: action
    })
  } catch {
    return
  }
  try {
    await updateKeyCustomerStatusApi(row.id, next)
    ElMessage.success(`已${action}`)
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 客户详情（查看弹窗） ==================== */

const viewVisible = ref(false)
const viewLoading = ref(false)
const viewCustomer = ref<KeyCustomer | null>(null)

/** 列表只给打码手机号与年代，完整资料（明文手机号、完整生日、具体年龄）走详情接口 */
async function openView(row: KeyCustomer) {
  viewCustomer.value = null
  viewVisible.value = true
  viewLoading.value = true
  try {
    viewCustomer.value = await getKeyCustomerApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    viewLoading.value = false
  }
}

/* ==================== 购买记录抽屉 ==================== */

const drawerVisible = ref(false)
const historyLoading = ref(false)
const history = ref<CustomerPurchaseHistory | null>(null)
const currentCustomer = ref<KeyCustomer | null>(null)

async function openHistory(row: KeyCustomer) {
  viewVisible.value = false
  currentCustomer.value = row
  history.value = null
  drawerVisible.value = true
  historyLoading.value = true
  try {
    history.value = await getCustomerPurchaseHistoryApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    historyLoading.value = false
  }
}

onMounted(async () => {
  void ensureAreaOptions()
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

.cus-table {
  width: 100%;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.name-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.w-name {
  font-weight: 600;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.muted.small {
  font-size: 11px;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

.birth-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.birthday {
  font-weight: 600;
  color: #303133;
  font-variant-numeric: tabular-nums;
}

.generation {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  line-height: 1.5;
  color: #606266;
  background: #f0f2f5;
  border: 1px solid #e4e7ed;
  white-space: nowrap;
}

.birth-tip {
  font-size: 11px;
  color: #a8abb2;
  line-height: 1.5;
  margin-top: 2px;
}

/* 临近生日：用琥珀色提示，不用纯红，避免和「错误」混淆 */
.birth-tip.soon {
  color: #e6a23c;
  font-weight: 600;
}

.deal-cell {
  line-height: 1.5;
}

.deal-count {
  font-weight: 700;
  color: #303133;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.form-tip {
  /* 说明文字必须独占一行：radio / select 是行内块，不加宽度会和控件挤在一起 */
  width: 100%;
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.6;
  margin-top: 4px;
}

/* 查看详情弹窗 */
.view-body {
  min-height: 180px;
}

.view-phone {
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: #303133;
}

.view-hint {
  margin-left: 8px;
  font-size: 11px;
  color: #a8abb2;
}

.birthday-full {
  font-weight: 600;
  color: #303133;
  font-variant-numeric: tabular-nums;
}

.view-soon {
  color: #e6a23c;
  font-weight: 600;
}

/* 抽屉 */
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

.history-body {
  min-height: 200px;
}

.history-summary {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
  margin-bottom: 14px;
}

.hs-item {
  border: 1px solid #f0f2f5;
  border-radius: 8px;
  background: #fafcff;
  padding: 10px 12px;
}

.hs-label {
  font-size: 11px;
  color: #909399;
}

.hs-value {
  font-size: 20px;
  font-weight: 700;
  color: #303133;
  margin-top: 4px;
  line-height: 1.4;
}

.hs-value.small {
  font-size: 14px;
  font-weight: 600;
}

.hs-value.tone-green {
  color: #67c23a;
}

.cancel-tip {
  margin-bottom: 12px;
}

.history-table {
  width: 100%;
}

.line-box {
  padding: 6px 12px 10px 40px;
  background: #fcfdff;
}

.line-head {
  font-size: 12px;
  color: #606266;
  margin-bottom: 8px;
  font-weight: 600;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}

.sku {
  margin-left: 6px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}
</style>
