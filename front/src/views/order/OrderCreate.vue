<!-- 订单管理 → 创建常规销售订单（独立录单页；「所有订单」里原有的新增弹窗暂时保留） -->
<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><CirclePlus /></el-icon>
          创建常规销售订单
        </h2>
        <div class="head-actions">
          <el-button :icon="Back" @click="goList">返回所有订单</el-button>
        </div>
      </div>
      <p class="page-desc">
        录入手办销售单：填写订单信息、发货地址与收货地址，按明细逐行录入商品。
        选择商品会自动带出「建议零售价」作为单价，也可以直接改价（同一商品可拆成多行、分别定价）；实付 = 商品金额 + 运费 − 优惠，保存后由后端按明细重算。
        明细单价均不低于建议零售价时新单为「待发货」；任一行低于建议零售价，订单会进入「待审批」，主管审批通过后才转为「待发货」。
      </p>

      <!-- 只读角色直接输网址进来时给明确提示（路由守卫已先拦一道，这是兜底） -->
      <el-result
        v-if="!canWrite"
        icon="warning"
        title="没有创建常规销售订单的权限"
        sub-title="只有销售岗或主管级及以上可以录入订单，如需录单请联系主管。"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回所有订单</el-button>
        </template>
      </el-result>

      <div v-else class="create-layout">
        <!-- 左：录单表单 -->
        <div class="create-main">
          <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
            <div class="section-title">订单信息</div>

            <div class="form-grid">
              <el-form-item label="销售渠道" prop="channel">
                <el-select v-model="form.channel" class="channel-select" placeholder="选择渠道" filterable style="width: 100%">
                  <el-option v-for="item in channelOptions" :key="item.code" :label="item.label" :value="item.code" />
                </el-select>
              </el-form-item>
              <el-form-item label="下单时间" prop="orderTime">
                <el-date-picker
                  v-model="form.orderTime"
                  type="datetime"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  placeholder="选择下单时间"
                  style="width: 100%"
                />
              </el-form-item>
            </div>

            <div class="form-grid">
              <el-form-item label="订单号" prop="orderNo">
                <el-input v-model="form.orderNo" maxlength="40" placeholder="留空自动生成 SO+日期+序号" />
              </el-form-item>
              <!-- 关联大客户：选中后写入 customer_id，大客户页面的「购买记录」才查得到这笔单 -->
              <el-form-item label="关联大客户">
                <el-select
                  v-model="form.customerId"
                  class="customer-select"
                  filterable
                  remote
                  clearable
                  :remote-method="searchCustomers"
                  :loading="customerLoading"
                  placeholder="散客可不选；选中会自动带出姓名与电话"
                  style="width: 100%"
                  @change="onCustomerChange"
                >
                  <el-option
                    v-for="c in customerOptions"
                    :key="c.id"
                    :label="c.phone ? `${c.name} · ${c.phone}` : c.name"
                    :value="c.id"
                  />
                </el-select>
              </el-form-item>
            </div>

            <div class="form-grid">
              <el-form-item label="客户名称" prop="customerName">
                <el-input v-model="form.customerName" maxlength="50" placeholder="买家昵称 / 姓名，如：小林" />
              </el-form-item>
              <el-form-item label="客户电话" prop="customerPhone">
                <el-input v-model="form.customerPhone" maxlength="30" placeholder="方便客服联系，可空" />
              </el-form-item>
            </div>

            <div class="section-title">地址信息</div>

            <!-- 发货地址：来自仓库设置里的「使用中 + 正常仓」，目前只有上海库，新增默认选中 -->
            <el-form-item label="发货地址" prop="warehouseId">
              <div class="warehouse-block">
                <el-select
                  v-model="form.warehouseId"
                  :loading="warehouseLoading"
                  filterable
                  placeholder="选择发货仓库"
                  class="warehouse-select"
                >
                  <el-option
                    v-for="w in warehouseOptions"
                    :key="w.id"
                    :label="w.warehouseName"
                    :value="w.id"
                  >
                    <span>{{ w.warehouseName }}</span>
                    <span v-if="w.warehouseAddress" class="opt-sub">{{ w.warehouseAddress }}</span>
                  </el-option>
                </el-select>
                <span v-if="selectedWarehouse?.warehouseAddress" class="warehouse-addr">
                  {{ selectedWarehouse.warehouseAddress }}
                </span>
              </div>
            </el-form-item>

            <!-- 收货地址：省市区三级联动 + 门牌号。分开存是为了以后按省统计运费 / 对接物流面单 -->
            <el-form-item label="收货地址" prop="addressDetail">
              <div class="address-block">
                <el-cascader
                  v-model="form.areaCodes"
                  :options="areaOptions"
                  :props="areaProps"
                  :loading="areaLoading"
                  placeholder="省 / 市 / 区"
                  clearable
                  filterable
                  class="address-area"
                  style="flex: 0 0 400px; width: 400px"
                />
                <el-input
                  v-model="form.addressDetail"
                  maxlength="200"
                  placeholder="街道 / 路名 + 门牌号，如：科技园南路 8 号 3 栋 501"
                  class="address-detail"
                />
              </div>
              <div v-if="addressPreview" class="address-preview">收货地址预览：{{ addressPreview }}</div>
            </el-form-item>

            <div class="section-title">商品明细</div>

            <div class="items-block">
              <div class="items-head">
                <span class="items-title">已填 {{ namedItems.length }} 款 · {{ totalQuantity }} 件</span>
                <el-button size="small" :icon="Plus" @click="addItem">添加一行</el-button>
              </div>

              <el-table :data="form.items" border size="small" class="items-table">
                <el-table-column label="关联商品（可选）" width="230">
                  <template #default="{ row }">
                    <!-- 下拉直接选；选项多时在框里输入关键字即可筛选（名称 / SKU 都能搜） -->
                    <el-select
                      v-model="row.productId"
                      filterable
                      clearable
                      :loading="productLoading"
                      placeholder="下拉选择，可输入搜索"
                      style="width: 100%"
                      @change="handlePickProduct(row)"
                    >
                      <el-option
                        v-for="p in optionsForRow(row)"
                        :key="p.id"
                        :label="p.code ? `${p.name}（${p.code}）` : p.name"
                        :value="p.id"
                      >
                        <span>{{ p.name }}</span>
                        <span v-if="p.code" class="opt-sub">{{ p.code }}</span>
                      </el-option>
                    </el-select>
                  </template>
                </el-table-column>

                <el-table-column label="商品名称" min-width="180">
                  <template #default="{ row }">
                    <el-input v-model="row.productName" maxlength="200" placeholder="未建档的款直接填名称" />
                  </template>
                </el-table-column>

                <el-table-column label="单价（元）" width="136">
                  <template #default="{ row }">
                    <el-input-number v-model="row.unitPrice" :min="0" :precision="2" :step="10" :controls="false" style="width: 100%" />
                    <div v-if="row.retailPrice != null" class="retail-ref" :class="{ low: isRowBelowRetail(row) }">
                      <span>零售价 ¥{{ Number(row.retailPrice).toFixed(2) }}</span>
                      <span v-if="isRowBelowRetail(row)" class="low-tag">低于零售价</span>
                    </div>
                  </template>
                </el-table-column>

                <el-table-column label="件数" width="96">
                  <template #default="{ row }">
                    <el-input-number v-model="row.quantity" :min="1" :precision="0" :controls="false" style="width: 100%" />
                  </template>
                </el-table-column>

                <el-table-column label="小计" width="106" align="right">
                  <template #default="{ row }">{{ money(itemSubtotal(row)) }}</template>
                </el-table-column>

                <el-table-column label="" width="52" align="center">
                  <template #default="{ $index }">
                    <el-button link type="danger" size="small" @click="removeItem($index)">删</el-button>
                  </template>
                </el-table-column>
              </el-table>

              <div class="items-summary">
                <div class="sum-field">
                  <span>运费</span>
                  <el-input-number v-model="form.freightAmount" :min="0" :precision="2" :step="1" :controls="false" style="width: 110px" />
                </div>
                <div class="sum-field">
                  <span>优惠</span>
                  <el-input-number v-model="form.discountAmount" :min="0" :precision="2" :step="10" :controls="false" style="width: 110px" />
                </div>
                <div class="sum-field">
                  <span>商品金额</span>
                  <b>{{ money(itemTotal) }}</b>
                </div>
                <div class="sum-field">
                  <span>实付</span>
                  <b class="sum-pay">{{ money(payPreview) }}</b>
                </div>
              </div>
              <div v-if="needsApproval" class="approval-hint">
                <el-icon><WarningFilled /></el-icon>
                <span>订单含低于建议零售价的明细，保存后将进入「待审批」，主管审批通过后才转为「待发货」。</span>
              </div>
            </div>

            <el-form-item label="备注" prop="remark" class="remark-item">
              <el-input
                v-model="form.remark"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                placeholder="如：买家要求发顺丰、赠品已附"
              />
            </el-form-item>
          </el-form>
        </div>

        <!-- 右：订单摘要 + 保存操作（滚动时吸顶，录到明细也能随手保存） -->
        <aside class="summary-panel">
          <div class="summary-title">订单摘要</div>
          <div class="summary-list">
            <div class="summary-row">
              <span class="summary-label">客户</span>
              <span class="summary-value">{{ form.customerName.trim() || '散客' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">销售渠道</span>
              <span class="summary-value">{{ channelLabel }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">发货地址</span>
              <span class="summary-value">
                {{ selectedWarehouse ? selectedWarehouse.warehouseName : '未选择' }}
              </span>
            </div>
            <div class="summary-row">
              <span class="summary-label">收货地址</span>
              <span class="summary-value">{{ addressPreview || '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">商品</span>
              <span class="summary-value">{{ namedItems.length }} 款 · {{ totalQuantity }} 件</span>
            </div>
          </div>

          <div class="summary-divider"></div>

          <div class="summary-row">
            <span class="summary-label">商品金额</span>
            <span>{{ money(itemTotal) }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">运费</span>
            <span>{{ money(Number(form.freightAmount) || 0) }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">优惠</span>
            <span>−{{ money(Number(form.discountAmount) || 0) }}</span>
          </div>

          <div class="summary-total">
            <span>实付</span>
            <b class="summary-pay">{{ money(payPreview) }}</b>
          </div>

          <div v-if="needsApproval" class="summary-approval">
            含低于建议零售价的明细：保存后进入「待审批」，主管通过后才转为「待发货」。
          </div>

          <el-button
            type="primary"
            size="large"
            :icon="Check"
            :loading="submitting"
            class="summary-save"
            @click="handleSubmit"
          >
            保存订单
          </el-button>
          <div class="summary-secondary">
            <el-button :icon="RefreshLeft" :disabled="submitting" @click="handleReset">重置</el-button>
            <el-button :icon="Back" :disabled="submitting" @click="goList">返回列表</el-button>
          </div>
          <p class="summary-tip">
            保存成功后自动回到「所有订单」：常规订单以「待发货」排在列表前面；含低于零售价明细的订单以「待审批」等待主管通过。
          </p>
        </aside>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Back, Check, CirclePlus, Plus, RefreshLeft, WarningFilled } from '@element-plus/icons-vue'
import { createSalesOrderApi, getSalesOrderDictsApi, type SalesOrderSaveParams } from '@/api/order'
import { getKeyCustomerOptionsApi, type KeyCustomerOption } from '@/api/customer'
import { pageProductsApi, type FigureProduct } from '@/api/product'
import { pageWarehousesApi, type Warehouse } from '@/api/warehouse'
import { areaLabelsOf, joinAddress, loadAreaOptions, type AreaOption } from '@/utils/chinaArea'
import { useUserStore } from '@/stores/user'
import { canMaintainSalesOrder } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()
/** 只有销售岗 + 主管级能录单（与后端 requireWriter 同源；菜单和路由守卫也按它控制） */
const canWrite = computed(() => canMaintainSalesOrder(userStore.userInfo))

function goList() {
  router.push('/order/list')
}

/* ==================== 表单状态 ==================== */

interface ItemRow {
  productId: number | null
  productName: string
  productCode: string
  unitPrice: number
  /** 商品建议零售价快照（用于改价提示与低价审批预览）；无零售价 / 未建档为 null */
  retailPrice: number | null
  quantity: number
}

const formRef = ref<FormInstance>()
const submitting = ref(false)

const form = reactive({
  orderNo: '',
  channel: 'PDD',
  orderTime: nowString(),
  customerName: '',
  customerPhone: '',
  /** 关联大客户 id；散客为 null */
  customerId: null as number | null,
  /** 发货仓库 id（warehouse.id，即发货地址）；默认上海库 */
  warehouseId: null as number | null,
  /** 收货地址：省 / 市 / 区三级 code（cascader 值，长度 0 或 3） */
  areaCodes: [] as string[],
  /** 收货地址：街道 / 路名 + 门牌号 */
  addressDetail: '',
  freightAmount: 0,
  discountAmount: 0,
  remark: '',
  items: [emptyItem()] as ItemRow[]
})

/* ==================== 销售渠道字典 ==================== */

const channelDict = ref<Record<string, string>>({})
const channelOptions = computed(() =>
  Object.entries(channelDict.value).map(([code, label]) => ({ code, label }))
)
const channelLabel = computed(() =>
  form.channel ? channelDict.value[form.channel] || form.channel : '—'
)

async function loadChannels() {
  try {
    const data = await getSalesOrderDictsApi()
    channelDict.value = data.channels || {}
  } catch {
    /* 字典失败不阻塞录单：渠道下拉空着，默认值仍会提交 */
  }
}

/* ==================== 发货地址（发货仓库） ==================== */

const warehouseOptions = ref<Warehouse[]>([])
const warehouseLoading = ref(false)

const selectedWarehouse = computed(
  () => warehouseOptions.value.find((w) => w.id === form.warehouseId) || null
)

/**
 * 可选的发货仓库：只取「使用中 + 正常仓」，按 sort_no 排序。
 * 目前只有上海库；以后在仓库设置里新增正常仓，下拉会自动出现，不用改代码。
 */
async function loadWarehouseOptions() {
  warehouseLoading.value = true
  try {
    const data = await pageWarehousesApi({ page: 1, size: 200, isReturn: 'N', status: 'A' })
    warehouseOptions.value = (data.records || [])
      .slice()
      .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0) || a.id - b.id)
  } catch {
    /* 加载失败不阻塞录单 */
  } finally {
    warehouseLoading.value = false
  }
}

/** 默认发货仓库：优先上海库，没有就取排序第一的正常仓 */
function defaultWarehouseId(): number | null {
  const list = warehouseOptions.value
  if (!list.length) return null
  const picked = list.find((w) => w.warehouseName.includes('上海')) || list[0]
  return picked ? picked.id : null
}

/* ==================== 省市区三级联动 ==================== */

const areaOptions = ref<AreaOption[]>([])
const areaLoading = ref(false)
let areaRequest: Promise<AreaOption[]> | null = null

const areaProps = {
  value: 'value',
  label: 'label',
  children: 'children',
  expandTrigger: 'hover' as const
}

/**
 * 省市区数据是静态文件，进页面就加载一次。
 * 加载失败不让录单卡死：联动框空着，门牌号照填，地址仍能存下来。
 */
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
        ElMessage.error('省市区数据加载失败，刷新页面重试；门牌号仍可手动填写')
        return [] as AreaOption[]
      })
      .finally(() => {
        areaLoading.value = false
      })
  }
  return areaRequest
}

