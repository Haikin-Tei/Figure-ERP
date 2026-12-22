<!-- 储值卡充值 → 新增储值卡模板（独立建 / 编辑页；带 ?id= 时进入编辑） -->
<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon>
            <EditPen v-if="isEdit" />
            <CirclePlus v-else />
          </el-icon>
          {{ isEdit ? '编辑储值卡模板' : '新增储值卡模板' }}
        </h2>
        <div class="head-actions">
          <el-button :icon="Back" @click="goList">返回模板列表</el-button>
        </div>
      </div>
      <p class="page-desc">
        配置一种储值卡充值档位：充值多少、赠送多少、有效期多久（固定月数或长期有效），
        以及每张售出的卡可申请一次延期时顺延几个月。保存后模板默认「启用」，即可在「客户购买储值卡」里选择。
      </p>

      <!-- 只读角色直接输网址进来时给明确提示（路由守卫已先拦一道，这是兜底） -->
      <el-result
        v-if="!canManage"
        icon="warning"
        title="没有维护储值卡模板的权限"
        sub-title="只有主管级及以上可以新建 / 编辑储值卡模板，如需调整档位请联系主管。"
      >
        <template #extra>
          <el-button type="primary" @click="goList">返回模板列表</el-button>
        </template>
      </el-result>

      <div v-else v-loading="loadingDetail" class="create-layout">
        <!-- 左：表单 -->
        <div class="create-main">
          <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
            <div class="section-title">卡面规则</div>

            <el-form-item label="模板名称" prop="name">
              <el-input
                v-model="form.name"
                maxlength="80"
                placeholder="如：充500送100 · 周年庆卡"
                class="tpl-name-input"
              />
            </el-form-item>

            <div class="form-grid">
              <el-form-item label="充值金额" prop="payAmount">
                <el-input-number
                  v-model="form.payAmount"
                  :min="0"
                  :precision="2"
                  :step="50"
                  :controls="false"
                  placeholder="客户实付金额（元）"
                  class="tpl-pay-input"
                  style="width: 100%"
                />
              </el-form-item>
              <el-form-item label="赠送金额" prop="bonusAmount">
                <el-input-number
                  v-model="form.bonusAmount"
                  :min="0"
                  :precision="2"
                  :step="10"
                  :controls="false"
                  placeholder="额外赠送（元），不赠送填 0"
                  class="tpl-bonus-input"
                  style="width: 100%"
                />
              </el-form-item>
            </div>
            <div class="tpl-total-preview">
              <span class="tpl-total-label">客户到账金额</span>
              <b class="tpl-total-value">¥{{ money(totalAmount) }}</b>
              <span class="tpl-total-formula">
                充值 ¥{{ money(form.payAmount) }} + 赠送 ¥{{ money(form.bonusAmount) }}
              </span>
            </div>
            <div class="form-tip">
              到账金额 = 充值金额 + 赠送金额，由后端按同一公式计算并落库为售卡快照，前端不单独提交。
            </div>

            <div class="section-title">有效期与延期</div>

            <el-form-item label="有效期类型" prop="validityType">
              <el-radio-group
                v-model="form.validityType"
                class="tpl-validity-type"
                @change="handleValidityTypeChange"
              >
                <el-radio value="fixed">固定有效期（按月）</el-radio>
                <el-radio value="longTerm">长期有效</el-radio>
              </el-radio-group>
              <div class="form-tip inline-tip">
                {{
                  form.validityType === 'longTerm'
                    ? '长期有效：不受时间限制，没有到期日，也不需要延期。'
                    : '自客户购买时间起算，到期后卡自动变为「已过期」。'
                }}
              </div>
            </el-form-item>

            <div class="form-grid">
              <el-form-item v-if="form.validityType === 'fixed'" label="有效期（月）" prop="validityMonths">
                <el-input-number
                  v-model="form.validityMonths"
                  :min="1"
                  :max="600"
                  :precision="0"
                  :controls="false"
                  placeholder="如：24（两年）"
                  class="tpl-validity-input"
                  style="width: 100%"
                />
              </el-form-item>
              <el-form-item label="可延期月数" prop="extendMonths">
                <el-input-number
                  v-model="form.extendMonths"
                  :min="0"
                  :max="120"
                  :precision="0"
                  :controls="false"
                  :disabled="form.validityType === 'longTerm'"
                  placeholder="0 表示不支持延期"
                  class="tpl-extend-input"
                  style="width: 100%"
                />
              </el-form-item>
            </div>
            <div class="form-tip">
              可延期月数：每张售出的卡可申请一次延期，延期时到期时间顺延 N 个月；填 0 表示不支持延期。
              长期有效的卡没有到期日，不支持延期。
            </div>

            <div class="section-title">备注</div>

            <el-form-item label="模板备注" prop="remark">
              <el-input
                v-model="form.remark"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                placeholder="使用说明、活动备注等（如：周年庆活动专享，不与其他优惠同享）"
              />
            </el-form-item>
          </el-form>
        </div>

        <!-- 右：模板摘要 + 保存操作（滚动时吸顶） -->
        <aside class="summary-panel">
          <div class="summary-title">模板摘要</div>
          <div class="summary-list">
            <div class="summary-row">
              <span class="summary-label">模板名称</span>
              <span class="summary-value">{{ form.name.trim() || '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">充值金额</span>
              <span class="summary-value">{{ form.payAmount != null ? `¥${money(form.payAmount)}` : '未填写' }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">赠送金额</span>
              <span class="summary-value">{{ form.bonusAmount != null ? `¥${money(form.bonusAmount)}` : '未填写' }}</span>
            </div>
            <div class="summary-divider"></div>
            <div class="summary-row">
              <span class="summary-label">有效期</span>
              <span class="summary-value">{{ validityText }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">延期规则</span>
              <span class="summary-value">{{ extendText }}</span>
            </div>
            <div class="summary-row">
              <span class="summary-label">保存后状态</span>
              <span class="summary-value">{{ isEdit ? '保持当前启停状态' : '启用' }}</span>
            </div>
          </div>

          <div class="summary-total">
            <span>到账金额</span>
            <b class="summary-pay">¥{{ money(totalAmount) }}</b>
          </div>

          <el-button
            type="primary"
            size="large"
            :icon="Check"
            :loading="submitting"
            class="summary-save"
            @click="handleSubmit"
          >
            {{ isEdit ? '保存修改' : '保存模板' }}
          </el-button>
          <div class="summary-secondary">
            <el-button :icon="RefreshLeft" :disabled="submitting" @click="handleReset">重置</el-button>
            <el-button :icon="Back" :disabled="submitting" @click="goList">返回列表</el-button>
          </div>
          <p class="summary-tip">
            {{
              isEdit
                ? '保存只影响之后新卖出的卡，已售出的卡仍按售卡时快照执行；保存后回到模板列表。'
                : '保存后模板立即启用并回到模板列表；已有售卡记录的模板不能删除，可停用。'
            }}
          </p>
        </aside>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Back, Check, CirclePlus, EditPen, RefreshLeft } from '@element-plus/icons-vue'
import {
  createPrepaidTemplateApi,
  getPrepaidTemplateApi,
  updatePrepaidTemplateApi,
  type PrepaidTemplate,
  type PrepaidTemplateSaveParams
} from '@/api/prepaid'
import { useUserStore } from '@/stores/user'
import { canMaintainPrepaidTemplate } from '@/utils/role'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
/** 模板维护限主管级及以上（与后端 requireManager 同源） */
const canManage = computed(() => canMaintainPrepaidTemplate(userStore.userInfo))

function goList() {
  router.push('/prepaid/template/list')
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

/* ==================== 表单状态 ==================== */

interface TemplateForm {
  name: string
  payAmount: number | undefined
  bonusAmount: number | undefined
  /** fixed 固定月数 / longTerm 长期有效（不落库，提交时转成 validityMonths = null） */
  validityType: 'fixed' | 'longTerm'
  validityMonths: number | undefined
  extendMonths: number | undefined
  remark: string
}

function defaultForm(): TemplateForm {
  return {
    name: '',
    payAmount: undefined,
    bonusAmount: 0,
    validityType: 'fixed',
    validityMonths: 24,
    extendMonths: 3,
    remark: ''
  }
}

const formRef = ref<FormInstance>()
const submitting = ref(false)
const loadingDetail = ref(false)
/** 编辑模式加载到的原始数据，用于「重置」还原 */
const original = ref<PrepaidTemplate | null>(null)
const form = reactive<TemplateForm>(defaultForm())

const totalAmount = computed(() => Number(form.payAmount || 0) + Number(form.bonusAmount || 0))

const validityText = computed(() => {
  if (form.validityType === 'longTerm') return '长期有效'
  const months = Number(form.validityMonths)
  return Number.isFinite(months) && months > 0 ? `${months} 个月` : '待填写'
})

const extendText = computed(() => {
  if (form.validityType === 'longTerm') return '不支持延期'
  const months = Number(form.extendMonths)
  return Number.isFinite(months) && months > 0 ? `可延期 ${months} 个月（限 1 次）` : '不支持延期'
})

function isBlankNumber(value: unknown): boolean {
  return value === null || value === undefined || value === '' || Number.isNaN(Number(value))
}

const rules: FormRules = {
  name: [
    { required: true, message: '请填写模板名称', trigger: 'blur' },
    { max: 80, message: '模板名称最多 80 个字符', trigger: 'blur' }
  ],
  payAmount: [
    {
      validator: (_rule, value, callback) => {
        if (isBlankNumber(value)) return callback(new Error('请填写充值金额'))
        if (Number(value) <= 0) return callback(new Error('充值金额必须大于 0'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  bonusAmount: [
    {
      validator: (_rule, value, callback) => {
        if (isBlankNumber(value)) return callback(new Error('请填写赠送金额（不赠送填 0）'))
        if (Number(value) < 0) return callback(new Error('赠送金额不能为负数'))
        callback()
      },
      trigger: 'blur'
    }
  ],
  validityMonths: [
    {
      validator: (_rule, value, callback) => {
        if (form.validityType === 'longTerm') return callback()
        if (isBlankNumber(value)) return callback(new Error('请填写有效期月数'))
        const n = Number(value)
        if (!Number.isInteger(n) || n < 1 || n > 600) {
          return callback(new Error('有效期月数需为 1~600 的整数'))
        }
        callback()
      },
      trigger: 'change'
    }
  ],
  extendMonths: [
    {
      validator: (_rule, value, callback) => {
        if (form.validityType === 'longTerm') return callback()
        if (isBlankNumber(value)) return callback(new Error('请填写可延期月数（不支持延期填 0）'))
        const n = Number(value)
        if (!Number.isInteger(n) || n < 0 || n > 120) {
          return callback(new Error('可延期月数需为 0~120 的整数'))
        }
        callback()
      },
      trigger: 'change'
    }
  ],
  remark: [{ max: 500, message: '备注最多 500 个字符', trigger: 'blur' }]
}

/** 切换有效期类型：改为长期有效时把可延期月数归零；切回固定有效期时恢复默认 3 个月（若为 0） */
function handleValidityTypeChange() {
  if (form.validityType === 'longTerm') {
    form.extendMonths = 0
  } else if (form.extendMonths == null || form.extendMonths === 0) {
    form.extendMonths = 3
  }
  formRef.value?.clearValidate(['validityMonths', 'extendMonths'])
}

function applyToForm(data: PrepaidTemplate) {
  form.name = data.name || ''
  form.payAmount = data.payAmount ?? undefined
  form.bonusAmount = data.bonusAmount ?? 0
  form.validityType = data.validityMonths == null ? 'longTerm' : 'fixed'
  form.validityMonths = data.validityMonths ?? 24
  form.extendMonths = data.extendMonths ?? 0
  form.remark = data.remark || ''
}

function resetBlank() {
  Object.assign(form, defaultForm())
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
    const data = await getPrepaidTemplateApi(id)
    original.value = data
    applyToForm(data)
  } catch {
    /* 拦截器已提示；加载失败时保持新建表单，用户可返回列表 */
  } finally {
    loadingDetail.value = false
  }
}

async function handleSubmit() {
  if (!formRef.value || !canManage.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  const payload: PrepaidTemplateSaveParams = {
    name: form.name.trim(),
    payAmount: Number(form.payAmount),
    bonusAmount: Number(form.bonusAmount ?? 0),
    validityMonths: form.validityType === 'longTerm' ? null : Number(form.validityMonths),
    extendMonths: form.validityType === 'longTerm' ? 0 : Number(form.extendMonths ?? 0),
    remark: form.remark.trim() || undefined
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updatePrepaidTemplateApi(editingId.value, payload)
      ElMessage.success('模板已保存')
    } else {
      await createPrepaidTemplateApi(payload)
      ElMessage.success('新增储值卡模板成功')
    }
    await router.push('/prepaid/template/list')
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
  if (!canManage.value) return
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

.inline-tip {
  margin: 4px 0 0;
}

/* 到账金额预览条 */
.tpl-total-preview {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 10px;
  margin: 0 0 10px 110px;
  padding: 10px 14px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
}

.tpl-total-label {
  font-size: 13px;
  color: #606266;
}

.tpl-total-value {
  font-size: 22px;
  font-weight: 700;
  color: #e6a23c;
  line-height: 1.1;
}

.tpl-total-formula {
  font-size: 12px;
  color: #909399;
}

/* 右侧模板摘要卡 */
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

  .tpl-total-preview {
    margin-left: 0;
  }
}
</style>
