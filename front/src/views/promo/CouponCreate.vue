<!-- 优惠管理 → 创建优惠券（满减券 / 折扣券 + 配置发放对象，保存即创建并发放） -->
<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Ticket /></el-icon>
          创建优惠券
        </h2>
        <div class="head-actions">
          <el-button :icon="Back" @click="goList">返回优惠券列表</el-button>
        </div>
      </div>
      <p class="page-desc">
        配置优惠券规则并直接发放给客户：满减券（如满 100 减 20）或折扣券（如 9.5 折、最高优惠 30 元）。
        发放对象可选「指定客户」或预设「客群」，按人发放多张时每张券都有独立券码。
        保存即完成创建与发放，券规则与客户资料会做快照，已发出的券不可修改；发放记录与核销情况在「优惠券列表」查看。
        创建并发放限主管级及以上，查询全员开放。
      </p>

      <!-- 无权限直接输网址时兜底（路由守卫已先拦一道） -->
      <el-result
        v-if="!canManage"
        icon="warning"
        title="没有创建优惠券的权限"
        sub-title="只有主管级及以上可以创建并发放优惠券；销售专员可查看优惠券列表并办理核销。"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回优惠券列表</el-button>
        </template>
      </el-result>

      <div v-else class="create-layout">
        <!-- 左：表单 -->
        <div class="create-main">
          <el-form ref="formRef" :model="form" :rules="rules" label-width="112px" class="coupon-form">
            <div class="section-title">券面规则</div>

            <el-form-item label="券名称" prop="name">
              <el-input
                v-model="form.name"
                maxlength="80"
                show-word-limit
                placeholder="如：周年庆满100减20 / 会员9.5折券"
                class="coupon-name-input"
              />
            </el-form-item>

            <el-form-item label="券类型" prop="type">
              <el-radio-group v-model="form.type" class="coupon-type-group">
                <el-radio-button value="FULL_REDUCTION">满减券</el-radio-button>
                <el-radio-button value="DISCOUNT">折扣券</el-radio-button>
              </el-radio-group>
              <div class="form-tip inline-tip">
                {{
                  form.type === 'FULL_REDUCTION'
                    ? '满减券：订单金额达到门槛后立减固定金额，例如满 100 减 20。'
                    : '折扣券：按折扣率降价，优惠金额有封顶，例如 9.5 折、最高优惠 30 元。'
                }}
              </div>
            </el-form-item>

            <template v-if="form.type === 'FULL_REDUCTION'">
              <div class="form-grid">
                <el-form-item label="使用门槛" prop="thresholdAmount">
                  <el-input-number
                    v-model="form.thresholdAmount"
                    :min="0"
                    :precision="2"
                    :step="10"
                    :controls="false"
                    placeholder="满多少可用，0 表示无门槛"
                    class="threshold-input"
                    style="width: 100%"
                  />
                </el-form-item>
                <el-form-item label="满减金额" prop="reduceAmount">
                  <el-input-number
                    v-model="form.reduceAmount"
                    :min="0.01"
                    :precision="2"
                    :step="5"
                    :controls="false"
                    placeholder="满减优惠金额（元）"
                    class="reduce-input"
                    style="width: 100%"
                  />
                </el-form-item>
              </div>
              <div class="rule-preview">
                <span class="rule-preview-label">券面预览</span>
                <b class="rule-preview-text">{{ rulePreview }}</b>
                <span class="rule-preview-note">使用门槛填 0 表示无门槛立减</span>
              </div>
            </template>

            <template v-else>
              <div class="form-grid">
                <el-form-item label="折扣（折）" prop="discountZhe">
                  <el-input-number
                    v-model="form.discountZhe"
                    :min="1"
                    :max="9.9"
                    :precision="1"
                    :step="0.5"
                    :controls="false"
                    placeholder="如 9.5（九五折）"
                    class="discount-input"
                    style="width: 100%"
                  />
                </el-form-item>
                <el-form-item label="最高优惠" prop="maxDiscount">
                  <el-input-number
                    v-model="form.maxDiscount"
                    :min="0.01"
                    :precision="2"
                    :step="5"
                    :controls="false"
                    placeholder="优惠封顶金额（元）"
                    class="max-discount-input"
                    style="width: 100%"
                  />
                </el-form-item>
              </div>
              <div class="rule-preview">
                <span class="rule-preview-label">券面预览</span>
                <b class="rule-preview-text">{{ rulePreview }}</b>
                <span class="rule-preview-note">九五折请填 9.5；优惠金额不超过最高优惠</span>
              </div>
            </template>

            <div class="section-title">有效期</div>

            <el-form-item label="有效期类型" prop="validityType">
              <el-radio-group v-model="form.validityType" class="coupon-validity-group">
                <el-radio-button value="FIXED">固定时间</el-radio-button>
                <el-radio-button value="DAYS">发放后 N 天有效</el-radio-button>
              </el-radio-group>
            </el-form-item>

            <el-form-item v-if="form.validityType === 'FIXED'" label="有效期时间" prop="validRange">
              <el-date-picker
                v-model="form.validRange"
                type="datetimerange"
                :clearable="false"
                value-format="YYYY-MM-DDTHH:mm:ss"
                format="YYYY-MM-DD HH:mm"
                range-separator="至"
                start-placeholder="开始时间"
                end-placeholder="结束时间"
                class="valid-range-picker"
                style="width: 100%"
              />
              <div class="form-tip inline-tip">所有发出的券共用该起止时间；超过结束时间后自动显示为「已过期」。</div>
            </el-form-item>

            <el-form-item v-else label="有效天数" prop="validDays">
              <el-input-number
                v-model="form.validDays"
                :min="1"
                :max="3650"
                :precision="0"
                :step="1"
                :controls="false"
                class="valid-days-input"
                style="width: 220px"
              />
              <span class="unit-text">天</span>
              <div class="form-tip inline-tip">
                每张券从发放时刻起算，至「发放时间 + N 天」到期（现在发放即有效至 {{ daysPreview }}）。
              </div>
            </el-form-item>

            <div class="section-title">发放对象</div>

            <el-form-item label="发放方式" prop="targetType">
              <el-radio-group v-model="form.targetType" class="target-type-group">
                <el-radio-button value="USER">指定客户</el-radio-button>
                <el-radio-button value="GROUP">按客群</el-radio-button>
              </el-radio-group>
              <div class="form-tip inline-tip">
                {{
                  form.targetType === 'USER'
                    ? '从维护中的大客户里选择一个或多个，逐个发券。'
                    : '按预设客群规则批量圈定当前维护中的客户，发放时实时解析名单。'
                }}
              </div>
            </el-form-item>

            <template v-if="form.targetType === 'USER'">
              <el-form-item label="选择客户" prop="customerIds">
                <el-select
                  v-model="form.customerIds"
                  multiple
                  filterable
                  collapse-tags
                  collapse-tags-tooltip
                  :max-collapse-tags="3"
                  placeholder="搜索并选择客户（可多选）"
                  class="customer-select"
                  style="width: 100%"
                >
                  <el-option
                    v-for="c in customerOptions"
                    :key="c.id"
                    :label="c.phone ? `${c.name} · ${c.phone}` : c.name"
                    :value="c.id"
                  />
                </el-select>
                <div class="form-tip inline-tip">仅列出状态为「维护中」的大客户；已选 {{ form.customerIds.length }} 位。</div>
              </el-form-item>
            </template>

            <template v-else>
              <el-form-item label="选择客群" prop="groupCode">
                <el-select
                  v-model="form.groupCode"
                  placeholder="选择预设客群"
                  class="group-select"
                  style="width: 100%"
                >
                  <el-option
                    v-for="g in groups"
                    :key="g.code"
                    :label="`${g.name}（${g.customerCount} 人）`"
                    :value="g.code"
                  />
                </el-select>
                <div v-if="selectedGroup" class="group-detail">
                  <div class="group-detail-line">
                    <span class="group-desc">{{ selectedGroup.description }}</span>
                  </div>
                  <div class="group-detail-line">
                    <span class="group-count">命中 {{ selectedGroup.customerCount }} 位客户</span>
                    <span v-if="selectedGroup.sampleNames.length" class="group-samples">
                      如：{{ selectedGroup.sampleNames.join('、') }}{{ selectedGroup.customerCount > selectedGroup.sampleNames.length ? ' 等' : '' }}
                    </span>
                  </div>
                </div>
              </el-form-item>
            </template>

            <el-form-item label="每人发放张数" prop="perUserCount">
              <el-input-number
                v-model="form.perUserCount"
                :min="1"
                :max="99"
                :precision="0"
                :step="1"
                :controls="false"
                class="per-user-input"
                style="width: 220px"
              />
              <span class="unit-text">张 / 人</span>
              <div class="form-tip inline-tip">同一客户每张券都是独立券码，可在「优惠券列表」分别核销。</div>
            </el-form-item>

            <div class="section-title">备注</div>

            <el-form-item label="使用说明" prop="remark">
              <el-input
                v-model="form.remark"
                maxlength="255"
                placeholder="选填：如「周年庆专享，不与其他优惠同享」，会随券快照保存并在列表 / 详情显示"
                class="coupon-remark-input"
              />
            </el-form-item>
          </el-form>
        </div>

        <!-- 右：摘要 + 提交（滚动吸顶） -->
        <aside class="summary-panel">
          <div class="summary-title">优惠券摘要</div>
          <div class="summary-list">
            <div class="summary-row">
              <span class="summary-label">券名称</span>
              <span class="summary-value">{{ form.name.trim() || '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">券类型</span>
              <span class="summary-value">{{ typeText }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">优惠规则</span>
              <span class="summary-value">{{ rulePreview }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">使用门槛</span>
              <span class="summary-value">{{ thresholdText }}</span>
            </div>
            <div v-if="form.type === 'DISCOUNT'" class="summary-row">
              <span class="summary-label">最高优惠</span>
              <span class="summary-value">{{ maxDiscountText }}</span>
            </div>
            <div class="summary-divider"></div>
            <div class="summary-row">
              <span class="summary-label">有效期</span>
              <span class="summary-value">{{ validitySummary }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">发放对象</span>
              <span class="summary-value">{{ recipientSummary }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">每人张数</span>
              <span class="summary-value">{{ form.perUserCount ? `${form.perUserCount} 张` : '未填写' }}</span>
            </div>
          </div>

          <div class="summary-total">
            <span>本次发放</span>
            <b class="summary-count">{{ totalIssueCount }} 张</b>
          </div>

          <el-button
            type="primary"
            size="large"
            :icon="Check"
            :loading="submitting"
            class="summary-save submit-btn"
            @click="handleSubmit"
          >
            创建并发放
          </el-button>
          <div class="summary-secondary">
            <el-button :icon="RefreshLeft" :disabled="submitting" @click="handleReset">重置</el-button>
            <el-button :icon="Back" :disabled="submitting" @click="goList">返回列表</el-button>
          </div>
          <p class="summary-tip">
            保存后立即创建规则并向所选客户发券，规则与客户资料会做快照；已发出的券不可修改。
            单次最多发放 500 张。
          </p>
        </aside>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Back, Check, RefreshLeft, Ticket } from '@element-plus/icons-vue'
import { createCouponApi, getCouponGroupsApi, type CouponCreateParams, type CustomerGroup } from '@/api/promo'
import { getKeyCustomerOptionsApi, type KeyCustomerOption } from '@/api/customer'
import { useUserStore } from '@/stores/user'
import { canMaintainCoupon } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()
/** 创建并发放 / 作废限主管级及以上（与后端 CouponService 同源） */
const canManage = computed(() => canMaintainCoupon(userStore.userInfo))

function goList() {
  router.push('/promo/coupon/list')
}

/* ==================== 时间辅助 ==================== */

function pad(n: number): string {
  return String(n).padStart(2, '0')
}

/** 本地时间的 ISO LocalDateTime 字符串（不转 UTC，后端 LocalDateTime 直接接收） */
function toLocalIso(d: Date): string {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

function defaultValidRange(): [string, string] {
  const now = new Date()
  const start = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 0, 0, 0)
  const end = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 30, 23, 59, 59)
  return [toLocalIso(start), toLocalIso(end)]
}

function formatDateTime(value?: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}

/* ==================== 表单状态 ==================== */

type CouponTypeValue = 'FULL_REDUCTION' | 'DISCOUNT'
type ValidityTypeValue = 'FIXED' | 'DAYS'
type TargetTypeValue = 'USER' | 'GROUP'

interface CouponForm {
  name: string
  type: CouponTypeValue
  thresholdAmount: number | undefined
  reduceAmount: number | undefined
  /** 折扣（几折），如 9.5；提交时换算为 discountRate = 9.5 / 10 = 0.95 */
  discountZhe: number | undefined
  maxDiscount: number | undefined
  validityType: ValidityTypeValue
  validRange: [string, string]
  validDays: number | undefined
  targetType: TargetTypeValue
  customerIds: number[]
  groupCode: string
  perUserCount: number
  remark: string
}

function defaultForm(): CouponForm {
  return {
    name: '',
    type: 'FULL_REDUCTION',
    thresholdAmount: 100,
    reduceAmount: 20,
    discountZhe: 9.5,
    maxDiscount: 30,
    validityType: 'FIXED',
    validRange: defaultValidRange(),
    validDays: 30,
    targetType: 'USER',
    customerIds: [],
    groupCode: '',
    perUserCount: 1,
    remark: ''
  }
}

const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive<CouponForm>(defaultForm())

const customerOptions = ref<KeyCustomerOption[]>([])
const groups = ref<CustomerGroup[]>([])

function isBlankNumber(value: unknown): boolean {
  return value === null || value === undefined || value === '' || Number.isNaN(Number(value))
}

function plainNumber(value: number | undefined | null): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '0'
  return String(Number(Number(value).toFixed(2)))
}

const rules: FormRules = {
  name: [
    { required: true, message: '请填写券名称', trigger: 'blur' },
    { max: 80, message: '券名称最多 80 个字符', trigger: 'blur' }
  ],
  thresholdAmount: [
    {
      validator: (_rule, value, callback) => {
        if (form.type !== 'FULL_REDUCTION') return callback()
        if (isBlankNumber(value)) return callback(new Error('请填写使用门槛（无门槛填 0）'))
        if (Number(value) < 0) return callback(new Error('使用门槛不能为负数'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  reduceAmount: [
    {
      validator: (_rule, value, callback) => {
        if (form.type !== 'FULL_REDUCTION') return callback()
        if (isBlankNumber(value)) return callback(new Error('请填写满减金额'))
        const n = Number(value)
        if (n <= 0) return callback(new Error('满减金额必须大于 0'))
        const threshold = Number(form.thresholdAmount)
        if (Number.isFinite(threshold) && threshold > 0 && n >= threshold) {
          return callback(new Error('满减金额必须小于使用门槛金额'))
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  discountZhe: [
    {
      validator: (_rule, value, callback) => {
        if (form.type !== 'DISCOUNT') return callback()
        if (isBlankNumber(value)) return callback(new Error('请填写折扣（如 9.5 表示九五折）'))
        const n = Number(value)
        if (n < 1 || n > 9.9) return callback(new Error('折扣需在 1~9.9 折之间（如 9.5）'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  maxDiscount: [
    {
      validator: (_rule, value, callback) => {
        if (form.type !== 'DISCOUNT') return callback()
        if (isBlankNumber(value)) return callback(new Error('请填写最高优惠金额'))
        if (Number(value) <= 0) return callback(new Error('最高优惠金额必须大于 0'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  validRange: [
    {
      validator: (_rule, value, callback) => {
        if (form.validityType !== 'FIXED') return callback()
        if (!Array.isArray(value) || value.length !== 2 || !value[0] || !value[1]) {
          return callback(new Error('请选择有效期开始与结束时间'))
        }
        const start = new Date(value[0]).getTime()
        const end = new Date(value[1]).getTime()
        if (!(end > start)) return callback(new Error('有效期结束时间必须晚于开始时间'))
        if (!(end > Date.now())) return callback(new Error('有效期结束时间必须晚于当前时间'))
        callback()
      },
      trigger: 'change'
    }
  ],
  validDays: [
    {
      validator: (_rule, value, callback) => {
        if (form.validityType !== 'DAYS') return callback()
        if (isBlankNumber(value)) return callback(new Error('请填写有效天数'))
        const n = Number(value)
        if (!Number.isInteger(n) || n < 1 || n > 3650) {
          return callback(new Error('有效天数需为 1~3650 的整数'))
        }
        callback()
      },
      trigger: 'change'
    }
  ],
  customerIds: [
    {
      validator: (_rule, value, callback) => {
        if (form.targetType !== 'USER') return callback()
        if (!Array.isArray(value) || value.length === 0) return callback(new Error('请选择要发放的客户'))
        callback()
      },
      trigger: 'change'
    }
  ],
  groupCode: [
    {
      validator: (_rule, value, callback) => {
        if (form.targetType !== 'GROUP') return callback()
        if (!value) return callback(new Error('请选择客群'))
        callback()
      },
      trigger: 'change'
    }
  ],
  perUserCount: [
    {
      validator: (_rule, value, callback) => {
        if (isBlankNumber(value)) return callback(new Error('请填写每人发放张数'))
        const n = Number(value)
        if (!Number.isInteger(n) || n < 1 || n > 99) {
          return callback(new Error('每人发放张数需为 1~99 的整数'))
        }
        callback()
      },
      trigger: 'change'
    }
  ]
}

// 切换类型 / 有效期 / 发放方式后清掉隐藏字段的旧校验提示
watch(
  () => form.type,
  () => nextTick(() => formRef.value?.clearValidate(['thresholdAmount', 'reduceAmount', 'discountZhe', 'maxDiscount']))
)
watch(
  () => form.validityType,
  () => nextTick(() => formRef.value?.clearValidate(['validRange', 'validDays']))
)
watch(
  () => form.targetType,
  () => nextTick(() => formRef.value?.clearValidate(['customerIds', 'groupCode']))
)

/* ==================== 展示辅助 ==================== */

const selectedGroup = computed(() => groups.value.find((g) => g.code === form.groupCode) || null)

const typeText = computed(() => (form.type === 'FULL_REDUCTION' ? '满减券' : '折扣券'))

const rulePreview = computed(() => {
  if (form.type === 'FULL_REDUCTION') {
    if (isBlankNumber(form.reduceAmount)) return '待填写'
    const threshold = Number(form.thresholdAmount)
    if (!Number.isFinite(threshold) || threshold < 0) return '待填写'
    return threshold > 0
      ? `满${plainNumber(threshold)}减${plainNumber(form.reduceAmount)}`
      : `无门槛减${plainNumber(form.reduceAmount)}`
  }
  if (isBlankNumber(form.discountZhe) || isBlankNumber(form.maxDiscount)) return '待填写'
  return `${plainNumber(form.discountZhe)}折，最高优惠${plainNumber(form.maxDiscount)}元`
})

const thresholdText = computed(() => {
  if (form.type === 'DISCOUNT') return '无门槛'
  const threshold = Number(form.thresholdAmount)
  if (isBlankNumber(form.thresholdAmount) || threshold < 0) return '待填写'
  return threshold > 0 ? `满 ${plainNumber(threshold)} 元可用` : '无门槛'
})

const maxDiscountText = computed(() => {
  if (form.type !== 'DISCOUNT') return '—'
  return isBlankNumber(form.maxDiscount) ? '待填写' : `¥${plainNumber(form.maxDiscount)}`
})

const validitySummary = computed(() => {
  if (form.validityType === 'DAYS') {
    return isBlankNumber(form.validDays) ? '待填写' : `发放后 ${form.validDays} 天有效`
  }
  const [start, end] = form.validRange || []
  if (!start || !end) return '待填写'
  return `${formatDateTime(start)} 至 ${formatDateTime(end)}`
})

const daysPreview = computed(() => {
  const days = Number(form.validDays)
  if (!Number.isFinite(days) || days < 1) return '待填写'
  const d = new Date(Date.now() + days * 24 * 3600 * 1000)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
})

const recipientCount = computed(() => {
  if (form.targetType === 'USER') return form.customerIds.length
  return selectedGroup.value?.customerCount ?? 0
})

const totalIssueCount = computed(() => {
  const per = Number(form.perUserCount)
  if (!Number.isFinite(per) || per < 1) return 0
  return recipientCount.value * per
})

const recipientSummary = computed(() => {
  if (form.targetType === 'USER') {
    return form.customerIds.length > 0 ? `指定客户 ${form.customerIds.length} 位` : '待选择'
  }
  return selectedGroup.value
    ? `客群：${selectedGroup.value.name}（${selectedGroup.value.customerCount} 人）`
    : '待选择'
})

/* ==================== 提交 / 重置 ==================== */

async function handleSubmit() {
  if (submitting.value) return
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  const payload: CouponCreateParams = {
    name: form.name.trim(),
    type: form.type,
    thresholdAmount: form.type === 'FULL_REDUCTION' ? Number(form.thresholdAmount) : 0,
    reduceAmount: form.type === 'FULL_REDUCTION' ? Number(form.reduceAmount) : undefined,
    discountRate: form.type === 'DISCOUNT' ? Number((Number(form.discountZhe) / 10).toFixed(4)) : undefined,
    maxDiscount: form.type === 'DISCOUNT' ? Number(form.maxDiscount) : undefined,
    validityType: form.validityType,
    validStart: form.validityType === 'FIXED' ? form.validRange[0] : undefined,
    validEnd: form.validityType === 'FIXED' ? form.validRange[1] : undefined,
    validDays: form.validityType === 'DAYS' ? Number(form.validDays) : undefined,
    remark: form.remark.trim() || undefined,
    targetType: form.targetType,
    customerIds: form.targetType === 'USER' ? [...form.customerIds] : undefined,
    groupCode: form.targetType === 'GROUP' ? form.groupCode : undefined,
    perUserCount: Number(form.perUserCount)
  }

  submitting.value = true
  try {
    const res = await createCouponApi(payload)
    ElMessage.success(`创建成功，已向 ${res.customerCount} 位客户发放 ${res.issuedCount} 张优惠券`)
    await router.push({ path: '/promo/coupon/list', query: { couponId: String(res.couponId) } })
  } catch {
    /* 拦截器已提示具体错误 */
  } finally {
    submitting.value = false
  }
}

function handleReset() {
  Object.assign(form, defaultForm())
  nextTick(() => formRef.value?.clearValidate())
}

onMounted(async () => {
  if (!canManage.value) return
  try {
    const [opts, gs] = await Promise.all([getKeyCustomerOptionsApi(), getCouponGroupsApi()])
    customerOptions.value = opts
    groups.value = gs
  } catch {
    /* 拦截器已提示 */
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

.create-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: 20px;
  align-items: start;
}

.create-main {
  min-width: 0;
}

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

.inline-tip {
  margin: 4px 0 0;
}

.unit-text {
  margin-left: 8px;
  font-size: 13px;
  color: #606266;
}

.rule-preview {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 10px;
  margin: 0 0 14px 112px;
  padding: 10px 14px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
}

.rule-preview-label {
  font-size: 12px;
  color: #909399;
}

.rule-preview-text {
  font-size: 18px;
  font-weight: 700;
  color: #e6a23c;
  line-height: 1.2;
}

.rule-preview-note {
  font-size: 12px;
  color: #a8abb2;
}

.group-detail {
  width: 100%;
  margin-top: 8px;
  padding: 10px 12px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
  line-height: 1.7;
}

.group-detail-line {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
}

.group-desc {
  color: #606266;
}

.group-count {
  color: #409eff;
  font-weight: 600;
}

.group-samples {
  color: #909399;
}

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
  margin: 4px 0;
}

.summary-total {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed #e4e7ed;
  font-size: 13px;
  color: #303133;
}

.summary-count {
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

  .rule-preview {
    margin-left: 0;
  }
}
</style>