/** 收货地址预览：与后端拼接口径一致（跳过「市辖区」这类占位层） */
const addressPreview = computed(() => joinAddress(form.areaCodes, form.addressDetail, areaOptions.value))

/* ==================== 关联大客户（远程搜索） ==================== */

const customerOptions = ref<KeyCustomerOption[]>([])
const customerLoading = ref(false)
/** 最近一次拉到的选项，用于选中后回填姓名电话 */
const customerCache = ref<Record<number, KeyCustomerOption>>({})

async function searchCustomers(keyword: string) {
  customerLoading.value = true
  try {
    const options = await getKeyCustomerOptionsApi({ keyword: keyword || undefined })
    customerOptions.value = options
    options.forEach((c) => {
      customerCache.value[c.id] = c
    })
  } catch {
    customerOptions.value = []
  } finally {
    customerLoading.value = false
  }
}

/** 选中大客户时把姓名 / 电话带出来；清空时不动已填内容，避免误删手填数据 */
function onCustomerChange(id: number | null | undefined) {
  if (!id) return
  const c = customerCache.value[id] || customerOptions.value.find((x) => x.id === id)
  if (!c) return
  form.customerName = c.name
  form.customerPhone = c.phone || ''
}

/* ==================== 校验规则 ==================== */

const rules: FormRules = {
  channel: [{ required: true, message: '请选择销售渠道', trigger: 'change' }],
  orderTime: [{ required: true, message: '请选择下单时间', trigger: 'change' }],
  orderNo: [{ max: 40, message: '订单号最多 40 个字符', trigger: 'blur' }],
  customerName: [{ max: 50, message: '客户名称最多 50 个字符', trigger: 'blur' }],
  customerPhone: [{ max: 30, message: '客户电话最多 30 个字符', trigger: 'blur' }],
  addressDetail: [{ max: 200, message: '门牌号最多 200 个字符', trigger: 'blur' }],
  remark: [{ max: 500, message: '备注最多 500 个字符', trigger: 'blur' }]
}

