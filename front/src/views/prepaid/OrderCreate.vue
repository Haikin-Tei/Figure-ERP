<!-- 储值卡充值 → 客户购买储值卡（售卡下单页：选启用的模板 + 客户 + 购买时间，自动生成订单号与卡号） -->
<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><CreditCard /></el-icon>
          客户购买储值卡
        </h2>
        <div class="head-actions">
          <el-button :icon="Back" @click="goList">返回购买记录</el-button>
        </div>
      </div>
      <p class="page-desc">
        客户购买储值卡即生成一条售卡订单与一个卡号：金额、有效期、可延期月数按所选模板拍快照落库，
        到期时间由后端按「购买时间 + 有效期月数」计算（长期有效卡无到期日）。
        保存后可在「储值卡购买记录」里查看、申请一次延期或作废，并在「储值卡售后」办理消费登记、退货回退与退卡。
      </p>

      <!-- 只读角色直接输网址进来时给明确提示（路由守卫已先拦一道，这是兜底） -->
      <el-result
        v-if="!canWrite"
        icon="warning"
        title="没有售卡权限"
        sub-title="只有销售岗或主管级及以上可以录入售卡订单，如需售卡请联系主管。"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回购买记录</el-button>
        </template>
      </el-result>

      <div v-else v-loading="loadingOptions" class="create-layout">
        <!-- 左：表单 -->
        <div class="create-main">
          <el-alert
            v-if="!loadingOptions && templateOptions.length === 0"
            type="warning"
            :closable="false"
            show-icon
            class="no-template-tip"
            title="暂无启用中的储值卡模板"
          >
            <template #default>
              请先到「储值卡模板列表」新建并启用至少一个模板，才能为客户售卡。
              <el-button type="primary" link @click="goTemplates">去模板列表</el-button>
            </template>
          </el-alert>

          <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
            <div class="section-title">选择储值卡模板</div>

            <el-form-item label="储值卡模板" prop="templateId">
              <el-select
                v-model="form.templateId"
                placeholder="选择启用中的储值卡模板（充值档位）"
                class="order-template-select"
                filterable
                clearable
                style="width: 100%"
                @change="handleTemplateChange"
              >
                <el-option
                  v-for="t in templateOptions"
                  :key="t.id"
                  :label="templateLabel(t)"
                  :value="t.id"
                />
              </el-select>
            </el-form-item>

            <!-- 选中模板后的规则预览 -->
            <div v-if="selectedTemplate" class="tpl-preview">
              <div class="tpl-preview-grid">
                <div class="tpl-chip">
                  <span class="tpl-chip-label">客户实付</span>
                  <b class="tpl-chip-value">¥{{ money(selectedTemplate.payAmount) }}</b>
                </div>
                <div class="tpl-chip">
                  <span class="tpl-chip-label">赠送金额</span>
                  <b class="tpl-chip-value bonus">+¥{{ money(selectedTemplate.bonusAmount) }}</b>
                </div>
                <div class="tpl-chip">
                  <span class="tpl-chip-label">到账金额</span>
                  <b class="tpl-chip-value total">¥{{ money(selectedTemplate.totalAmount) }}</b>
                </div>
                <div class="tpl-chip">
                  <span class="tpl-chip-label">有效期</span>
                  <b class="tpl-chip-value">{{ selectedTemplate.validityText }}</b>
                </div>
              </div>
              <div class="tpl-preview-rule">
                延期规则：
                <span v-if="selectedTemplate.extendable">
                  每张卡可申请一次延期，顺延 {{ selectedTemplate.extendMonths }} 个月
                </span>
                <span v-else>不支持延期</span>
              </div>
            </div>
            <div v-else class="form-tip">
              只有「启用」的模板可以被选择；选中后会自动带出充值档位、到账金额与有效期规则。
            </div>

            <el-form-item label="购买时间" prop="buyTime">
              <el-date-picker
                v-model="form.buyTime"
                type="datetime"
                value-format="YYYY-MM-DD HH:mm:ss"
                format="YYYY-MM-DD HH:mm:ss"
                placeholder="选择购买时间"
                class="order-buy-time"
                style="width: 100%"
              />
            </el-form-item>
            <div class="order-expire-preview">
              <el-icon><Clock /></el-icon>
              <span>到期时间：{{ expirePreview }}</span>
            </div>
            <div class="form-tip">
              购买时间是有效期起算点，默认当前时间；到期时间由后端按模板有效期计算，长期有效卡无到期日。
            </div>

            <div class="section-title">客户信息</div>

            <el-form-item label="关联大客户">
              <div class="customer-link-row">
                <el-select
                  v-model="form.customerId"
                  class="customer-select"
                  filterable
                  remote
                  clearable
                  :remote-method="searchCustomers"
                  :loading="customerLoading"
                  placeholder="散客可不选；选中自动带出姓名与电话"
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
                <el-input
                  v-model="form.customerPhone"
                  maxlength="30"
                  placeholder="方便联系 / 售后核对，可空"
                />
              </el-form-item>
            </div>
            <div class="form-tip">
              关联大客户后姓名与电话自动回填；新客户点「新增大客户」在右侧抽屉直接建档，保存后会自动关联并回填。
              也可以直接改写成微信昵称，散客不挂档案也能售卡。
            </div>

            <div class="section-title">备注</div>

            <el-form-item label="订单备注" prop="remark">
              <el-input
                v-model="form.remark"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                placeholder="如：客户到店购买，已当面说明有效期与延期规则"
              />
            </el-form-item>
          </el-form>
        </div>

        <!-- 右：售卡摘要 + 保存操作（滚动时吸顶） -->
        <aside class="summary-panel">
          <div class="summary-title">售卡摘要</div>
          <div class="summary-list">
            <div class="summary-row">
              <span class="summary-label">储值卡模板</span>
              <span class="summary-value">{{ selectedTemplate?.name || '未选择' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">到账金额</span>
              <span class="summary-value">
                {{ selectedTemplate ? `¥${money(selectedTemplate.totalAmount)}` : '—' }}
              </span>
            </div>
            <div class="summary-row">
              <span class="summary-label">有效期</span>
              <span class="summary-value">{{ selectedTemplate?.validityText || '—' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">到期时间</span>
              <span class="summary-value">{{ expireTimeText }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">客户</span>
              <span class="summary-value">{{ form.customerName.trim() || '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">购买时间</span>
              <span class="summary-value">{{ form.buyTime || '未选择' }}</span>
            </div>
            <div class="summary-divider"></div>
            <div class="summary-row">
              <span class="summary-label">实付金额</span>
              <span class="summary-value">
                {{ selectedTemplate ? `¥${money(selectedTemplate.payAmount)}` : '—' }}
              </span>
            </div>
            <div class="summary-row">
              <span class="summary-label">赠送金额</span>
              <span class="summary-value">
                {{ selectedTemplate ? `¥${money(selectedTemplate.bonusAmount)}` : '—' }}
              </span>
            </div>
          </div>

          <div class="summary-total">
            <span>客户实付</span>
            <b class="summary-pay">{{ selectedTemplate ? `¥${money(selectedTemplate.payAmount)}` : '待选择' }}</b>
          </div>

          <el-button
            type="primary"
            size="large"
            :icon="Check"
            :loading="submitting"
            class="summary-save"
            @click="handleSubmit"
          >
            保存售卡订单
          </el-button>
          <div class="summary-secondary">
            <el-button :icon="RefreshLeft" :disabled="submitting" @click="handleReset">重置</el-button>
            <el-button :icon="Back" :disabled="submitting" @click="goList">返回记录</el-button>
          </div>
          <p class="summary-tip">
            保存后生成售卡订单号与卡号，状态为「生效中」（长期卡为「长期有效」）；
            每张卡可在购买记录里申请一次延期，作废后不可恢复。
          </p>
        </aside>
      </div>
    </div>

    <!-- 新增大客户抽屉：新客户先建档，保存后自动关联到本张售卡订单 -->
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
          录入后自动保存到「大客户目录维护」，并立即关联到本张售卡订单、回填客户姓名与电话。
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
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Back, Check, Clock, CreditCard, Plus, RefreshLeft, User } from '@element-plus/icons-vue'
import {
  createPrepaidOrderApi,
  getPrepaidTemplateOptionsApi,
  type PrepaidOrderCreateParams,
  type PrepaidTemplateOption
} from '@/api/prepaid'
import {
  createKeyCustomerApi,
  getKeyCustomerOptionsApi,
  type KeyCustomerOption,
  type KeyCustomerSaveParams
} from '@/api/customer'
import { useUserStore } from '@/stores/user'
import { canMaintainPrepaidOrder } from '@/utils/role'
import {
  areaCascaderProps,
  areaRegionOf,
  loadAreaOptions,
  type AreaOption
} from '@/utils/chinaArea'

const router = useRouter()
const userStore = useUserStore()
/** 售卡限销售岗 + 主管级及以上（与后端 requireWriter 同源） */
const canWrite = computed(() => canMaintainPrepaidOrder(userStore.userInfo))

function goList() {
  router.push('/prepaid/order/list')
}

function goTemplates() {
  router.push('/prepaid/template/list')
}

/* ==================== 工具 ==================== */

function pad2(n: number): string {
  return String(n).padStart(2, '0')
}

function formatDateTime(d: Date): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}`
}

/** 当前时间 yyyy-MM-dd HH:mm:ss（购买时间默认值） */
function nowString(): string {
  const d = new Date()
  return `${formatDateTime(d)}:${pad2(d.getSeconds())}`
}

/** 解析 yyyy-MM-dd HH:mm:ss（用 / 连接兼容各浏览器） */
function parseDateTime(text: string): Date | null {
  if (!text) return null
  const d = new Date(text.replace(/-/g, '/'))
  return Number.isNaN(d.getTime()) ? null : d
}

/** 加 N 个月（月末对齐：1 月 31 日 + 1 个月 = 2 月最后一天，与后端 plusMonths 一致） */
function addMonths(d: Date, months: number): Date {
  const target = new Date(d.getTime())
  const day = target.getDate()
  target.setDate(1)
  target.setMonth(target.getMonth() + months)
  const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate()
  target.setDate(Math.min(day, lastDay))
  return target
}

/* ==================== 模板下拉 ==================== */

const loadingOptions = ref(false)
const templateOptions = ref<PrepaidTemplateOption[]>([])

async function loadTemplateOptions() {
  loadingOptions.value = true
  try {
    templateOptions.value = await getPrepaidTemplateOptionsApi(false)
  } catch {
    templateOptions.value = []
  } finally {
    loadingOptions.value = false
  }
}

function templateLabel(t: PrepaidTemplateOption): string {
  return `${t.name} · 到账 ¥${money(t.totalAmount)} · ${t.validityText}`
}

const selectedTemplate = computed<PrepaidTemplateOption | null>(
  () => templateOptions.value.find((t) => t.id === form.templateId) || null
)

function handleTemplateChange() {
  formRef.value?.clearValidate('templateId')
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
    // 让下拉立即认得这位新客户，再把订单关联与姓名 / 电话一并填好
    customerCache.value[newId] = created
    if (!customerOptions.value.some((c) => c.id === newId)) {
      customerOptions.value = [created, ...customerOptions.value]
    }
    form.customerId = newId
    form.customerName = created.name
    form.customerPhone = created.phone || ''
    formRef.value?.clearValidate(['customerName', 'customerPhone'])
    quickCustomerVisible.value = false
    ElMessage.success('大客户已创建，并已关联到本张售卡订单')
  } catch {
    /* 错误提示由请求拦截器统一弹出（如重名 / 手机号重复），抽屉保持打开便于修改 */
  } finally {
    qcSubmitting.value = false
  }
}

/* ==================== 表单 ==================== */

interface OrderForm {
  templateId: number | null
  customerId: number | null
  customerName: string
  customerPhone: string
  buyTime: string
  remark: string
}

function defaultForm(): OrderForm {
  return {
    templateId: null,
    customerId: null,
    customerName: '',
    customerPhone: '',
    buyTime: nowString(),
    remark: ''
  }
}

const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<OrderForm>(defaultForm())

/** 到期时间预览：按选中模板的快照规则 + 购买时间实时计算，最终以后端落库为准 */
const expirePreview = computed(() => {
  const tpl = selectedTemplate.value
  if (!tpl) return '选择模板后按购买时间自动计算'
  if (tpl.longTerm) return '长期有效，无到期日'
  const base = parseDateTime(form.buyTime)
  if (!base) return '请先选择购买时间'
  return `${formatDateTime(addMonths(base, tpl.validityMonths || 0))} 到期（${tpl.validityText}）`
})

const expireTimeText = computed(() => {
  const tpl = selectedTemplate.value
  if (!tpl) return '—'
  if (tpl.longTerm) return '长期有效'
  const base = parseDateTime(form.buyTime)
  if (!base) return '请选择购买时间'
  return formatDateTime(addMonths(base, tpl.validityMonths || 0))
})

const rules: FormRules = {
  templateId: [
    {
      validator: (_rule, value, callback) => {
        if (value === null || value === undefined || value === '') {
          return callback(new Error('请选择储值卡模板'))
        }
        callback()
      },
      trigger: 'change'
    }
  ],
  buyTime: [{ required: true, message: '请选择购买时间', trigger: 'change' }],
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
  remark: [{ max: 500, message: '备注最多 500 个字符', trigger: 'blur' }]
}

function handleReset() {
  Object.assign(form, defaultForm())
  formRef.value?.clearValidate()
  ElMessage.info('已重置表单')
}

async function handleSubmit() {
  if (!formRef.value || !canWrite.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  const payload: PrepaidOrderCreateParams = {
    templateId: Number(form.templateId),
    customerId: form.customerId ?? undefined,
    customerName: form.customerName.trim(),
    customerPhone: form.customerPhone.trim() || undefined,
    buyTime: form.buyTime,
    remark: form.remark.trim() || undefined
  }

  submitting.value = true
  try {
    await createPrepaidOrderApi(payload)
    ElMessage.success('售卡成功')
    await router.push('/prepaid/order/list')
  } catch {
    /* 错误提示由请求拦截器统一弹出 */
  } finally {
    submitting.value = false
  }
}

/* ==================== 展示辅助 ==================== */

function money(value?: number | null): string {
  const n = Number(value)
  if (value === null || value === undefined || Number.isNaN(n)) return '0.00'
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

onMounted(async () => {
  if (!canWrite.value) return
  void searchCustomers('')
  await loadTemplateOptions()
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

.no-template-tip {
  margin-bottom: 16px;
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

/* 模板规则预览卡 */
.tpl-preview {
  margin: 0 0 16px 110px;
  padding: 12px 14px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
}

.tpl-preview-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}

.tpl-chip {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.tpl-chip-label {
  font-size: 12px;
  color: #909399;
}

.tpl-chip-value {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
  font-variant-numeric: tabular-nums;
}

.tpl-chip-value.bonus {
  color: #67c23a;
}

.tpl-chip-value.total {
  color: #e6a23c;
}

.tpl-preview-rule {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed #e4e7ed;
  font-size: 12px;
  color: #606266;
  line-height: 1.6;
}

/* 到期时间预览条 */
.order-expire-preview {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: -6px 0 10px 110px;
  font-size: 13px;
  color: #409eff;
  line-height: 1.6;
}

/* 右侧售卡摘要卡 */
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

/* 关联大客户：下拉 + 「新增大客户」按钮 */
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

  .tpl-preview,
  .order-expire-preview {
    margin-left: 0;
  }

  .tpl-preview-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
