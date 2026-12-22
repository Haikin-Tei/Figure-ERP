<!-- 目录维护 → 供应商目录维护 -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Shop /></el-icon>
          供应商目录维护
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button type="primary" :icon="Plus" @click="openCreate">新增供应商</el-button>
        </div>
      </div>
      <p class="page-desc">
        记录「货是从哪来的」：企业批量合作、个人商户收购、拼多多 / 抖音 / 淘宝等平台、线下门店自购。
        平台与门店需要填清购买地点，责任人填实际经手购买的人。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">渠道总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">个</span></div>
          <div class="kpi-sub">其中 {{ summary.enabled }} 个启用中</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">企业合作</div>
          <div class="kpi-value tone-blue">{{ summary.companyCount }}<span class="kpi-unit">家</span></div>
          <div class="kpi-sub">对公批发，有合同与发票</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">电商平台</div>
          <div class="kpi-value tone-green">{{ summary.platformCount }}<span class="kpi-unit">家</span></div>
          <div class="kpi-sub">拼多多 / 抖音 / 淘宝等店铺</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">个人与线下</div>
          <div class="kpi-value tone-orange">{{ summary.individualCount + summary.storeCount }}<span class="kpi-unit">个</span></div>
          <div class="kpi-sub">个人收购 {{ summary.individualCount }} · 门店自购 {{ summary.storeCount }}</div>
        </div>
      </div>

      <!-- 脱敏提示：列表里真的出现打码记录时才显示 -->
      <el-alert
        v-if="hasMasked"
        type="info"
        :closable="false"
        show-icon
        class="mask-alert"
        title="部分供应商的联系方式与详细地址已按权限隐藏"
        description="主管级及以上、以及该记录的责任人本人可以查看完整信息；其余人只能看到打码后的内容。"
      />

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="名称 / 店铺 / 购买地点"
          clearable
          style="width: 210px"
          :prefix-icon="Search"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.type" placeholder="渠道类型" clearable style="width: 132px" @change="onTypeChange">
          <el-option v-for="(label, code) in dicts.types" :key="code" :label="label" :value="code" />
        </el-select>
        <el-select
          v-model="query.platform"
          placeholder="电商平台"
          clearable
          style="width: 130px"
          :disabled="!!query.type && query.type !== 'P'"
          @change="onPlatformChange"
        >
          <el-option v-for="(label, code) in dicts.platforms" :key="code" :label="label" :value="code" />
        </el-select>
        <el-select v-model="query.status" placeholder="启用状态" clearable style="width: 118px">
          <el-option label="启用" :value="1" />
          <el-option label="停用" :value="0" />
        </el-select>
        <el-select v-model="query.sortBy" style="width: 150px">
          <el-option label="最新录入" value="createDesc" />
          <el-option label="名称 A→Z" value="nameAsc" />
          <el-option label="按渠道类型" value="typeAsc" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="sup-table">
        <el-table-column label="名称" min-width="228">
          <template #default="{ row }">
            <div class="name-cell">
              <div class="name-line">
                <el-tag :type="typeTag(row.type)" size="small" effect="light">{{ row.typeText }}</el-tag>
                <span class="w-name" :class="{ masked: row.masked }">{{ row.name }}</span>
                <el-tooltip v-if="row.masked" content="联系方式与详细地址已按权限隐藏" placement="top">
                  <el-icon class="lock"><Lock /></el-icon>
                </el-tooltip>
              </div>
              <span v-if="row.remark" class="muted ellipsis" :title="row.remark">{{ row.remark }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="进货渠道" min-width="190">
          <template #default="{ row }">
            <span v-if="row.channelText">{{ row.channelText }}</span>
            <span v-else-if="row.province || row.city" class="muted">
              {{ [row.province, row.city].filter(Boolean).join(' ') }}
            </span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>

        <el-table-column label="责任人" width="96">
          <template #default="{ row }">
            <span>{{ row.buyerName || '—' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="联系人" width="92">
          <template #default="{ row }">
            <span :class="{ masked: row.masked }">{{ row.contactName || '—' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="联系电话" width="134">
          <template #default="{ row }">
            <span :class="{ masked: row.masked }">{{ row.contactPhone || '—' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="地址" min-width="190">
          <template #default="{ row }">
            <span class="muted ellipsis" :title="row.fullAddress || ''">{{ row.fullAddress || '—' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="78" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small" effect="light">
              {{ row.statusText }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="196" align="center" fixed="right">
          <template #default="{ row }">
            <template v-if="row.canEdit">
              <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
              <el-button
                v-if="isManager"
                link
                :type="row.status === 1 ? 'warning' : 'success'"
                size="small"
                @click="toggleStatus(row)"
              >
                {{ row.status === 1 ? '停用' : '启用' }}
              </el-button>
              <el-button v-if="row.canDelete" link type="danger" size="small" @click="handleDelete(row)">
                删除
              </el-button>
            </template>
            <span v-else class="muted">—</span>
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
      :title="editingId ? '编辑供应商' : '新增供应商'"
      width="660px"
      destroy-on-close
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="渠道类型" prop="type">
          <el-radio-group v-model="form.type" @change="onFormTypeChange">
            <el-radio-button value="C">企业合作</el-radio-button>
            <el-radio-button value="I">个人商户</el-radio-button>
            <el-radio-button value="P">电商平台</el-radio-button>
            <el-radio-button value="S">线下门店</el-radio-button>
          </el-radio-group>
        </el-form-item>

        <el-form-item :label="nameLabel" prop="name">
          <el-input v-model="form.name" maxlength="120" show-word-limit :placeholder="namePlaceholder" />
        </el-form-item>

        <el-form-item v-if="form.type === 'P'" label="平台" prop="platform">
          <el-select v-model="form.platform" placeholder="选择平台" style="width: 100%">
            <el-option v-for="(label, code) in dicts.platforms" :key="code" :label="label" :value="code" />
          </el-select>
        </el-form-item>

        <el-form-item v-if="form.type === 'P'" label="店铺名" prop="shopName">
          <el-input v-model="form.shopName" maxlength="120" placeholder="如：星辰模玩店" />
          <div class="form-tip">店铺名建议照抄平台上的全称，方便以后按名字搜回这家店。</div>
        </el-form-item>

        <el-form-item v-if="needPlace" label="购买地点" prop="purchasePlace">
          <el-input
            v-model="form.purchasePlace"
            maxlength="200"
            :placeholder="form.type === 'S' ? '如：南京东路步行街 3 楼模玩区' : '如：该店铺所在城市或线下提货点'"
          />
          <div class="form-tip">
            {{ form.type === 'S' ? '线下自购必填，写清商场 / 门店 / 展会，便于事后追溯' : '选填，补充线下提货或当面交易的地点' }}
          </div>
        </el-form-item>

        <el-form-item label="责任人" prop="buyerId">
          <el-select
            v-model="form.buyerId"
            filterable
            :disabled="!isManager"
            placeholder="实际经手购买的人"
            style="width: 100%"
          >
            <el-option v-for="u in userOptions" :key="u.id" :label="u.realName" :value="u.id" />
          </el-select>
          <div class="form-tip">
            {{ isManager ? '默认是录入人自己，也可指定实际采购的同事' : '非主管只能把自己设为责任人' }}
          </div>
        </el-form-item>

        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="对方联系人" prop="contactName">
              <el-input v-model="form.contactName" maxlength="60" placeholder="如：张伟" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话" prop="contactPhone" label-width="86px">
              <el-input v-model="form.contactPhone" maxlength="30" placeholder="手机或座机" />
            </el-form-item>
          </el-col>
        </el-row>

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
          <div class="form-tip">脱敏时只显示到区县，详细门牌会被隐藏。</div>
        </el-form-item>

        <el-form-item label="详细地址" prop="address">
          <el-input v-model="form.address" maxlength="200" placeholder="街道 / 门牌 / 楼层，无权限用户看不到" />
        </el-form-item>

        <el-form-item v-if="form.type === 'C'" label="纳税人识别号" prop="taxNo">
          <el-input v-model="form.taxNo" maxlength="50" placeholder="开票用，选填" />
        </el-form-item>

        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
          <div class="form-tip">停用后档案保留，但不再出现在入库单的供应商下拉中。</div>
        </el-form-item>

        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="如：账期 30 天、发货慢、只收转账等"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Lock, Plus, Refresh, Search, Shop } from '@element-plus/icons-vue'
import {
  createSupplierApi,
  deleteSupplierApi,
  getSupplierDictsApi,
  getSupplierSummaryApi,
  pageSuppliersApi,
  updateSupplierApi,
  updateSupplierStatusApi,
  type Supplier,
  type SupplierQueryParams,
  type SupplierSaveParams,
  type SupplierSummary,
  type SupplierTypeCode,
  type SupplyPlatformCode
} from '@/api/supplier'
import { pageUsersApi } from '@/api/user'
import type { UserInfo } from '@/api/auth'
import { useUserStore } from '@/stores/user'
import { canManageBusiness } from '@/utils/role'
import {
  areaCascaderProps,
  areaRegionOf,
  codesOfNames,
  loadAreaOptions,
  type AreaOption
} from '@/utils/chinaArea'

const userStore = useUserStore()
/** 主管级及以上：能看全部明文、能启停、能指定责任人 */
const isManager = computed(() => canManageBusiness(userStore.userInfo))

/* ==================== 统计 ==================== */

const emptySummary: SupplierSummary = {
  total: 0,
  enabled: 0,
  companyCount: 0,
  individualCount: 0,
  platformCount: 0,
  storeCount: 0
}
const summary = ref<SupplierSummary>({ ...emptySummary })

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<Supplier[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  type: '' as SupplierTypeCode | '',
  platform: '' as SupplyPlatformCode | '',
  status: undefined as number | undefined,
  sortBy: 'createDesc'
})

/** 列表里出现打码记录时才提示，避免全员都看到一条没用的警告 */
const hasMasked = computed(() => list.value.some((r) => r.masked))

const dicts = reactive<{
  types: Record<string, string>
  platforms: Record<string, string>
  statuses: { code: number; label: string }[]
}>({
  types: { C: '企业合作', I: '个人商户', P: '电商平台', S: '线下门店' },
  platforms: { PDD: '拼多多', DY: '抖音', TB: '淘宝', TM: '天猫', XY: '闲鱼', OTHER: '其他平台' },
  statuses: [
    { code: 1, label: '启用' },
    { code: 0, label: '停用' }
  ]
})

function typeTag(type: SupplierTypeCode): 'primary' | 'warning' | 'success' | 'info' {
  if (type === 'C') return 'primary'
  if (type === 'I') return 'warning'
  if (type === 'P') return 'success'
  return 'info'
}

async function fetchList() {
  loading.value = true
  try {
    const params: SupplierQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      type: query.type || undefined,
      platform: query.platform || undefined,
      status: typeof query.status === 'number' ? query.status : undefined,
      sortBy: query.sortBy
    }
    const data = await pageSuppliersApi(params)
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
    summary.value = await getSupplierSummaryApi()
  } catch {
    /* 统计失败不影响列表 */
  }
}

async function fetchDicts() {
  try {
    const d = await getSupplierDictsApi()
    if (d?.types) dicts.types = d.types
    if (d?.platforms) dicts.platforms = d.platforms
    if (Array.isArray(d?.statuses)) dicts.statuses = d.statuses
  } catch {
    /* 用本地兜底字典 */
  }
}

async function refreshAll() {
  await Promise.all([fetchList(), fetchSummary(), fetchDicts()])
}

/** 选了非平台类型时，平台筛选自动失效，避免出现「企业合作 + 拼多多」必然为空的组合 */
function onTypeChange() {
  if (query.type && query.type !== 'P') {
    query.platform = ''
  }
}

function onPlatformChange() {
  if (query.platform) {
    query.type = 'P'
  }
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.keyword = ''
  query.type = ''
  query.platform = ''
  query.status = undefined
  query.sortBy = 'createDesc'
  query.page = 1
  fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  fetchList()
}

/* ==================== 新增 / 编辑 ==================== */

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const userOptions = ref<UserInfo[]>([])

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

const form = reactive({
  name: '',
  type: 'C' as SupplierTypeCode,
  platform: '',
  shopName: '',
  purchasePlace: '',
  buyerId: undefined as number | undefined,
  contactName: '',
  contactPhone: '',
  areaCodes: [] as string[],
  address: '',
  taxNo: '',
  remark: '',
  status: 1
})

const nameLabel = computed(() => {
  if (form.type === 'C') return '公司名称'
  if (form.type === 'I') return '商户名称'
  if (form.type === 'P') return '店铺名称'
  return '门店名称'
})

const namePlaceholder = computed(() => {
  if (form.type === 'C') return '如：上海盛达贸易有限公司'
  if (form.type === 'I') return '如：杭州老王模玩（个人）'
  if (form.type === 'P') return '如：星辰模玩店'
  return '如：南京东路模玩城'
})

/** 平台与门店都要说清「在哪买的」 */
const needPlace = computed(() => form.type === 'P' || form.type === 'S')

const rules: FormRules = {
  name: [{ required: true, message: '请填写名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择渠道类型', trigger: 'change' }],
  platform: [
    {
      validator: (_r, _v, cb) => {
        if (form.type === 'P' && !form.platform) cb(new Error('电商渠道请选择具体平台'))
        else cb()
      },
      trigger: 'change'
    }
  ],
  purchasePlace: [
    {
      validator: (_r, _v, cb) => {
        if (form.type === 'S' && !form.purchasePlace.trim()) cb(new Error('线下门店请填写购买地点'))
        else cb()
      },
      trigger: 'blur'
    }
  ]
}

/** 切换类型时清掉不属于该类型的字段，避免提交脏数据 */
function onFormTypeChange() {
  if (form.type !== 'P') {
    form.platform = ''
    form.shopName = ''
  }
  if (form.type !== 'P' && form.type !== 'S') {
    form.purchasePlace = ''
  }
  if (form.type !== 'C') {
    form.taxNo = ''
  }
}

/**
 * 平台类型还要求「店铺名或购买地点至少一个」：
 * 只选个「拼多多」而不写是哪家店，事后根本找不到货源。
 */
watch(
  () => [form.type, form.shopName, form.purchasePlace],
  () => {
    if (form.type !== 'P') return
    const v = formRef.value
    if (!v) return
    v.validateField('purchasePlace').catch(() => {})
  }
)

async function fetchUsers() {
  if (!isManager.value) {
    // 执行级不需要拉全量员工，责任人固定为本人
    const me = userStore.userInfo
    if (me) {
      userOptions.value = [{ id: me.id, realName: me.realName || me.username } as UserInfo]
    }
    return
  }
  try {
    const data = await pageUsersApi({ page: 1, size: 200, status: 1 })
    userOptions.value = data.records
  } catch {
    userOptions.value = []
  }
}

function openCreate() {
  editingId.value = null
  resetForm()
  const me = userStore.userInfo
  form.buyerId = me?.id
  dialogVisible.value = true
}

async function openEdit(row: Supplier) {
  editingId.value = row.id
  const options = await ensureAreaOptions()
  Object.assign(form, {
    name: row.name,
    type: row.type,
    platform: row.platform || '',
    shopName: row.shopName || '',
    purchasePlace: row.purchasePlace || '',
    buyerId: row.buyerId ?? undefined,
    contactName: row.contactName || '',
    contactPhone: row.contactPhone || '',
    areaCodes: codesOfNames(options, [row.province, row.city, row.district]),
    // 被脱敏的记录不该把 **** 回写到库里，这里统一清空，只改用户重新填的部分
    address: row.masked ? '' : row.address || '',
    taxNo: row.masked ? '' : row.taxNo || '',
    remark: row.remark || '',
    status: row.status
  })
  dialogVisible.value = true
}

function resetForm() {
  editingId.value = null
  Object.assign(form, {
    name: '',
    type: 'C',
    platform: '',
    shopName: '',
    purchasePlace: '',
    buyerId: userStore.userInfo?.id,
    contactName: '',
    contactPhone: '',
    areaCodes: [],
    address: '',
    taxNo: '',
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

  // 平台类型：店铺名和购买地点不能都空，否则无法追溯货源
  if (form.type === 'P' && !form.shopName.trim() && !form.purchasePlace.trim()) {
    ElMessage.warning('电商渠道请至少填写店铺名或购买地点')
    return
  }

  const region = areaRegionOf(form.areaCodes, areaOptions.value)
  const payload: SupplierSaveParams = {
    name: form.name.trim(),
    type: form.type,
    platform: form.type === 'P' ? form.platform : undefined,
    shopName: form.type === 'P' ? form.shopName.trim() : undefined,
    purchasePlace: needPlace.value ? form.purchasePlace.trim() : undefined,
    buyerId: form.buyerId ?? null,
    contactName: form.contactName.trim(),
    contactPhone: form.contactPhone.trim(),
    province: region.province,
    city: region.city,
    district: region.district,
    address: form.address.trim(),
    taxNo: form.type === 'C' ? form.taxNo.trim() : '',
    remark: form.remark.trim(),
    status: form.status
  }

  submitting.value = true
  try {
    if (editingId.value) {
      await updateSupplierApi(editingId.value, payload)
      ElMessage.success('已保存')
    } else {
      await createSupplierApi(payload)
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

/* ==================== 启停 / 删除 ==================== */

async function toggleStatus(row: Supplier) {
  const next = row.status === 1 ? 0 : 1
  const action = next === 1 ? '启用' : '停用'
  const tip =
    next === 1
      ? '启用后该供应商会重新出现在入库单的下拉选项中。'
      : '停用后档案仍保留，但不再出现在入库单的下拉选项中，历史单据不受影响。'
  try {
    await ElMessageBox.confirm(`确定${action}「${row.name}」吗？${tip}`, `${action}供应商`, {
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await updateSupplierStatusApi(row.id, next)
    ElMessage.success(`已${action}`)
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

async function handleDelete(row: Supplier) {
  try {
    await ElMessageBox.confirm(
      `确定删除「${row.name}」吗？已引用它的入库单仍保留当时的名称快照，不会变成空值。`,
      '删除供应商',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  try {
    await deleteSupplierApi(row.id)
    ElMessage.success('已删除')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(async () => {
  void ensureAreaOptions()
  await fetchUsers()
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

.mask-alert {
  margin-bottom: 14px;
}

/* 筛选栏 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

.sup-table {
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

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

/* 打码值用等宽 + 灰色，避免和真实值混淆 */
.masked {
  color: #a8abb2;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.lock {
  color: #c0c4cc;
  font-size: 13px;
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
</style>