/* ==================== 商品明细 ==================== */

function emptyItem(): ItemRow {
  return { productId: null, productName: '', productCode: '', unitPrice: 0, retailPrice: null, quantity: 1 }
}

function addItem() {
  form.items.push(emptyItem())
}

function removeItem(index: number) {
  form.items.splice(index, 1)
  // 删空了自动补一行，页面始终保留可录入的行
  if (form.items.length === 0) form.items.push(emptyItem())
}

function itemSubtotal(row: ItemRow) {
  const price = Number(row.unitPrice) || 0
  const qty = Number(row.quantity) || 0
  return Math.round(price * qty * 100) / 100
}

/** 单行是否低于商品建议零售价（零售价有值且 > 0 才参与比较） */
function isRowBelowRetail(row: ItemRow) {
  const retail = row.retailPrice
  return retail !== null && retail !== undefined && Number(retail) > 0 && Number(row.unitPrice) < Number(retail)
}

/** 含任一低于建议零售价的已填明细 → 保存后进入待审批（与后端判定口径一致，最终以后端为准） */
const needsApproval = computed(() =>
  form.items.some((row) => row.productName.trim().length > 0 && isRowBelowRetail(row))
)

/** 已填名称的明细（提交与摘要口径一致：空行忽略） */
const namedItems = computed(() => form.items.filter((row) => row.productName.trim()))

