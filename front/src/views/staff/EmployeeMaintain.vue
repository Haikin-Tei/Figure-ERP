<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Delete, Document, Edit, Key, Plus, Refresh, Search, UserFilled } from '@element-plus/icons-vue'
import {
  approveUserChangeApi,
  cancelUserChangeApi,
  createUserApi,
  deleteUserApi,
  getUserChangeApi,
  getUserChangeDictsApi,
  pageUserChangesApi,
  pageUsersApi,
  resetUserPasswordApi,
  submitUserChangeApi,
  updateUserApi,
  updateUserStatusApi,
  type UserChangeQueryParams,
  type UserChangeVO,
  type UserQueryParams
} from '@/api/user'
import type { UserInfo } from '@/api/auth'
import { useUserStore } from '@/stores/user'
import {
  canEditUserDirect,
  canViewUserChanges,
  canViewUserPrivacy,
  isAdminRole,
  isHrStaffRole
} from '@/utils/role'
import { formatTime, roleTagType, useUserDict } from './useUserDict'

const userStore = useUserStore()
const { roles, roleGroups, statuses, loadDicts } = useUserDict()

/** 管理级：新增 / 删除 / 重置密码 / 看身份证明文 */
const canManage = computed(() => isAdminRole(userStore.userInfo))
/** 管理级 + 人事主管：可以直接编辑；人事专员只能提交变更单 */
const canEditDirect = computed(() => canEditUserDirect(userStore.userInfo))
const isHrStaff = computed(() => isHrStaffRole(userStore.userInfo))
const canViewPrivacy = computed(() => canViewUserPrivacy(userStore.userInfo))
const canViewChanges = computed(() => canViewUserChanges(userStore.userInfo))
const fullIdCard = computed(() => isAdminRole(userStore.userInfo))

const GENDER_OPTIONS = [
  { value: '', label: '未填写' },
  { value: 'MALE', label: '男' },
  { value: 'FEMALE', label: '女' },
  { value: 'UNKNOWN', label: '未知' }
]

/** 变更单快照的字段中文名，用于详情里的「修改前 → 修改后」对比 */
const CHANGE_FIELD_LABELS: Record<string, string> = {
  realName: '员工姓名',
  role: '角色',
  status: '账号状态',
  gender: '性别',
  birthDate: '出生日期',
  idCard: '身份证号',
  nativePlace: '籍贯',
  householdAddress: '户籍地址',
  intro: '员工介绍',
  remark: '备注'
}

function fieldLabel(key: string): string {
  return CHANGE_FIELD_LABELS[key] ?? key
}

function fieldValue(key: string, value: string): string {
  if (key === 'role') return roles.value.find(r => r.code === value)?.label ?? value
  if (key === 'status') return value === '1' ? '启用' : value === '0' ? '停用' : '—'
  if (key === 'gender') return GENDER_OPTIONS.find(o => o.value === value)?.label ?? value
  return value || '—'
}

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const list = ref<UserInfo[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  role: '' as string,
  status: undefined as number | undefined
})

async function fetchList() {
  loading.value = true
  try {
    const params: UserQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      role: query.role || undefined,
      status: query.status
    }
    const data = await pageUsersApi(params)
    list.value = data.records
    total.value = data.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.keyword = ''
  query.role = ''
  query.status = undefined
  query.page = 1
  fetchList()
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialogVisible = ref(false)
const isEdit = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  username: '',
  realName: '',
  password: '',
  // 不给默认值：员工录入时必须明确选择角色，避免默认落到某个角色上
  role: '',
  status: 1,
  intro: '',
  remark: '',
  // 隐私信息：人事岗看到的 idCard 是掩码串，新号码单独填，避免掩码被写回库
  gender: '',
  birthDate: '',
  idCard: '',
  idCardNew: '',
  nativePlace: '',
  householdAddress: '',
  // 仅人事专员提交变更单时填写
  reason: ''
})

const rules = computed<FormRules>(() => ({
  username: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    {
      pattern: /^[a-zA-Z0-9_]{3,20}$/,
      message: '账号只能由字母、数字、下划线组成，长度 3-20 位',
      trigger: 'blur'
    }
  ],
  realName: [{ required: true, message: '请输入员工姓名', trigger: 'blur' }],
  // 编辑时不改密码，密码走「重置密码」
  password: isEdit.value
    ? []
    : [
        { required: true, message: '请设置初始密码', trigger: 'blur' },
        { min: 6, max: 64, message: '密码长度需在 6-64 个字符之间', trigger: 'blur' }
      ],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  // 专员提变更单必须写明原因，主管审批时才有依据
  reason: isHrStaff.value && isEdit.value
    ? [{ required: true, message: '请填写申请事由', trigger: 'blur' }]
    : []
}))

