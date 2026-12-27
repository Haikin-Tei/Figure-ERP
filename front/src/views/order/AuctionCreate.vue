<!-- 订单管理 → 新增拍卖订单（独立页；带 ?id= 进入编辑，仅「待发货」可改） -->
<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon>
            <EditPen v-if="isEdit" />
            <CirclePlus v-else />
          </el-icon>
          {{ isEdit ? '编辑拍卖订单' : '新增拍卖订单' }}
        </h2>
        <div class="head-actions">
          <el-button :icon="Back" @click="goList">返回拍卖订单</el-button>
        </div>
      </div>
      <p class="page-desc">
        记录直播间一口价拍出的拍品：可上传一张展示图片方便辨认，拍品区分二手 / 全新，产品状态支持多选（全新未拆 / 已拆未摆 / 已摆无盒 / 有损缺件）；
        一件一单，只记成交、不扣库存。成交金额 = 一口价 × 件数，保存后由后端重算；新单状态为「待发货」，之后可在「拍卖订单」里发货 / 完成 / 取消。
      </p>

      <!-- 只读角色直接输网址进来时的兜底提示（路由守卫已先拦一道） -->
      <el-result
        v-if="!canWrite"
        icon="warning"
        :title="isEdit ? '没有编辑拍卖订单的权限' : '没有新增拍卖订单的权限'"
        sub-title="只有销售岗或主管级及以上可以维护拍卖订单，如需录单请联系主管。"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回拍卖订单</el-button>
        </template>
      </el-result>

      <!-- 编辑时单据已不是「待发货」：不允许改，给出明确原因 -->
      <el-result
        v-else-if="isEdit && loadedStatus && loadedStatus !== 'P'"
        icon="info"
        title="当前拍卖订单不可编辑"
        :sub-title="`这张拍卖订单当前是「${loadedStatusText}」，只有「待发货」可以编辑；已发货 / 已完成的订单请到列表查看详情。`"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回拍卖订单</el-button>
        </template>
      </el-result>

      <div v-else v-loading="loadingDetail" class="create-layout">
        <!-- 左：表单 -->
        <div class="create-main">
          <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
            <div class="section-title">拍品与成交信息</div>

            <div class="form-grid">
              <el-form-item label="拍卖单号" prop="auctionNo">
                <el-input
                  v-model="form.auctionNo"
                  maxlength="40"
                  :disabled="isEdit"
                  placeholder="留空自动生成 AU+日期+序号"
                />
              </el-form-item>
              <el-form-item label="成交时间" prop="auctionTime">
                <el-date-picker
                  v-model="form.auctionTime"
                  type="datetime"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  placeholder="直播间成交时间"
                  style="width: 100%"
                />
              </el-form-item>
            </div>

            <el-form-item label="直播场次" prop="auctionSession">
              <el-input
                v-model="form.auctionSession"
                maxlength="100"
                placeholder="如：抖音直播 · 12月20日晚场（可空，方便按场次回查）"
              />
            </el-form-item>

            <el-form-item label="展示图片" prop="imageUrl">
              <div class="image-uploader">
                <el-image
                  v-if="form.imageUrl"
                  :src="form.imageUrl"
                  :preview-src-list="[form.imageUrl]"
                  preview-teleported
                  fit="cover"
                  class="image-preview"
                />
                <div v-else class="image-preview image-empty">暂无图片</div>
                <div class="image-actions">
                  <el-upload
                    :show-file-list="false"
                    :http-request="uploadImage"
                    :before-upload="beforeImageUpload"
                    accept="image/jpeg,image/png,image/gif,image/webp"
                  >
                    <el-button size="small" :loading="imageUploading">
                      {{ form.imageUrl ? '更换图片' : '上传图片' }}
                    </el-button>
                  </el-upload>
                  <el-button v-if="form.imageUrl" size="small" text type="danger" @click="form.imageUrl = ''">
                    移除
                  </el-button>
                </div>
                <div class="form-tip">
                  拍品实拍图 / 官方图均可，用于列表快速辨认是哪一件二手拍品；JPG / PNG / WEBP，单张不超过 5MB。
                </div>
              </div>
            </el-form-item>

            <div class="form-grid">
              <el-form-item label="拍品类型" prop="secondHand">
                <el-radio-group v-model="form.secondHand">
                  <el-radio-button :value="true">二手拍品</el-radio-button>
                  <el-radio-button :value="false">全新拍品</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="产品状态" prop="productStatuses">
                <el-select
                  v-model="form.productStatuses"
                  multiple
                  collapse-tags
                  collapse-tags-tooltip
                  clearable
                  filterable
                  :loading="dictLoading"
                  placeholder="可多选：全新未拆 / 已拆未摆 / 已摆无盒 / 有损缺件"
                  style="width: 100%"
                >
                  <el-option v-for="item in conditionOptions" :key="item.code" :label="item.label" :value="item.code" />
                </el-select>
              </el-form-item>
            </div>
            <div class="form-tip">产品状态可多选（如「已拆未摆 + 有损缺件」）；全新 / 二手拍品都可以选，也可留空。</div>

            <div class="form-grid">
              <el-form-item label="关联商品">
                <el-select
                  v-model="form.productId"
                  filterable
                  clearable
                  :loading="productLoading"
                  placeholder="需入库建档的款可选；未建档的可手填名称"
                  style="width: 100%"
                  @change="handlePickProduct"
                >
                  <el-option
                    v-for="p in productSelectOptions"
                    :key="p.id"
                    :label="p.code ? `${p.name}（${p.code}）` : p.name"
                    :value="p.id"
                  >
                    <span>{{ p.name }}</span>
                    <span v-if="p.code" class="opt-sub">{{ p.code }}</span>
                  </el-option>
                </el-select>
              </el-form-item>
              <el-form-item label="SKU / 货号" prop="productCode">
                <el-input v-model="form.productCode" maxlength="50" placeholder="拍品货号 / SKU，可空" />
              </el-form-item>
            </div>

            <el-form-item label="拍品名称" prop="productName">
              <el-input
                v-model="form.productName"
                maxlength="200"
                placeholder="如：初音未来 雪未来 1/7 手办（二手 · 已拆未摆）"
              />
            </el-form-item>

            <div class="form-grid">
              <el-form-item label="一口价" prop="price">
                <el-input-number
                  v-model="form.price"
                  :min="0"
                  :precision="2"
                  :step="10"
                  :controls="false"
                  placeholder="直播间落槌一口价（元）"
                  style="width: 100%"
                />
              </el-form-item>
              <el-form-item label="件数" prop="quantity">
                <el-input-number
                  v-model="form.quantity"
                  :min="1"
                  :precision="0"
                  :controls="false"
                  style="width: 100%"
                />
              </el-form-item>
            </div>
            <div class="form-tip">一口价是含税成交单价；成交金额 = 一口价 × 件数，保存后由后端重算。</div>

            <div class="section-title">买家信息</div>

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

            <div class="form-grid">
              <el-form-item label="买家姓名" prop="customerName">
                <el-input v-model="form.customerName" maxlength="80" placeholder="直播间昵称 / 姓名，如：沈亦舟" />
              </el-form-item>
              <el-form-item label="买家电话" prop="customerPhone">
                <el-input v-model="form.customerPhone" maxlength="30" placeholder="方便客服联系，可空" />
              </el-form-item>
            </div>

            <div class="section-title">地址信息</div>

            <!-- 发货地址：来自仓库设置里的「使用中 + 正常仓」 -->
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
                    v-for="w in warehouseSelectOptions"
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

            <!-- 收货地址：省市区三级联动 + 门牌号 -->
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

            <el-form-item label="备注" prop="remark" class="remark-item">
              <el-input
                v-model="form.remark"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                placeholder="如：盒说齐全、已拍细节图、买家要求发顺丰"
              />
            </el-form-item>
          </el-form>
        </div>

        <!-- 右：摘要 + 保存 -->
        <aside class="summary-panel">
          <div class="summary-title">拍卖订单摘要</div>
          <div class="summary-list">
            <div class="summary-row">
              <span class="summary-label">拍品</span>
              <span class="summary-value">{{ form.productName.trim() || '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">展示图片</span>
              <span class="summary-value">
                <el-image
                  v-if="form.imageUrl"
                  :src="form.imageUrl"
                  :preview-src-list="[form.imageUrl]"
                  preview-teleported
                  fit="cover"
                  class="summary-thumb"
                />
                <span v-else class="summary-empty">未上传</span>
              </span>
            </div>
            <div class="summary-row">
              <span class="summary-label">拍品类型</span>
              <span class="summary-value">{{ form.secondHand ? '二手拍品' : '全新拍品' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">产品状态</span>
              <span class="summary-value">{{ statusSummary }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">一口价 × 件数</span>
              <span class="summary-value">{{ money(form.price) }} × {{ form.quantity }} 件</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">买家</span>
              <span class="summary-value">{{ form.customerName.trim() || '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">发货仓库</span>
              <span class="summary-value">
                {{ selectedWarehouse ? selectedWarehouse.warehouseName : '未选择' }}
              </span>
            </div>
            <div class="summary-row">
              <span class="summary-label">收货地址</span>
              <span class="summary-value">{{ addressPreview || '未填写' }}</span>
            </div>
          </div>

          <div class="summary-divider"></div>

          <div class="summary-row">
            <span class="summary-label">一口价</span>
            <span>{{ money(form.price) }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">件数</span>
            <span>{{ form.quantity }} 件</span>
          </div>

          <div class="summary-total">
            <span>成交金额</span>
            <b class="summary-pay">{{ money(totalPreview) }}</b>
          </div>

          <el-button
            type="primary"
            size="large"
            :icon="Check"
            :loading="submitting"
            class="summary-save"
            @click="handleSubmit"
          >
            {{ isEdit ? '保存修改' : '保存拍卖订单' }}
          </el-button>
          <div class="summary-secondary">
            <el-button :icon="RefreshLeft" :disabled="submitting" @click="handleReset">
              {{ isEdit ? '还原' : '重置' }}
            </el-button>
            <el-button :icon="Back" :disabled="submitting" @click="goList">返回列表</el-button>
          </div>
          <p class="summary-tip">
            拍卖订单一律只记交易、不扣库存；保存成功后自动回到「拍卖订单」，新单以「待发货」状态排在列表前面。
          </p>
        </aside>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import axios from 'axios'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Back, Check, CirclePlus, EditPen, RefreshLeft } from '@element-plus/icons-vue'
import {
  createAuctionOrderApi,
  getAuctionDictsApi,
  getAuctionOrderApi,
  updateAuctionOrderApi,
  type AuctionOrder,
  type AuctionOrderSaveParams
} from '@/api/auction'
import { getKeyCustomerOptionsApi, type KeyCustomerOption } from '@/api/customer'
import { pageProductsApi, type FigureProduct } from '@/api/product'
import { pageWarehousesApi, type Warehouse } from '@/api/warehouse'
import { areaLabelsOf, codesOfNames, joinAddress, loadAreaOptions, parseAddress, type AreaOption } from '@/utils/chinaArea'
import { getToken } from '@/utils/auth'
import { useUserStore } from '@/stores/user'
import { canMaintainSalesOrder } from '@/utils/role'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
/** 销售岗 + 主管级才能建 / 改拍卖单（与后端 requireWriter 同源；菜单与路由守卫也按它控制） */
const canWrite = computed(() => canMaintainSalesOrder(userStore.userInfo))

function goList() {
  router.push('/order/auction/list')
}

/** 路由 ?id= 存在即编辑模式；非法值按新增处理 */
const editingId = computed<number | null>(() => {
  const raw = route.query.id
  const text = Array.isArray(raw) ? raw[0] : raw
  if (!text) return null
  const n = Number(text)
  return Number.isFinite(n) && n > 0 ? n : null
})
const isEdit = computed(() => editingId.value !== null)

/* ==================== 字典（产品状态选项） ==================== */

const dictLoading = ref(false)
const conditionDict = ref<Record<string, string>>({})
const conditionOptions = computed(() =>
  Object.entries(conditionDict.value).map(([code, label]) => ({ code, label }))
)

async function loadDicts() {
  dictLoading.value = true
  try {
    const data = await getAuctionDictsApi()
    conditionDict.value = data.conditions || {}
  } catch {
    /* 成色字典加载失败不阻塞录单：成色可不选 */
  } finally {
    dictLoading.value = false
  }
}

/* ==================== 表单状态 ==================== */

const formRef = ref<FormInstance>()
const submitting = ref(false)
const loadingDetail = ref(false)
/** 编辑模式下已加载到的单据状态，非「待发货」时页面改为不可编辑提示 */
const loadedStatus = ref('')
const loadedStatusText = ref('')

const form = reactive({
  auctionNo: '',
  imageUrl: '',
  auctionSession: '',
  auctionTime: nowString(),
  productId: null as number | null,
  productName: '',
  productCode: '',
  secondHand: true,
  productStatuses: [] as string[],
  price: 0 as number | undefined,
  quantity: 1,
  customerId: null as number | null,
  customerName: '',
  customerPhone: '',
  warehouseId: null as number | null,
  areaCodes: [] as string[],
  addressDetail: '',
  remark: ''
})

/* ==================== 展示图片上传（复用商品图片上传接口 /api/product/upload） ==================== */

const imageUploading = ref(false)

function beforeImageUpload(file: File) {
  if (!file.type.startsWith('image/')) {
    ElMessage.error('只能上传图片文件')
    return false
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('图片不能超过 5MB')
    return false
  }
  return true
}

async function uploadImage(options: any) {
  const fd = new FormData()
  fd.append('file', options.file)
  imageUploading.value = true
  try {
    const resp = await axios.post('/api/product/upload', fd, {
      headers: { Authorization: `Bearer ${getToken() ?? ''}` }
    })
    const body = resp.data
    if (body && body.code === 200) {
      form.imageUrl = body.data
      options.onSuccess?.(body.data)
      ElMessage.success('图片上传成功')
    } else {
      options.onError?.(new Error(body?.message || '上传失败'))
      ElMessage.error(body?.message || '图片上传失败')
    }
  } catch (e: any) {
    options.onError?.(e)
    ElMessage.error(e?.response?.data?.message || '图片上传失败，请重试')
  } finally {
    imageUploading.value = false
  }
}

/* ==================== 发货地址（发货仓库） ==================== */

const warehouseOptions = ref<Warehouse[]>([])
const warehouseLoading = ref(false)
/** 编辑时原发货仓库可能已停用不在可选项里，补一条避免下拉只显示 id */
const legacyWarehouse = ref<Warehouse | null>(null)

const warehouseSelectOptions = computed(() => {
  const list = warehouseOptions.value
  const legacy = legacyWarehouse.value
  return legacy && !list.some((w) => w.id === legacy.id) ? [...list, legacy] : list
})

const selectedWarehouse = computed(
  () => warehouseSelectOptions.value.find((w) => w.id === form.warehouseId) || null
)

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
  formRef.value?.clearValidate(['customerName', 'customerPhone'])
}

/* ==================== 商品库下拉 ==================== */

const productLoading = ref(false)
const productOptions = ref<FigureProduct[]>([])

async function loadProductOptions() {
  productLoading.value = true
  try {
    const data = await pageProductsApi({ page: 1, size: 500, status: 1 })
    productOptions.value = data.records || []
  } catch {
    /* 加载失败不阻塞录单：拍品名称仍可手填 */
  } finally {
    productLoading.value = false
  }
}

/** 已选商品不在当前选项里（编辑历史单据 / 商品已停用）时补一条，避免下拉只显示 id */
const productSelectOptions = computed(() => {
  if (form.productId && !productOptions.value.some((p) => p.id === form.productId)) {
    return [
      {
        id: form.productId,
        name: form.productName || `商品 #${form.productId}`,
        code: form.productCode || null
      } as FigureProduct,
      ...productOptions.value
    ]
  }
  return productOptions.value
})

/** 选中商品后回填名称 / SKU；若还没上传展示图则带出商品首张已上传图片（跳过 blob: 临时地址） */
function handlePickProduct() {
  if (!form.productId) return
  const product = productSelectOptions.value.find((p) => p.id === form.productId)
  if (!product) return
  form.productName = product.name
  form.productCode = product.code || ''
  if (!form.imageUrl && Array.isArray(product.images)) {
    const first = product.images.find((u) => typeof u === 'string' && u.startsWith('/uploads/'))
    if (first) form.imageUrl = first
  }
  formRef.value?.clearValidate(['productName'])
}

/* ==================== 校验规则 ==================== */

const rules: FormRules = {
  auctionNo: [{ max: 40, message: '拍卖单号最多 40 个字符', trigger: 'blur' }],
  auctionSession: [{ max: 100, message: '直播场次最多 100 个字符', trigger: 'blur' }],
  auctionTime: [{ required: true, message: '请选择成交时间', trigger: 'change' }],
  productName: [
    { required: true, message: '请填写拍品名称', trigger: 'blur' },
    { max: 200, message: '拍品名称最多 200 个字符', trigger: 'blur' }
  ],
  productCode: [{ max: 50, message: 'SKU 最多 50 个字符', trigger: 'blur' }],
  price: [
    {
      validator: (_rule, value, callback) => {
        const n = Number(value)
        if (value === undefined || value === null || Number.isNaN(n) || n <= 0) {
          return callback(new Error('一口价必须大于 0'))
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  quantity: [
    {
      validator: (_rule, value, callback) => {
        const n = Number(value)
        if (!Number.isInteger(n) || n < 1) return callback(new Error('件数至少为 1'))
        callback()
      },
      trigger: 'change'
    }
  ],
  customerName: [
    {
      validator: (_rule, value, callback) => {
        const v = String(value || '').trim()
        if (!v && !form.customerId) return callback(new Error('请填写买家姓名或选择关联大客户'))
        if (v.length > 80) return callback(new Error('买家姓名最多 80 个字符'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  customerPhone: [
    {
      validator: (_rule, value, callback) => {
        const v = String(value || '').trim()
        if (v && !/^[0-9+\-\s]{6,30}$/.test(v)) return callback(new Error('电话格式不正确（数字 / + / - / 空格，6~30 位）'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  remark: [{ max: 500, message: '备注最多 500 个字符', trigger: 'blur' }]
}

// 选了大客户但姓名被清空时，重新校验一下姓名
watch(
  () => form.customerId,
  () => {
    if (formRef.value && form.customerName.trim()) formRef.value.clearValidate(['customerName'])
  }
)

/* ==================== 金额预览 ==================== */

const totalPreview = computed(() => {
  const price = Number(form.price) || 0
  const qty = Number(form.quantity) || 0
  return Math.max(0, Math.round(price * qty * 100) / 100)
})

const statusSummary = computed(() => {
  const labels = form.productStatuses.map((code) => conditionDict.value[code] || code)
  return labels.length ? labels.join('、') : '未选择'
})

/* ==================== 编辑回填 ==================== */

async function fillAddress(data: AuctionOrder) {
  const options = await ensureAreaOptions()
  if (!options.length) {
    form.areaCodes = []
    form.addressDetail = data.receiverAddress || data.addressDetail || ''
    return
  }
  if (data.province || data.city || data.district) {
    form.areaCodes = codesOfNames(options, [data.province, data.city, data.district])
    form.addressDetail = data.addressDetail || ''
    if (form.areaCodes.length === 0) {
      form.addressDetail = data.receiverAddress || data.addressDetail || ''
    }
    return
  }
  const parsed = parseAddress(data.receiverAddress, options)
  form.areaCodes = parsed?.codes || []
  form.addressDetail = parsed ? parsed.detail : data.receiverAddress || ''
}

function applyToForm(data: AuctionOrder) {
  form.auctionNo = data.auctionNo
  form.imageUrl = data.imageUrl || ''
  form.auctionSession = data.auctionSession || ''
  form.auctionTime = formatTime(data.auctionTime)
  form.productId = data.productId ?? null
  form.productName = data.productName || ''
  form.productCode = data.productCode || ''
  form.secondHand = data.secondHand !== false
  form.productStatuses = Array.isArray(data.productStatuses) ? [...data.productStatuses] : []
  form.price = Number(data.price) || 0
  form.quantity = Number(data.quantity) || 1
  form.customerId = data.customerId ?? null
  form.customerName = data.customerName || ''
  form.customerPhone = data.customerPhone || ''
  form.warehouseId = data.warehouseId ?? null
  if (data.warehouseId) {
    legacyWarehouse.value = {
      id: data.warehouseId,
      warehouseName: data.warehouseName || `仓库 #${data.warehouseId}`,
      warehouseAddress: data.warehouseAddress || ''
    } as Warehouse
  }
  form.remark = data.remark || ''
  void fillAddress(data)
  formRef.value?.clearValidate()
}

async function loadDetail(id: number) {
  loadingDetail.value = true
  try {
    const data = await getAuctionOrderApi(id)
    loadedStatus.value = data.status
    loadedStatusText.value = data.statusText || data.status
    if (data.customerId && !customerOptions.value.some((o) => o.id === data.customerId)) {
      const option: KeyCustomerOption = {
        id: data.customerId,
        name: data.customerName,
        phone: data.customerPhone
      }
      customerOptions.value = [option, ...customerOptions.value]
      customerCache.value[data.customerId] = option
    }
    if (data.status === 'P') {
      applyToForm(data)
    }
  } catch {
    loadedStatus.value = ''
  } finally {
    loadingDetail.value = false
  }
}

/* ==================== 重置 / 提交 ==================== */

function resetForm() {
  form.auctionNo = ''
  form.imageUrl = ''
  form.auctionSession = ''
  form.auctionTime = nowString()
  form.productId = null
  form.productName = ''
  form.productCode = ''
  form.secondHand = true
  form.productStatuses = []
  form.price = 0
  form.quantity = 1
  form.customerId = null
  form.customerName = ''
  form.customerPhone = ''
  form.warehouseId = defaultWarehouseId()
  form.areaCodes = []
  form.addressDetail = ''
  form.remark = ''
  legacyWarehouse.value = null
  formRef.value?.clearValidate()
}

function handleReset() {
  if (isEdit.value && editingId.value) {
    void loadDetail(editingId.value)
    ElMessage.info('已还原为保存前的内容')
    return
  }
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

  // 省市区拆成三段独立提交，完整地址由后端拼（口径唯一）
  const areaLabels = areaLabelsOf(form.areaCodes, areaOptions.value)
  const addressDetail = form.addressDetail.trim()

  const payload: AuctionOrderSaveParams = {
    auctionNo: form.auctionNo.trim() || undefined,
    imageUrl: form.imageUrl.trim() || null,
    auctionSession: form.auctionSession.trim() || undefined,
    auctionTime: form.auctionTime,
    productId: form.productId ?? null,
    productName: form.productName.trim(),
    productCode: form.productCode.trim() || undefined,
    secondHand: form.secondHand,
    productStatuses: [...form.productStatuses],
    price: Number(form.price) || 0,
    quantity: Number(form.quantity) || 1,
    customerId: form.customerId ?? undefined,
    customerName: form.customerName.trim() || undefined,
    customerPhone: form.customerPhone.trim() || undefined,
    warehouseId: form.warehouseId ?? undefined,
    province: areaLabels[0] || undefined,
    city: areaLabels[1] || undefined,
    district: areaLabels[2] || undefined,
    addressDetail: addressDetail || undefined,
    receiverAddress: addressPreview.value || undefined,
    remark: form.remark.trim() || undefined
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updateAuctionOrderApi(editingId.value, payload)
      ElMessage.success('保存成功')
    } else {
      await createAuctionOrderApi(payload)
      ElMessage.success('创建拍卖订单成功')
    }
    // 跳回列表：列表 onMounted 会重新拉取，新单以「待发货」排在最前
    await router.push('/order/auction/list')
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

/** 后端 LocalDateTime 是 ISO 串，回填到日期选择器时统一成 yyyy-MM-dd HH:mm:ss */
function formatTime(value?: string | null) {
  if (!value) return ''
  const text = value.replace('T', ' ')
  return text.length >= 19 ? text.slice(0, 19) : text
}

/** 当前时间字符串，作为成交时间默认值（格式与后端 @JsonFormat 一致） */
function nowString() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

onMounted(async () => {
  if (!canWrite.value) return
  void loadDicts()
  void ensureAreaOptions()
  void searchCustomers('')
  void loadProductOptions()
  await loadWarehouseOptions()
  if (isEdit.value && editingId.value) {
    await loadDetail(editingId.value)
  } else if (!form.warehouseId) {
    form.warehouseId = defaultWarehouseId()
  }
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

.form-tip {
  margin: -6px 0 6px 92px;
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.6;
}

/* 展示图片上传 */
.image-uploader {
  display: flex;
  align-items: flex-end;
  gap: 14px;
  flex-wrap: wrap;
}

.image-preview {
  flex: 0 0 auto;
  width: 78px;
  height: 78px;
  border-radius: 6px;
  border: 1px dashed #dcdfe6;
  overflow: hidden;
}

.image-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  color: #c0c4cc;
  background: #fafcff;
}

.image-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
}

.image-uploader .form-tip {
  flex: 1 1 100%;
  margin: 0;
}

.summary-thumb {
  display: inline-block;
  width: 44px;
  height: 44px;
  border-radius: 6px;
  border: 1px solid #eef1f6;
  vertical-align: middle;
  cursor: pointer;
}

.summary-empty {
  color: #a8abb2;
  font-size: 12px;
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

.remark-item {
  margin-bottom: 0;
}

/* 右侧摘要卡 */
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