/** 商品金额合计（前端预览，落库金额仍以后端重算为准） */
const itemTotal = computed(() => form.items.reduce((sum, row) => sum + itemSubtotal(row), 0))

/** 实付预览：商品 + 运费 − 优惠，最低 0（与后端 fillTotals 口径一致） */
const payPreview = computed(() => {
  const value = itemTotal.value + (Number(form.freightAmount) || 0) - (Number(form.discountAmount) || 0)
  return Math.max(0, Math.round(value * 100) / 100)
})

const totalQuantity = computed(() =>
  namedItems.value.reduce((sum, row) => sum + (Number(row.quantity) || 0), 0)
)

/* ==================== 商品库下拉（本地筛选，输入名称 / SKU 搜索） ==================== */

const productLoading = ref(false)
const productOptions = ref<FigureProduct[]>([])

/**
 * 一次性拉起启用中的商品，下拉直接选、输入即筛选。
 * 商品数量目前很少，一次取 500 条（接口上限）够用；超过时仍可输入关键字定位。
 */
async function loadProductOptions() {
  productLoading.value = true
  try {
    const data = await pageProductsApi({ page: 1, size: 500, status: 1 })
    productOptions.value = data.records || []
  } catch {
    /* 加载失败不阻塞录单：商品名称仍可手填 */
  } finally {
    productLoading.value = false
  }
}