const submitLabel = computed(() =>
  isEdit.value ? (isHrStaff.value ? '提交变更单' : '保存') : '新增'
)

function openCreate() {
  isEdit.value = false
  editingId.value = null
  Object.assign(form, {
    username: '',
    realName: '',
    password: '',
    role: '',
    status: 1,
    intro: '',
    remark: '',
    gender: '',
    birthDate: '',
    idCard: '',
    idCardNew: '',
    nativePlace: '',
    householdAddress: '',
    reason: ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(row: UserInfo) {
  isEdit.value = true
  editingId.value = row.id
  Object.assign(form, {
    username: row.username,
    realName: row.realName,
    password: '',
    role: row.role ?? '',
    status: row.status ?? 1,
    intro: row.intro ?? '',
    remark: row.remark ?? '',
    gender: row.gender ?? '',
    birthDate: row.birthDate ?? '',
    idCard: row.idCard ?? '',
    idCardNew: '',
    nativePlace: row.nativePlace ?? '',
    householdAddress: row.householdAddress ?? '',
    reason: ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function submitForm() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    const payload = {
      username: form.username.trim(),
      realName: form.realName.trim(),
      password: form.password || undefined,
      role: form.role,
      status: form.status,
      intro: form.intro,
      remark: form.remark,
      gender: form.gender || undefined,
      birthDate: form.birthDate || undefined,
      // 管理级直接传明文；人事岗只传「新号码」，没填就不动原号
      idCard: fullIdCard.value ? form.idCard || undefined : undefined,
      idCardNew: !fullIdCard.value ? form.idCardNew || undefined : undefined,
      nativePlace: form.nativePlace || undefined,
      householdAddress: form.householdAddress || undefined
    }

    if (isEdit.value && editingId.value) {
      if (isHrStaff.value) {
        await submitUserChangeApi({ ...payload, userId: editingId.value, reason: form.reason })
        ElMessage.success('变更单已提交，等待人事主管审批')
      } else {
        await updateUserApi(editingId.value, payload)
        ElMessage.success('保存成功')
      }
    } else {
      await createUserApi(payload)
      ElMessage.success('新增成功')
    }

    dialogVisible.value = false
    fetchList()
  } catch {
    // 错误提示由请求拦截器统一处理（如账号已存在、不能修改自己的角色）
  } finally {
    submitting.value = false
  }
}

/* ---------------- 重置密码 ---------------- */
const pwdVisible = ref(false)
const pwdTarget = ref<UserInfo | null>(null)
const pwdSubmitting = ref(false)
const pwdFormRef = ref<FormInstance>()
const pwdForm = reactive({ newPassword: '', confirmPassword: '' })

const pwdRules: FormRules = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码长度需在 6-64 个字符之间', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== pwdForm.newPassword) {
          callback(new Error('两次输入的密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ]
}

function openResetPassword(row: UserInfo) {
  pwdTarget.value = row
  pwdForm.newPassword = ''
  pwdForm.confirmPassword = ''
  pwdVisible.value = true
  pwdFormRef.value?.clearValidate()
}

async function submitResetPassword() {
  if (!pwdFormRef.value || !pwdTarget.value) return
  const valid = await pwdFormRef.value.validate().catch(() => false)
  if (!valid) return

  pwdSubmitting.value = true
  try {
    await resetUserPasswordApi(pwdTarget.value.id, pwdForm.newPassword)
    ElMessage.success(`已重置「${pwdTarget.value.realName}」的密码`)
    pwdVisible.value = false
  } catch {
    // 拦截器已提示
  } finally {
    pwdSubmitting.value = false
  }
}

/* ---------------- 启停用 / 删除 ---------------- */
async function toggleStatus(row: UserInfo) {
  const next = row.status === 1 ? 0 : 1
  const action = next === 1 ? '启用' : '停用'
  try {
    await ElMessageBox.confirm(`确定要${action}「${row.realName}（${row.username}）」的账号吗？`, '提示', {
      type: 'warning'
    })
  } catch {
    return
  }

  try {
    await updateUserStatusApi(row.id, next)
    ElMessage.success(`已${action}`)
    fetchList()
  } catch {
    // 拦截器已提示
  }
}

async function removeUser(row: UserInfo) {
  try {
    await ElMessageBox.confirm(
      `确定删除员工「${row.realName}（${row.username}）」吗？删除后该账号无法登录，历史数据仍保留。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '确定删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }

  try {
    await deleteUserApi(row.id)
    ElMessage.success('删除成功')
    // 删掉当前页最后一条时回退一页，避免停在空白页
    if (list.value.length === 1 && query.page > 1) {
      query.page -= 1
    }
    fetchList()
  } catch {
    // 拦截器已提示
  }
}

const isSelf = (row: UserInfo) => row.id === userStore.userInfo?.id

/* ---------------- 员工信息变更单 ---------------- */
const changeLoading = ref(false)
const changeList = ref<UserChangeVO[]>([])
const changeTotal = ref(0)
const changeQuery = reactive<UserChangeQueryParams>({
  page: 1,
  size: 10,
  status: '',
  keyword: '',
  onlyPendingForMe: false
})
const changeStatuses = ref<Array<{ code: string; label: string }>>([])

async function fetchChanges() {
  if (!canViewChanges.value) return
  changeLoading.value = true
  try {
    const data = await pageUserChangesApi({
      page: changeQuery.page,
      size: changeQuery.size,
      status: changeQuery.status || undefined,
      keyword: changeQuery.keyword || undefined,
      onlyPendingForMe: changeQuery.onlyPendingForMe || undefined
    })
    changeList.value = data.records
    changeTotal.value = data.total
  } catch {
    changeList.value = []
    changeTotal.value = 0
  } finally {
    changeLoading.value = false
  }
}

function handleChangeSearch() {
  changeQuery.page = 1
  fetchChanges()
}

function handleChangeReset() {
  changeQuery.status = ''
  changeQuery.keyword = ''
  changeQuery.onlyPendingForMe = false
  changeQuery.page = 1
  fetchChanges()
}

function statusTagType(status: string): 'warning' | 'success' | 'info' | 'danger' {
  return status === 'P' ? 'warning' : status === 'A' ? 'success' : status === 'R' ? 'danger' : 'info'
}

/* 详情：修改前 → 修改后 对比 */
const changeDetailVisible = ref(false)
const changeDetail = ref<UserChangeVO | null>(null)
const detailLoading = ref(false)

async function openChangeDetail(row: UserChangeVO) {
  changeDetail.value = null
  changeDetailVisible.value = true
  detailLoading.value = true
  try {
    changeDetail.value = await getUserChangeApi(row.id)
  } catch {
    changeDetail.value = row
  } finally {
    detailLoading.value = false
  }
}

function changedFields(change: UserChangeVO | null): string[] {
  if (!change) return []
  return Object.keys(change.afterData ?? {}).filter(
    key => (change.beforeData?.[key] ?? '') !== (change.afterData?.[key] ?? '')
  )
}

/* 审批 */
const approveVisible = ref(false)
const approveTarget = ref<UserChangeVO | null>(null)
const approving = ref(false)
const approveForm = reactive({ result: 'A' as 'A' | 'R', remark: '' })

function openApprove(row: UserChangeVO, result: 'A' | 'R') {
  approveTarget.value = row
  approveForm.result = result
  approveForm.remark = ''
  approveVisible.value = true
}

async function submitApprove() {
  if (!approveTarget.value) return
  approving.value = true
  try {
    await approveUserChangeApi(approveTarget.value.id, approveForm.result, approveForm.remark)
    ElMessage.success(approveForm.result === 'A' ? '已通过，员工档案已更新' : '已驳回，员工档案未改动')
    approveVisible.value = false
    fetchList()
    fetchChanges()
  } catch {
    // 拦截器已提示
  } finally {
    approving.value = false
  }
}

async function cancelChange(row: UserChangeVO) {
  try {
    await ElMessageBox.confirm(`确定撤销变更单「${row.changeNo}」吗？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await cancelUserChangeApi(row.id)
    ElMessage.success('已撤销')
    fetchChanges()
  } catch {
    // 拦截器已提示
  }
}

onMounted(() => {
  loadDicts()
  fetchList()
  if (canViewChanges.value) {
    fetchChanges()
    getUserChangeDictsApi()
      .then(data => {
        changeStatuses.value = Object.entries(data.statuses ?? {}).map(([code, label]) => ({ code, label }))
      })
      .catch(() => {})
  }
})
</script>

<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><UserFilled /></el-icon>
          员工维护
        </h2>
        <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">
          新增员工
        </el-button>
      </div>

      <el-alert
        v-if="isHrStaff"
        type="info"
        :closable="false"
        show-icon
        title="人事专员：修改员工需提交变更单"
        description="你可以查看员工档案与隐私信息；点「编辑」填写修改内容并写明事由，提交后由人事主管审批，通过才生效。"
        style="margin-bottom: 16px"
      />
      <el-alert
        v-else-if="!canEditDirect"
        type="info"
        :closable="false"
        show-icon
        title="当前账号没有员工管理权限"
        description="只有管理员、总经理和人事主管可以直接编辑员工；其他角色为只读。"
        style="margin-bottom: 16px"
      />

      <!-- 筛选 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="账号 / 姓名"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.role" placeholder="角色" clearable style="width: 150px">
          <el-option-group v-for="g in roleGroups" :key="g.label" :label="g.label">
            <el-option v-for="r in g.options" :key="r.code" :label="r.label" :value="r.code" />
          </el-option-group>
        </el-select>
        <el-select v-model="query.status" placeholder="状态" clearable style="width: 110px">
          <el-option v-for="s in statuses" :key="s.code" :label="s.label" :value="s.code" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe style="width: 100%">
        <el-table-column prop="username" label="登录账号" min-width="120" />
        <el-table-column prop="realName" label="员工姓名" min-width="110" />
        <el-table-column label="角色" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="roleTagType(row.role, row.roleLevel)" effect="plain">
              {{ row.roleLabel }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最后登录" width="170">
          <template #default="{ row }">{{ formatTime(row.lastLoginTime) }}</template>
        </el-table-column>
        <el-table-column v-if="canEditDirect || isHrStaff" label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="Edit" @click="openEdit(row)">
              {{ isHrStaff ? '申请修改' : '编辑' }}
            </el-button>
            <template v-if="canManage">
              <el-button link type="primary" :icon="Key" @click="openResetPassword(row)">
                重置密码
              </el-button>
              <el-button
                link
                :type="row.status === 1 ? 'warning' : 'success'"
                :disabled="isSelf(row)"
                @click="toggleStatus(row)"
              >
                {{ row.status === 1 ? '停用' : '启用' }}
              </el-button>
              <el-button
                link
                type="danger"
                :icon="Delete"
                :disabled="isSelf(row)"
                @click="removeUser(row)"
              >
                删除
              </el-button>
            </template>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="没有符合条件的员工" :image-size="80" />
        </template>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="fetchList"
          @size-change="handleSearch"
        />
      </div>
    </div>

    <!-- 员工信息变更单：人事专员提交 → 人事主管审批 -->
    <div v-if="canViewChanges" class="card change-card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Document /></el-icon>
          员工信息变更单
        </h2>
        <span class="change-tip">专员提交 → 人事主管审批；审批通过才写入员工档案，驳回 / 撤销不留改动</span>
      </div>

      <div class="filter-bar">
        <el-input
          v-model="changeQuery.keyword"
          placeholder="单号 / 员工姓名 / 提交人"
          clearable
          style="width: 230px"
          @keyup.enter="handleChangeSearch"
        />
        <el-select v-model="changeQuery.status" placeholder="状态" clearable style="width: 130px">
          <el-option v-for="s in changeStatuses" :key="s.code" :label="s.label" :value="s.code" />
        </el-select>
        <el-checkbox v-model="changeQuery.onlyPendingForMe">只看待我审批</el-checkbox>
        <el-button type="primary" :icon="Search" @click="handleChangeSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleChangeReset">重置</el-button>
      </div>

      <el-table v-loading="changeLoading" :data="changeList" stripe>
        <el-table-column prop="changeNo" label="单号" min-width="150" />
        <el-table-column label="被修改员工" min-width="100">
          <template #default="{ row }">{{ row.targetName || '—' }}</template>
        </el-table-column>
        <el-table-column label="提交人" min-width="100">
          <template #default="{ row }">{{ row.applicantName || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTagType(row.status)">{{ row.statusText }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="提交时间" width="165">
          <template #default="{ row }">{{ formatTime(row.applyTime) }}</template>
        </el-table-column>
        <el-table-column label="审批人" min-width="100">
          <template #default="{ row }">{{ row.approverName || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="235" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openChangeDetail(row)">详情</el-button>
            <el-button v-if="row.canApprove" link type="success" @click="openApprove(row, 'A')">
              通过
            </el-button>
            <el-button v-if="row.canApprove" link type="danger" @click="openApprove(row, 'R')">
              驳回
            </el-button>
            <el-button v-if="row.canCancel" link type="warning" @click="cancelChange(row)">
              撤销
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="没有符合条件的变更单" :image-size="80" />
        </template>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="changeQuery.page"
          v-model:page-size="changeQuery.size"
          :total="changeTotal"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="fetchChanges"
          @size-change="handleChangeSearch"
        />
      </div>
    </div>

    <!-- 新增 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑员工' : '新增员工'"
      width="560px"
      :close-on-click-modal="false"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="登录账号" prop="username">
          <el-input
            v-model="form.username"
            :disabled="isEdit"
            placeholder="3-20 位字母、数字或下划线"
          />
          <div v-if="isEdit" class="form-tip">账号是登录身份，创建后不可修改</div>
        </el-form-item>

        <el-form-item label="员工姓名" prop="realName">
          <el-input v-model="form.realName" placeholder="请输入真实姓名" maxlength="50" />
        </el-form-item>

        <el-form-item v-if="!isEdit" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="至少 6 位" />
        </el-form-item>

        <el-form-item label="角色" prop="role">
          <el-select
            v-model="form.role"
            placeholder="请选择角色（必填）"
            filterable
            popper-class="role-select-popper"
            style="width: 100%"
          >
            <el-option-group v-for="g in roleGroups" :key="g.label" :label="g.label">
              <el-option v-for="r in g.options" :key="r.code" :label="r.label" :value="r.code" />
            </el-option-group>
          </el-select>
          <div class="form-tip">
            管理级（管理员 / 总经理）：可维护员工账号；主管级：可维护业务数据；专员级：只读业务数据
          </div>
        </el-form-item>

        <el-form-item label="账号状态">
          <el-switch
            v-model="form.status"
            :active-value="1"
            :inactive-value="0"
            active-text="启用"
            inactive-text="停用"
          />
        </el-form-item>

        <!-- 隐私信息：其他角色后端不下发，这里整块隐藏 -->
        <template v-if="canViewPrivacy">
          <el-divider content-position="left">隐私信息</el-divider>

          <el-form-item label="性别">
            <el-select v-model="form.gender" placeholder="未填写" clearable style="width: 100%">
              <el-option v-for="g in GENDER_OPTIONS" :key="g.value" :label="g.label" :value="g.value" />
            </el-select>
          </el-form-item>

          <el-form-item label="出生日期">
            <el-date-picker
              v-model="form.birthDate"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="选择出生日期"
              style="width: 100%"
            />
          </el-form-item>

          <el-form-item label="身份证号">
            <el-input
              v-if="fullIdCard || !isEdit"
              v-model="form.idCard"
              placeholder="15 位或 18 位，可空"
              maxlength="32"
            />
            <template v-else>
              <el-input :model-value="form.idCard || '未填写'" disabled />
              <div class="form-tip">出于隐私保护只显示掩码，原号不会出现在页面上</div>
            </template>
          </el-form-item>

          <el-form-item v-if="isEdit && !fullIdCard" label="新身份证号">
            <el-input
              v-model="form.idCardNew"
              placeholder="留空表示保持原号不变"
              maxlength="32"
            />
            <div class="form-tip">填写并保存后才会覆盖原号码</div>
          </el-form-item>

          <el-form-item label="籍贯">
            <el-input v-model="form.nativePlace" placeholder="如：浙江省杭州市" maxlength="100" />
          </el-form-item>

          <el-form-item label="户籍地址">
            <el-input v-model="form.householdAddress" placeholder="身份证上的详细地址" maxlength="300" />
          </el-form-item>
        </template>

        <el-form-item v-if="isHrStaff && isEdit" label="申请事由" prop="reason">
          <el-input
            v-model="form.reason"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="请说明为什么要修改这位员工的档案"
          />
        </el-form-item>

        <el-form-item label="员工介绍">
          <el-input
            v-model="form.intro"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="岗位、负责范围等"
          />
        </el-form-item>

        <el-form-item label="备注">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="选填"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">{{ submitLabel }}</el-button>
      </template>
    </el-dialog>

    <!-- 重置密码 -->
    <el-dialog v-model="pwdVisible" title="重置密码" width="420px" :close-on-click-modal="false">
      <p class="pwd-target">
        正在重置：<b>{{ pwdTarget?.realName }}</b>（{{ pwdTarget?.username }}）
      </p>
      <el-form ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-width="90px">
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="至少 6 位" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input
            v-model="pwdForm.confirmPassword"
            type="password"
            show-password
            placeholder="再次输入新密码"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdVisible = false">取消</el-button>
        <el-button type="primary" :loading="pwdSubmitting" @click="submitResetPassword">
          确定重置
        </el-button>
      </template>
    </el-dialog>

    <!-- 变更单详情：修改前 → 修改后 -->
    <el-dialog v-model="changeDetailVisible" title="变更单详情" width="720px">
      <div v-loading="detailLoading">
        <template v-if="changeDetail">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="变更单号">{{ changeDetail.changeNo }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag size="small" :type="statusTagType(changeDetail.status)">
                {{ changeDetail.statusText }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="被修改员工">{{ changeDetail.targetName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="提交人">{{ changeDetail.applicantName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="提交时间">{{ formatTime(changeDetail.applyTime) }}</el-descriptions-item>
            <el-descriptions-item label="审批人">{{ changeDetail.approverName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="申请事由" :span="2">{{ changeDetail.reason || '—' }}</el-descriptions-item>
            <el-descriptions-item v-if="changeDetail.approveRemark" label="审批意见" :span="2">
              {{ changeDetail.approveRemark }}
            </el-descriptions-item>
          </el-descriptions>

          <h4 class="diff-title">修改内容</h4>
          <el-table :data="changedFields(changeDetail)" size="small" border>
            <el-table-column label="字段" width="130">
              <template #default="{ row }">{{ fieldLabel(row) }}</template>
            </el-table-column>
            <el-table-column label="修改前" min-width="200">
              <template #default="{ row }">
                {{ fieldValue(row, changeDetail?.beforeData?.[row] ?? '') }}
              </template>
            </el-table-column>
            <el-table-column label="修改后" min-width="200">
              <template #default="{ row }">
                {{ fieldValue(row, changeDetail?.afterData?.[row] ?? '') }}
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!changedFields(changeDetail).length" description="没有字段变化" :image-size="60" />
          <div class="form-tip diff-tip">
            身份证号按权限显示：管理员看完整号码，人事主管 / 人事专员只看掩码。
          </div>
        </template>
      </div>
      <template #footer>
        <el-button @click="changeDetailVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 审批：通过 / 驳回 -->
    <el-dialog
      v-model="approveVisible"
      :title="approveForm.result === 'A' ? '审批通过' : '驳回变更单'"
      width="440px"
      :close-on-click-modal="false"
    >
      <p class="pwd-target">
        变更单：<b>{{ approveTarget?.changeNo }}</b>（{{ approveTarget?.targetName }}）
      </p>
      <el-form label-width="84px">
        <el-form-item label="审批意见">
          <el-input
            v-model="approveForm.remark"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            :placeholder="approveForm.result === 'A' ? '选填' : '请填写驳回原因'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="approveVisible = false">取消</el-button>
        <el-button
          :type="approveForm.result === 'A' ? 'primary' : 'danger'"
          :loading="approving"
          @click="submitApprove"
        >
          确定{{ approveForm.result === 'A' ? '通过' : '驳回' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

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
  margin-bottom: 20px;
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

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}

.form-tip {
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.6;
  margin-top: 2px;
}

.change-card {
  margin-top: 20px;
}

.change-tip {
  font-size: 12px;
  color: #909399;
}

.diff-title {
  margin: 18px 0 10px;
  font-size: 14px;
  color: #303133;
}

.diff-tip {
  margin-top: 10px;
}

.pwd-target {
  margin: 0 0 16px;
  font-size: 13px;
  color: #606266;
}
</style>

<style>
/* 角色下拉有 7 个分组 12 项，Element 默认 274px 太矮，放宽到 420px 少滚动
   （popper 是 teleport 到 body 的，scoped 样式打不到，所以单独放一个全局块） */
.role-select-popper .el-select-dropdown__wrap {
  max-height: 420px;
}
</style>
