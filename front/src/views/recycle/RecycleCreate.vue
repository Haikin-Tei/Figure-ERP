<!-- 回收系统 → 新增回收单（独立建单页；带 ?id= 时进入编辑，仅「待收货」可改） -->
<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon>
            <EditPen v-if="isEdit" />
            <CirclePlus v-else />
          </el-icon>
          {{ isEdit ? '编辑回收单' : '新增回收单' }}
        </h2>
        <div class="head-actions">
          <el-button :icon="Back" @click="goList">返回回收列表</el-button>
        </div>
      </div>
      <p class="page-desc">
        客户同意把闲置手办卖回工作室后，先建一张回收单占位：填客户、回收商品与报价（可不填）。
        建单后状态为「待收货」，客户寄出后在「二手商品回收列表」里补填快递并确认收货，
        验货通过再填最终收购价并打款。
      </p>

      <!-- 只读角色直接输网址进来时给明确提示（路由守卫已先拦一道，这是兜底） -->
      <el-result
        v-if="!canWrite"
        icon="warning"
        title="没有维护回收单的权限"
        sub-title="只有销售岗或主管级及以上可以建回收单，如需录单请联系主管。"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回回收列表</el-button>
        </template>
      </el-result>

      <!-- 编辑时单据已不是「待收货」：不允许改，给出明确原因 -->
      <el-result
        v-else-if="isEdit && loadedStatus && loadedStatus !== 'P'"
        icon="info"
        title="当前回收单不可编辑"
        :sub-title="`这张回收单当前是「${statusLabel(loadedStatus)}」，只有「待收货」可以编辑；货已收到请到列表里做验货处理。`"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回回收列表</el-button>
        </template>
      </el-result>

      <div v-else v-loading="loadingDetail" class="create-layout">
        <!-- 左：表单 -->
        <div class="create-main">
          <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
            <div class="section-title">回收单信息</div>

            <div class="form-grid">
              <el-form-item label="回收单号" prop="recycleNo">
                <el-input
                  v-model="form.recycleNo"
                  maxlength="40"
                  :disabled="isEdit"
                  placeholder="留空自动生成 RC+日期+序号"
                  class="recycle-no-input"
                />
              </el-form-item>
            </div>

            <div class="section-title">客户信息</div>

            <el-form-item label="选择客户">
              <div class="customer-link-row">
                <el-select
                  v-model="form.customerId"
                  class="customer-select"
                  filterable
                  remote
                  clearable
                  :remote-method="searchCustomers"
                  :loading="customerLoading"
                  placeholder="从大客户列表选择；散客可直接手填下方姓名与电话"
                  @change="onCustomerChange"
                >
                  <el-option
                    v-for="c in customerOptions"
                    :key="c.id"
                    :label="c.phone ? `${c.name} · ${c.phone}` : c.name"
                    :value="c.id"
                  />
                </el-select>
                <el-button
                  type="primary"
                  plain
                  :icon="Plus"
                  class="quick-customer-btn"
                  @click="openQuickCustomer"
                >
                  新增大客户
                </el-button>
              </div>
            </el-form-item>

            <div class="form-grid">
              <el-form-item label="客户姓名" prop="customerName">
                <el-input
                  v-model="form.customerName"
                  maxlength="80"
                  placeholder="如：沈亦舟（微信昵称也行）"
                  class="customer-name-input"
                />
              </el-form-item>
              <el-form-item label="客户电话" prop="customerPhone">
                <el-input v-model="form.customerPhone" maxlength="30" placeholder="方便联系 / 打款核对，可空" />
              </el-form-item>
            </div>
            <div class="form-tip">
              选择大客户后姓名与电话自动回填；新客户点「新增大客户」在右侧抽屉直接建档，保存后会自动关联并回填。
              散客不挂档案也可直接手填姓名与电话。
            </div>

            <div class="section-title">回收商品</div>

            <el-form-item label="商品名称" prop="itemName">
              <el-input
                v-model="form.itemName"
                maxlength="200"
                placeholder="如：初音未来 1/7 手办 日版初版（带特典）"
                class="item-name-input"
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
                  回收商品实拍图 / 官方图均可，用于列表快速辨认是哪一件；JPG / PNG / GIF / WEBP，单张不超过 5MB。
                </div>
              </div>
            </el-form-item>

            <div class="form-grid">
              <el-form-item label="成色" prop="itemCondition">
                <el-select
                  v-model="form.itemCondition"
                  class="condition-select"
                  placeholder="客户自述成色，可空"
                  clearable
                  style="width: 100%"
                >
                  <el-option v-for="(label, code) in dicts.conditions" :key="code" :label="label" :value="code" />
                </el-select>
              </el-form-item>
              <el-form-item label="回收件数" prop="quantity">
                <el-input-number
                  v-model="form.quantity"
                  :min="1"
                  :max="9999"
                  :precision="0"
                  :controls="false"
                  style="width: 100%"
                />
              </el-form-item>
            </div>

            <div class="form-grid">
              <el-form-item label="客户期望价" prop="expectedAmount">
                <el-input-number
                  v-model="form.expectedAmount"
                  :min="0"
                  :precision="2"
                  :step="10"
                  :controls="false"
                  placeholder="客户想卖多少（元），可空"
                  style="width: 100%"
                />
              </el-form-item>
              <el-form-item label="我方初估" prop="offerAmount">
                <el-input-number
                  v-model="form.offerAmount"
                  :min="0"
                  :precision="2"
                  :step="10"
                  :controls="false"
                  placeholder="初步报价（元），可空"
                  style="width: 100%"
                />
              </el-form-item>
            </div>
            <div class="form-tip">
              期望价 / 初估报价只是参考；最终成交金额在验货通过时填写，以「最终收购价」为准并作为打款金额。
            </div>

            <div class="section-title">寄回物流（可选，客户寄出后补填）</div>

            <div class="form-grid">
              <el-form-item label="快递公司" prop="expressCompany">
                <el-input v-model="form.expressCompany" maxlength="50" placeholder="如：顺丰速运" />
              </el-form-item>
              <el-form-item label="快递单号" prop="trackingNo">
                <el-input v-model="form.trackingNo" maxlength="60" placeholder="客户寄到工作室的运单号，可空" />
              </el-form-item>
            </div>
            <div class="form-tip">
              还没寄出时可以先空着；建单后在「二手商品回收列表」里点编辑补填，收到包裹再点「确认收货」。
            </div>

            <el-form-item label="备注" prop="remark" class="remark-item">
              <el-input
                v-model="form.remark"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                placeholder="如：客户说盒角有磕碰、要求寄回时加固包装"
              />
            </el-form-item>
          </el-form>
        </div>

        <!-- 右：回收单摘要 + 保存操作（滚动时吸顶） -->
        <aside class="summary-panel">
          <div class="summary-title">回收单摘要</div>
          <div class="summary-list">
            <div class="summary-row">
              <span class="summary-label">回收单号</span>
              <span class="summary-value">{{ isEdit ? form.recycleNo : form.recycleNo.trim() || '保存后自动生成' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">客户</span>
              <span class="summary-value">{{ form.customerName.trim() || '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">回收商品</span>
              <span class="summary-value">{{ form.itemName.trim() || '未填写' }}</span>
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
              <span class="summary-label">成色</span>
              <span class="summary-value">{{ conditionLabel }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">件数</span>
              <span class="summary-value">{{ Number(form.quantity) || 0 }} 件</span>
            </div>
          </div>

          <div class="summary-divider"></div>

          <div class="summary-row">
            <span class="summary-label">客户期望价</span>
            <span>{{ form.expectedAmount != null ? `¥${money(form.expectedAmount)}` : '—' }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">我方初估报价</span>
            <span>{{ form.offerAmount != null ? `¥${money(form.offerAmount)}` : '—' }}</span>
          </div>

          <div class="summary-total">
            <span>初估报价</span>
            <b class="summary-pay">{{ form.offerAmount != null ? `¥${money(form.offerAmount)}` : '待定' }}</b>
          </div>

          <el-button
            type="primary"
            size="large"
            :icon="Check"
            :loading="submitting"
            class="summary-save"
            @click="handleSubmit"
          >
            {{ isEdit ? '保存修改' : '保存回收单' }}
          </el-button>
          <div class="summary-secondary">
            <el-button :icon="RefreshLeft" :disabled="submitting" @click="handleReset">重置</el-button>
            <el-button :icon="Back" :disabled="submitting" @click="goList">返回列表</el-button>
          </div>
          <p class="summary-tip">
            {{ isEdit
              ? '只有「待收货」的回收单可以编辑；保存后回到回收列表。'
              : '保存后回到回收列表，新单状态为「待收货」；客户寄出后补填快递并确认收货，验货通过再填最终收购价并打款。' }}
          </p>
        </aside>
      </div>
    </div>

    <!-- 新增大客户抽屉：新客户先建档，保存后自动关联到本张回收单 -->
    <el-drawer
      v-model="quickCustomerVisible"
      title="新增大客户"
      size="560px"
      destroy-on-close
      @closed="resetQuickCustomer"
    >
      <div class="qc-tip">
        <el-icon><User /></el-icon>
        <span>
          录入后自动保存到「大客户目录维护」，并立即关联到本张回收单、回填客户姓名与电话。
          只有姓名必填，其余信息可先留空后续再补。
        </span>
      </div>
      <el-form
        ref="qcFormRef"
        :model="qcForm"
        :rules="qcRules"
        label-width="90px"
        class="qc-form"
      >
        <el-form-item label="客户姓名" prop="name">
          <el-input
            v-model="qcForm.name"
            maxlength="80"
            placeholder="如：沈亦舟（微信昵称也行）"
            class="qc-name-input"
          />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input
            v-model="qcForm.phone"
            maxlength="30"
            placeholder="选填，生日祝福与订单匹配用"
            class="qc-phone-input"
          />
        </el-form-item>

        <el-form-item label="生日" prop="birthday">
          <el-date-picker
            v-model="qcForm.birthday"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选填，填了才会进生日提醒"
            :disabled-date="disableFutureDate"
            class="qc-birthday-picker"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="所在地">
          <el-cascader
            v-model="qcForm.areaCodes"
            :options="areaOptions"
            :props="areaCascaderProps"
            :loading="areaLoading"
            placeholder="省 / 市 / 区"
            clearable
            filterable
            class="qc-area-cascader"
            style="width: 100%"
          />
        </el-form-item>

        <el-form-item label="详细地址" prop="address">
          <el-input
            v-model="qcForm.address"
            maxlength="200"
            placeholder="选填：街道 / 门牌，寄礼品用"
            class="qc-address-input"
          />
        </el-form-item>

        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="qcForm.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="选填：偏好、送礼习惯等"
            class="qc-remark-input"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <div class="qc-footer">
          <el-button class="qc-cancel-btn" @click="quickCustomerVisible = false">取消</el-button>
          <el-button
            type="primary"
            :icon="Check"
            :loading="qcSubmitting"
            class="qc-save-btn"
            @click="submitQuickCustomer"
          >
            保存并关联
          </el-button>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import axios from 'axios'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Back, Check, CirclePlus, EditPen, Plus, RefreshLeft, User } from '@element-plus/icons-vue'
import {
  createRecycleOrderApi,
  getRecycleOrderApi,
  getRecycleOrderDictsApi,
  updateRecycleOrderApi,
  type RecycleOrder,
  type RecycleOrderSaveParams
} from '@/api/recycle'
import {
  createKeyCustomerApi,
  getKeyCustomerOptionsApi,
  type KeyCustomerOption,
  type KeyCustomerSaveParams
} from '@/api/customer'
import { useUserStore } from '@/stores/user'
import { getToken } from '@/utils/auth'
import { canMaintainRecycle } from '@/utils/role'
import {
  areaCascaderProps,
  areaRegionOf,
  loadAreaOptions,
  type AreaOption
} from '@/utils/chinaArea'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
/** 销售岗 + 主管级才能建 / 改回收单（与后端 requireWriter 同源；菜单与路由守卫也按它控制） */
const canWrite = computed(() => canMaintainRecycle(userStore.userInfo))

function goList() {
  router.push('/recycle/list')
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

/* ==================== 字典（成色） ==================== */

const dicts = reactive({
  conditions: {} as Record<string, string>
})

async function loadDicts() {
  try {
    const data = await getRecycleOrderDictsApi()
    dicts.conditions = data.conditions || {}
  } catch {
    /* 成色字典加载失败不阻塞建单：仍可不选成色 */
  }
}

/** 状态中文：编辑模式下单据已非「待收货」时用于提示 */
function statusLabel(status: string): string {
  const map: Record<string, string> = {
    P: '待收货',
    R: '待验货',
    D: '已收购',
    J: '已退回',
    X: '已取消'
  }
  return map[status] || status
}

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

/** 选中大客户时带出姓名 / 电话；清空不动已填内容，避免误删手填数据 */
function onCustomerChange(id: number | null | undefined) {
  if (!id) return
  const c = customerCache.value[id] || customerOptions.value.find((x) => x.id === id)
  if (!c) return
  form.customerName = c.name
  form.customerPhone = c.phone || ''
  formRef.value?.clearValidate(['customerName', 'customerPhone'])
}

/* ==================== 新增大客户（右侧抽屉，新客户先建档再自动关联） ==================== */

const quickCustomerVisible = ref(false)
const qcSubmitting = ref(false)
const qcFormRef = ref<FormInstance>()

interface QuickCustomerForm {
  name: string
  phone: string
  birthday: string | null
  areaCodes: string[]
  address: string
  remark: string
}

function defaultQuickCustomer(): QuickCustomerForm {
  return {
    name: '',
    phone: '',
    birthday: null,
    areaCodes: [],
    address: '',
    remark: ''
  }
}

const qcForm = reactive<QuickCustomerForm>(defaultQuickCustomer())

const qcRules: FormRules = {
  name: [
    {
      validator: (_rule, value, callback) => {
        const v = String(value || '').trim()
        if (!v) return callback(new Error('请填写客户姓名'))
        if (v.length > 80) return callback(new Error('客户姓名最多 80 个字符'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  phone: [
    {
      validator: (_rule, value, callback) => {
        const v = String(value || '').trim()
        if (!v) return callback()
        if (!/^[0-9+\-\s]{6,30}$/.test(v)) callback(new Error('手机号只接受数字、空格、+ 和 -'))
        else callback()
      },
      trigger: 'blur'
    }
  ],
  address: [{ max: 200, message: '详细地址最多 200 个字符', trigger: 'blur' }],
  remark: [{ max: 500, message: '备注最多 500 个字符', trigger: 'blur' }]
}

/** 生日不能选未来（与「大客户目录维护」一致，后端也会拦） */
function disableFutureDate(date: Date): boolean {
  return date.getTime() > Date.now()
}

function resetQuickCustomer() {
  Object.assign(qcForm, defaultQuickCustomer())
  qcFormRef.value?.clearValidate()
}

/* 省市区三级联动：数据全站共用一份缓存，抽屉打开时加载 */
const areaOptions = ref<AreaOption[]>([])
const areaLoading = ref(false)
let areaRequest: Promise<AreaOption[]> | null = null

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

function openQuickCustomer() {
  resetQuickCustomer()
  void ensureAreaOptions()
  quickCustomerVisible.value = true
}

async function submitQuickCustomer() {
  const v = qcFormRef.value
  if (!v || qcSubmitting.value) return
  try {
    await v.validate()
  } catch {
    return
  }

  const region = areaRegionOf(qcForm.areaCodes, areaOptions.value)
  const payload: KeyCustomerSaveParams = {
    name: qcForm.name.trim(),
    phone: qcForm.phone.trim() || undefined,
    birthday: qcForm.birthday || null,
    province: region.province || undefined,
    city: region.city || undefined,
    district: region.district || undefined,
    address: qcForm.address.trim() || undefined,
    remark: qcForm.remark.trim() || undefined,
    status: 1
  }

  qcSubmitting.value = true
  try {
    const newId = await createKeyCustomerApi(payload)
    const created: KeyCustomerOption = {
      id: newId,
      name: payload.name,
      phone: payload.phone || null
    }
    // 让下拉立即认得这位新客户，再把回收单关联与姓名 / 电话一并填好
    customerCache.value[newId] = created
    if (!customerOptions.value.some((c) => c.id === newId)) {
      customerOptions.value = [created, ...customerOptions.value]
    }
    form.customerId = newId
    form.customerName = created.name
    form.customerPhone = created.phone || ''
    formRef.value?.clearValidate(['customerName', 'customerPhone'])
    quickCustomerVisible.value = false
    ElMessage.success('大客户已创建，并已关联到本张回收单')
  } catch {
    /* 错误提示由请求拦截器统一弹出（如重名 / 手机号重复），抽屉保持打开便于修改 */
  } finally {
    qcSubmitting.value = false
  }
}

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

/* ==================== 表单状态 ==================== */

const formRef = ref<FormInstance>()
const submitting = ref(false)
const loadingDetail = ref(false)
/** 编辑模式加载到的当前状态；非「待收货」时页面直接提示不可编辑 */
const loadedStatus = ref('')
/** 编辑模式加载到的原始数据，用于「重置」还原 */
const original = ref<RecycleOrder | null>(null)

function emptyForm() {
  return {
    recycleNo: '',
    imageUrl: '',
    customerId: null as number | null,
    customerName: '',
    customerPhone: '',
    itemName: '',
    itemCondition: '',
    quantity: 1,
    expectedAmount: undefined as number | undefined,
    offerAmount: undefined as number | undefined,
    expressCompany: '',
    trackingNo: '',
    remark: ''
  }
}

const form = reactive(emptyForm())

const conditionLabel = computed(() => {
  if (!form.itemCondition) return '未选'
  return dicts.conditions[form.itemCondition] || form.itemCondition
})

const rules: FormRules = {
  recycleNo: [{ max: 40, message: '回收单号最多 40 个字符', trigger: 'blur' }],
  customerName: [
    { required: true, message: '请填写客户姓名', trigger: 'blur' },
    { max: 80, message: '客户姓名最多 80 个字符', trigger: 'blur' }
  ],
  customerPhone: [
    {
      validator: (_rule, value, callback) => {
        const v = String(value || '').trim()
        if (!v) return callback()
        if (!/^[0-9+\-\s]{6,30}$/.test(v)) callback(new Error('客户电话只接受数字、空格、+ 和 -'))
        else callback()
      },
      trigger: 'blur'
    }
  ],
  itemName: [
    { required: true, message: '请填写回收商品名称', trigger: 'blur' },
    { max: 200, message: '回收商品名称最多 200 个字符', trigger: 'blur' }
  ],
  quantity: [{ required: true, message: '请填写回收件数', trigger: 'change' }],
  remark: [{ max: 500, message: '备注最多 500 个字符', trigger: 'blur' }]
}

/** 把回收单详情套回表单（编辑 / 重置共用） */
function applyToForm(data: RecycleOrder) {
  form.recycleNo = data.recycleNo || ''
  form.imageUrl = data.imageUrl || ''
  form.customerId = data.customerId ?? null
  form.customerName = data.customerName || ''
  form.customerPhone = data.customerPhone || ''
  form.itemName = data.itemName || ''
  form.itemCondition = data.itemCondition || ''
  form.quantity = data.quantity ?? 1
  form.expectedAmount = data.expectedAmount ?? undefined
  form.offerAmount = data.offerAmount ?? undefined
  form.expressCompany = data.expressCompany || ''
  form.trackingNo = data.trackingNo || ''
  form.remark = data.remark || ''
}

function resetBlank() {
  Object.assign(form, emptyForm())
  formRef.value?.clearValidate()
}

function handleReset() {
  if (isEdit.value && original.value) {
    applyToForm(original.value)
  } else {
    resetBlank()
  }
  formRef.value?.clearValidate()
  ElMessage.info('已重置表单')
}

async function loadDetail(id: number) {
  loadingDetail.value = true
  try {
    const data = await getRecycleOrderApi(id)
    original.value = data
    loadedStatus.value = data.status
    // 编辑时已关联的大客户可能不在「维护中」下拉里：补一条选项，避免下拉只显示 id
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

async function handleSubmit() {
  if (!formRef.value || !canWrite.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  const payload: RecycleOrderSaveParams = {
    recycleNo: isEdit.value ? undefined : form.recycleNo.trim() || undefined,
    imageUrl: form.imageUrl.trim() || null,
    customerId: form.customerId ?? undefined,
    customerName: form.customerName.trim(),
    customerPhone: form.customerPhone.trim() || undefined,
    itemName: form.itemName.trim(),
    itemCondition: form.itemCondition || undefined,
    quantity: Number(form.quantity) || 1,
    expectedAmount: form.expectedAmount ?? undefined,
    offerAmount: form.offerAmount ?? undefined,
    expressCompany: form.expressCompany.trim() || undefined,
    trackingNo: form.trackingNo.trim() || undefined,
    remark: form.remark.trim() || undefined
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updateRecycleOrderApi(editingId.value, payload)
      ElMessage.success('回收单已保存')
    } else {
      await createRecycleOrderApi(payload)
      ElMessage.success('新增回收单成功')
    }
    await router.push('/recycle/list')
  } catch {
    /* 错误提示由请求拦截器统一弹出 */
  } finally {
    submitting.value = false
  }
}

/* ==================== 展示辅助 ==================== */

function money(value?: number | null): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '—'
  return Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

onMounted(async () => {
  if (!canWrite.value) return
  void loadDicts()
  void searchCustomers('')
  if (editingId.value) {
    await loadDetail(editingId.value)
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

/* 建单页两栏布局：左表单 + 右摘要操作（右侧吸顶） */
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
  width: 100%;
  margin: -6px 0 14px;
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

.remark-item {
  margin-top: 18px;
  margin-bottom: 0;
}

/* 右侧回收单摘要卡 */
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
  color: #e6a23c;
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

/* 选择客户：下拉 + 「新增大客户」按钮 */
.customer-link-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.customer-link-row .customer-select {
  flex: 1 1 auto;
  min-width: 0;
}

.quick-customer-btn {
  flex: 0 0 auto;
}

/* 新增大客户抽屉 */
.qc-tip {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 16px;
  padding: 10px 12px;
  border: 1px solid #d9ecff;
  border-radius: 8px;
  background: #f0f7ff;
  font-size: 12px;
  color: #606266;
  line-height: 1.7;
}

.qc-tip .el-icon {
  flex: 0 0 auto;
  margin-top: 3px;
  color: #409eff;
}

.qc-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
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