/** 某一行可选的下拉项：已选商品不在选项里时补一条，避免下拉只显示 id */
function optionsForRow(row: ItemRow) {
  if (row.productId && !productOptions.value.some((p) => p.id === row.productId)) {
    return [
      {
        id: row.productId,
        name: row.productName || `商品 #${row.productId}`,
        code: row.productCode || null
      } as FigureProduct,
      ...productOptions.value
    ]
  }
  return productOptions.value
}

/**
 * 选中商品后把名称 / SKU 回填到当前行，并把商品档案的「建议零售价」带出为成交单价。
 * <p>
 * 单价仍可直接改（低于零售价会提示并触发审批）；同一商品可重复选多行（例如一单里
 * 同款分别卖 899 和 799），不做去重。清空关联商品时只清零售价基准，名称与已填单价保留。
 */
function handlePickProduct(row: ItemRow) {
  if (!row.productId) {
    row.retailPrice = null
    return
  }
  const product = optionsForRow(row).find((p) => p.id === row.productId)
  if (!product) return
  row.productName = product.name
  row.productCode = product.code || ''
  const retail = product.retailPrice ?? null
  row.retailPrice = retail
  if (retail !== null && Number(retail) > 0) {
    row.unitPrice = Number(retail)
  }
}

/* ==================== 重置 / 提交 ==================== */

function resetForm() {
  form.orderNo = ''
  form.channel = 'PDD'
  form.orderTime = nowString()
  form.customerName = ''
  form.customerPhone = ''
  form.customerId = null
  form.warehouseId = defaultWarehouseId()
  form.areaCodes = []
  form.addressDetail = ''
  form.freightAmount = 0
  form.discountAmount = 0
  form.remark = ''
  form.items = [emptyItem()]
  formRef.value?.clearValidate()
}

function handleReset() {
  resetForm()
  ElMessage.info('已重置表单')
  if (!form.warehouseId) {
    void loadWarehouseOptions().then(() => {
      if (!form.warehouseId) form.warehouseId = defaultWarehouseId()
    })
  }
}

async function handleSubmit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  if (namedItems.value.length === 0) {
    ElMessage.warning('请至少添加一款商品，并填写商品名称')
    return
  }
  // 选了商品 / 填了单价却没填名称的行，明确指出来，避免被静默忽略
  const blankRow = form.items.findIndex(
    (row) =>
      !row.productName.trim() &&
      (row.productId || Number(row.unitPrice) > 0 || Number(row.quantity) !== 1)
  )
  if (blankRow >= 0) {
    ElMessage.warning(`商品明细第 ${blankRow + 1} 行还没填商品名称`)
    return
  }

  // 省市区拆成三段独立提交，完整地址由后端拼（口径唯一）
  const areaLabels = areaLabelsOf(form.areaCodes, areaOptions.value)
  const addressDetail = form.addressDetail.trim()

  const payload: SalesOrderSaveParams = {
    orderNo: form.orderNo.trim() || undefined,
    channel: form.channel,
    customerName: form.customerName.trim() || undefined,
    customerPhone: form.customerPhone.trim() || undefined,
    customerId: form.customerId ?? undefined,
    warehouseId: form.warehouseId ?? undefined,
    province: areaLabels[0] || undefined,
    city: areaLabels[1] || undefined,
    district: areaLabels[2] || undefined,
    addressDetail: addressDetail || undefined,
    receiverAddress: addressPreview.value || undefined,
    orderTime: form.orderTime,
    freightAmount: Number(form.freightAmount) || 0,
    discountAmount: Number(form.discountAmount) || 0,
    remark: form.remark.trim() || undefined,
    items: namedItems.value.map((row) => ({
      productId: row.productId ?? null,
      productName: row.productName.trim(),
      productCode: row.productCode || undefined,
      unitPrice: Number(row.unitPrice) || 0,
      quantity: Number(row.quantity) || 1
    }))
  }

  submitting.value = true
  try {
    const willApprove = needsApproval.value
    await createSalesOrderApi(payload)
    ElMessage.success(willApprove ? '已提交审批，等待主管通过' : '创建常规销售订单成功')
    // 跳回列表：列表 onMounted 会重新拉取，新单以「待发货 / 待审批」排在最前
    await router.push('/order/list')
  } catch {
    /* 错误提示由请求拦截器统一弹出 */
  } finally {
    submitting.value = false
  }
}

/* ==================== 展示辅助 ==================== */

/** 金额：¥1,299.00；空值显示 ——，不出现 NaN */
function money(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '—'
  return `¥${Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** 当前时间字符串，作为下单时间默认值（格式与后端 @JsonFormat 一致） */
function nowString() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

onMounted(async () => {
  if (!canWrite.value) return
  void ensureAreaOptions()
  void loadChannels()
  void searchCustomers('')
  void loadProductOptions()
  await loadWarehouseOptions()
  if (!form.warehouseId) form.warehouseId = defaultWarehouseId()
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

/* 录单页两栏布局：左表单 + 右摘要操作（右侧吸顶） */
.create-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 20px;
  align-items: start;
}

.create-main {
  min-width: 0;
}

/* 分节标题 */
.section-title {
  display: flex;
  align-items: center;
  margin: 22px 0 14px;
  padding-left: 9px;
  border-left: 3px solid #409eff;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  line-height: 1.2;
}

.section-title:first-child {
  margin-top: 0;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}

/* 发货地址：仓库下拉 + 仓库地址 */
.warehouse-block {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.warehouse-select {
  flex: 0 0 320px;
  width: 320px;
}

.warehouse-addr {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.opt-sub {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
}

/* 收货地址：省市区联动 + 门牌号 */
.address-block {
  display: flex;
  gap: 8px;
  width: 100%;
}

.address-area {
  /* 要放得下「广东省 / 深圳市 / 南山区」，太窄会被截成「广东省 / 深圳…」 */
  flex: 0 0 400px;
  width: 400px;
}

.address-detail {
  flex: 1 1 auto;
}

.address-preview {
  margin-top: 4px;
  line-height: 1.6;
  font-size: 12px;
  color: #909399;
}

/* 商品明细 */
.items-block {
  margin: 4px 0 16px;
  padding: 12px;
  border: 1px solid #f0f2f5;
  border-radius: 8px;
  background: #fafcff;
}

.items-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.items-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.items-table {
  width: 100%;
}

.items-summary {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 24px;
  margin-top: 12px;
  font-size: 13px;
  color: #606266;
}

.sum-field {
  display: flex;
  align-items: center;
  gap: 6px;
}

.sum-pay {
  color: #f56c6c;
  font-size: 16px;
}

/* 单价输入框下方的建议零售价参考 */
.retail-ref {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px 4px;
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.4;
  color: #909399;
}

.low-tag {
  font-size: 11px;
  line-height: 16px;
  padding: 0 4px;
  border-radius: 6px;
  color: #f56c6c;
  background: #fef0f0;
  white-space: nowrap;
}

/* 低于零售价提示条（明细区 / 右侧摘要） */
.approval-hint {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 10px;
  padding: 7px 10px;
  border: 1px solid #fde2e2;
  border-radius: 6px;
  background: #fef0f0;
  color: #f56c6c;
  font-size: 12px;
  line-height: 1.5;
}

.summary-approval {
  margin-top: 10px;
  padding: 7px 9px;
  border: 1px solid #fde2e2;
  border-radius: 6px;
  background: #fef0f0;
  color: #f56c6c;
  font-size: 12px;
  line-height: 1.5;
}

.remark-item {
  margin-bottom: 0;
}

/* 右侧订单摘要卡 */
.summary-panel {
  position: sticky;
  top: 16px;
  padding: 16px;
  border: 1px solid #eef1f6;
  border-radius: 10px;
  background: #fafcff;
}

.summary-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 12px;
}

.summary-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.summary-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  font-size: 13px;
  color: #606266;
  line-height: 1.5;
  margin-bottom: 8px;
}

.summary-list .summary-row {
  margin-bottom: 0;
}

.summary-label {
  flex: 0 0 auto;
  color: #909399;
}

.summary-value {
  flex: 1 1 auto;
  min-width: 0;
  text-align: right;
  word-break: break-word;
}

.summary-divider {
  height: 1px;
  background: #ebeef5;
  margin: 12px 0;
}

.summary-total {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 4px;
  padding-top: 12px;
  border-top: 1px dashed #e4e7ed;
  font-size: 13px;
  color: #303133;
}

.summary-pay {
  font-size: 22px;
  font-weight: 700;
  color: #f56c6c;
  line-height: 1.1;
}

.summary-save {
  width: 100%;
  margin-top: 16px;
}

.summary-secondary {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}

.summary-secondary .el-button {
  flex: 1;
  margin-left: 0;
}

.summary-tip {
  margin: 12px 0 0;
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.6;
}

@media (max-width: 1180px) {
  .create-layout {
    grid-template-columns: 1fr;
  }

  .summary-panel {
    position: static;
  }

  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
