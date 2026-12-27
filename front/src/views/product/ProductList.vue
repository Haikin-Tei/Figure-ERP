<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules, type UploadUserFile, type UploadRawFile } from 'element-plus'
import { Delete, Edit, Plus, Refresh, Search, Goods, ScaleToOriginal } from '@element-plus/icons-vue'
import {
  createProductApi,
  deleteProductApi,
  pageProductsApi,
  updateProductApi,
  updateProductStatusApi,
  type FigureProduct,
  type FigureProductQueryParams,
  type FigureProductSaveParams
} from '@/api/product'
import { useUserStore } from '@/stores/user'
import { canManageBusiness } from '@/utils/role'
import { getToken } from '@/utils/auth'
import { getManufacturerOptionsApi, type ManufacturerOption } from '@/api/manufacturer'
import { getAcgOptionsApi, type AcgOption } from '@/api/acg'
import axios from 'axios'
import { formatTime } from '@/views/logistics/useLogisticsDict'

const userStore = useUserStore()

/** 管理员和主管可以维护商品，普通员工只读 */
const canManage = computed(() => canManageBusiness(userStore.userInfo))

/* ---------------- 厂商下拉（品牌来源：目录维护 → 厂商目录维护） ---------------- */
/** 表单用：只列启用厂商 */
const manufacturerOptions = ref<ManufacturerOption[]>([])
/** 筛选用：含停用厂商，便于查历史数据 */
const filterManufacturerOptions = ref<ManufacturerOption[]>([])

async function loadManufacturerOptions() {
  try {
    const [enabled, all] = await Promise.all([
      getManufacturerOptionsApi({ includeDisabled: false }),
      getManufacturerOptionsApi({ includeDisabled: true })
    ])
    manufacturerOptions.value = enabled
    filterManufacturerOptions.value = all
  } catch {
    // 拦截器已提示；下拉为空时仍可保存未关联厂商的商品
  }
}

/* ---------------- 作品下拉（作品来源：目录维护 → 作品目录及维护） ---------------- */

/**
 * 作品可能上百部，下拉走远程搜索：打开时先拉一批（后端按热度取前 200 条），
 * 用户输入关键字时再按「作品名 / 原名」过滤。只返回启用中的作品。
 */
const workOptions = ref<AcgOption[]>([])
const workLoading = ref(false)

async function loadWorkOptions(keyword?: string) {
  workLoading.value = true
  try {
    workOptions.value = await getAcgOptionsApi(keyword || undefined)
  } catch {
    // 拦截器已提示；下拉为空时仍可保存未关联作品的商品
  } finally {
    workLoading.value = false
  }
}

/** 编辑时若当前作品不在已加载的列表里（作品已停用 / 被关键字过滤掉），补一条占位项保证能回显 */
const currentWorkName = ref('')
const formWorkOptions = computed<AcgOption[]>(() => {
  const id = form.workId
  if (!id || workOptions.value.some((w) => w.id === id)) {
    return workOptions.value
  }
  return [
    ...workOptions.value,
    {
      id,
      name: currentWorkName.value || `作品 #${id}`,
      workType: '',
      workTypeText: '',
      releaseYear: null,
      heatScore: 0
    }
  ]
})

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const list = ref<FigureProduct[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  name: '',
  code: '',
  barcode: '',
  manufacturerId: undefined as number | undefined,
  series: '',
  characterName: '',
  status: undefined as number | undefined
})

async function fetchList() {
  loading.value = true
  try {
    const params: FigureProductQueryParams = {
      page: query.page,
      size: query.size,
      name: query.name || undefined,
      code: query.code || undefined,
      barcode: query.barcode || undefined,
      manufacturerId: query.manufacturerId,
      series: query.series || undefined,
      characterName: query.characterName || undefined,
      status: query.status
    }
    const data = await pageProductsApi(params)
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
  query.name = ''
  query.code = ''
  query.barcode = ''
  query.manufacturerId = undefined
  query.series = ''
  query.characterName = ''
  query.status = undefined
  query.page = 1
  fetchList()
}

function handlePageChange(page: number) {
  query.page = page
  fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  fetchList()
}

/* ---------------- 新增 / 编辑 ---------------- */
const dialogVisible = ref(false)
const isEdit = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const fileList = ref<UploadUserFile[]>([])
/** 真正要落库的图片 URL 列表（与 el-upload 内部状态解耦，避免拿到 blob: 临时地址） */
const imageUrls = ref<string[]>([])

const form = reactive({
  name: '',
  code: '',
  barcode: '',
  /** 选中的厂商（厂商目录），null 表示不关联 */
  manufacturerId: undefined as number | undefined,
  /** 品牌名称：选了厂商时等于厂商名称；老数据未关联厂商时保留原文本 */
  brand: '',
  series: '',
  characterName: '',
  /** 作品来自（作品目录），undefined 表示不关联 */
  workId: undefined as number | undefined,
  material: '',
  lengthCm: undefined as number | undefined,
  widthCm: undefined as number | undefined,
  heightCm: undefined as number | undefined,
  weightWithBox: undefined as number | undefined,
  /** 建议零售价（元）；undefined 表示不设参考价 */
  retailPrice: undefined as number | undefined,
  status: 1,
  remark: ''
})

/** 表单下拉：启用厂商 + 当前商品已关联但已停用的厂商（否则编辑时回显不出名称） */
const formManufacturerOptions = computed(() => {
  const id = form.manufacturerId
  if (!id || manufacturerOptions.value.some((m) => m.id === id)) {
    return manufacturerOptions.value
  }
  return [
    ...manufacturerOptions.value,
    { id, name: form.brand || `厂商 #${id}`, logo: null, country: null }
  ]
})

/** 选中厂商时把品牌文本同步成厂商名称，便于清空厂商后仍能看出原品牌 */
function handleManufacturerChange(id?: number) {
  const hit = manufacturerOptions.value.find((m) => m.id === id)
  form.brand = hit ? hit.name : ''
}

const rules: FormRules = {
  name: [{ required: true, message: '请填写商品名称', trigger: 'blur' }],
  weightWithBox: [{ required: true, message: '请填写带盒重量', trigger: 'blur' }]
}

/**
 * 用自定义上传替代 el-upload 的 action：自己发请求，token 取自 getToken()，
 * 与列表接口走同一套鉴权；axios 对 FormData 会自动设置 multipart 边界。
 * 成功时把后端返回的图片 URL 交给 el-upload，失败则提示并移除该文件。
 */
async function customUpload(options: any) {
  const fd = new FormData()
  fd.append('file', options.file)
  try {
    const resp = await axios.post('/api/product/upload', fd, {
      headers: { Authorization: `Bearer ${getToken() ?? ''}` }
    })
    const body = resp.data
    if (body && body.code === 200) {
      // 记录可落库的服务端 URL，并同步给 el-upload 用于展示
      imageUrls.value.push(body.data)
      options.file.response = body.data
      options.onSuccess(body.data)
    } else {
      options.onError(new Error(body?.message || '上传失败'))
      ElMessage.error(body?.message || '图片上传失败')
    }
  } catch (e: any) {
    options.onError(e)
    ElMessage.error(e?.response?.data?.message || '图片上传失败，请重试')
  }
}

function buildFileList(images?: string[] | null): UploadUserFile[] {
  return (images || []).map((url, i) => ({
    name: `图${i + 1}`,
    url,
    status: 'success',
    response: url
  }))
}

function openCreate() {
  isEdit.value = false
  editingId.value = null
  Object.assign(form, {
    name: '',
    code: '',
    barcode: '',
    manufacturerId: undefined,
    brand: '',
    series: '',
    characterName: '',
    workId: undefined,
    material: '',
    lengthCm: undefined,
    widthCm: undefined,
    heightCm: undefined,
    weightWithBox: undefined,
    retailPrice: undefined,
    status: 1,
    remark: ''
  })
  fileList.value = []
  imageUrls.value = []
  currentWorkName.value = ''
  dialogVisible.value = true
}

function openEdit(row: FigureProduct) {
  isEdit.value = true
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    code: row.code ?? '',
    barcode: row.barcode ?? '',
    manufacturerId: row.manufacturerId ?? undefined,
    brand: row.brand ?? '',
    series: row.series ?? '',
    characterName: row.characterName ?? '',
    workId: row.workId ?? undefined,
    material: row.material ?? '',
    lengthCm: row.lengthCm ?? undefined,
    widthCm: row.widthCm ?? undefined,
    heightCm: row.heightCm ?? undefined,
    weightWithBox: row.weightWithBox,
    retailPrice: row.retailPrice ?? undefined,
    status: row.status,
    remark: row.remark ?? ''
  })
  fileList.value = buildFileList(row.images)
  imageUrls.value = (row.images || []).filter((u) => u.startsWith('/uploads/'))
  currentWorkName.value = row.workName ?? ''
  dialogVisible.value = true
}

/** 真正要落库的图片 URL（3~4 张，来自 imageUrls） */
function collectImages(): string[] {
  return imageUrls.value.filter((u) => u.startsWith('/uploads/'))
}

function beforeUpload(raw: UploadRawFile): boolean {
  if (!raw.type?.startsWith('image/')) {
    ElMessage.error('只能上传图片文件')
    return false
  }
  if (raw.size / 1024 / 1024 > 5) {
    ElMessage.error('单张图片不能超过 5MB')
    return false
  }
  return true
}

function onExceed() {
  ElMessage.warning('最多上传 4 张商品图片')
}

/** 用户移除某张图片时，从落库列表中同步删除（用 URL 反查） */
function handleRemove(file: UploadUserFile) {
  const url = (file.response || file.url) as string | undefined
  if (url) {
    imageUrls.value = imageUrls.value.filter((u) => u !== url)
  }
}

async function submitForm() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  const images = collectImages()
  if (images.length < 3) {
    ElMessage.warning('请至少上传 3 张商品图片（最多 4 张）')
    return
  }

  submitting.value = true
  try {
    const payload: FigureProductSaveParams = {
      name: form.name.trim(),
      code: form.code.trim() || undefined,
      barcode: form.barcode.trim() || undefined,
      manufacturerId: form.manufacturerId ?? null,
      brand: form.brand.trim() || undefined,
      series: form.series.trim() || undefined,
      characterName: form.characterName.trim() || undefined,
      // null 表示清空关联（同名厂商字段的约定：显式传 null 才会把库里写成 NULL）
      workId: form.workId ?? null,
      material: form.material.trim() || undefined,
      lengthCm: form.lengthCm,
      widthCm: form.widthCm,
      heightCm: form.heightCm,
      weightWithBox: form.weightWithBox as number,
      images,
      status: form.status,
      // 留空即不设建议零售价（后端按 null 处理，编辑时可清空）
      retailPrice: form.retailPrice ?? undefined,
      remark: form.remark.trim() || undefined
    }
    if (isEdit.value && editingId.value) {
      await updateProductApi(editingId.value, payload)
      ElMessage.success('保存成功')
    } else {
      await createProductApi(payload)
      ElMessage.success('新增成功')
    }
    dialogVisible.value = false
    fetchList()
  } finally {
    submitting.value = false
  }
}

async function toggleStatus(row: FigureProduct) {
  const next = row.status === 1 ? 0 : 1
  try {
    await updateProductStatusApi(row.id, next)
    row.status = next
    ElMessage.success(next === 1 ? '已启用' : '已停用')
  } catch {
    // 拦截器已提示
  }
}

async function handleDelete(row: FigureProduct) {
  try {
    await ElMessageBox.confirm(
      `确定删除「${row.name}」这个商品吗？删除后列表不再显示（数据仍保留在库中）。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteProductApi(row.id)
    ElMessage.success('已删除')
    if (list.value.length === 1 && query.page > 1) {
      query.page -= 1
    }
    fetchList()
  } catch {
    // 拦截器已提示
  }
}

onMounted(() => {
  loadManufacturerOptions()
  loadWorkOptions()
  fetchList()
})
</script>

<template>
  <div class="page-container">
    <div class="card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Goods /></el-icon>
          商品维护 · 商品列表
        </h2>
        <div>
          <el-button type="primary" :disabled="!canManage" @click="openCreate">
            <el-icon><Plus /></el-icon>
            新增商品
          </el-button>
        </div>
      </div>

      <el-alert
        v-if="!canManage"
        type="info"
        show-icon
        :closable="false"
        style="margin-bottom: 16px"
        title="当前账号只能查看商品，录入或修改请联系管理员或主管"
      />

      <div class="filter-bar">
        <el-input v-model="query.name" placeholder="商品名称" clearable style="width: 160px" @keyup.enter="handleSearch" @clear="handleSearch" />
        <el-input v-model="query.code" placeholder="SKU" clearable style="width: 130px" @keyup.enter="handleSearch" @clear="handleSearch" />
        <el-input v-model="query.barcode" placeholder="条形码" clearable style="width: 140px" @keyup.enter="handleSearch" @clear="handleSearch" />
        <el-select
          v-model="query.manufacturerId"
          class="brand-filter"
          placeholder="全部厂商"
          clearable
          filterable
          style="width: 180px"
          @change="handleSearch"
        >
          <el-option
            v-for="m in filterManufacturerOptions"
            :key="m.id"
            :label="m.name"
            :value="m.id"
          />
        </el-select>
        <el-input v-model="query.series" placeholder="系列" clearable style="width: 140px" @keyup.enter="handleSearch" @clear="handleSearch" />
        <el-input v-model="query.characterName" placeholder="角色名" clearable style="width: 140px" @keyup.enter="handleSearch" @clear="handleSearch" />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="handleSearch">
          <el-option label="启用" :value="1" />
          <el-option label="停用" :value="0" />
        </el-select>

        <el-button type="primary" @click="handleSearch">
          <el-icon><Search /></el-icon>
          查询
        </el-button>
        <el-button @click="handleReset">
          <el-icon><Refresh /></el-icon>
          重置
        </el-button>
      </div>

      <el-table v-loading="loading" :data="list" border stripe class="product-table">
        <el-table-column label="图片" width="144">
          <template #default="{ row }">
            <div v-if="row.images && row.images.length" class="img-gallery">
              <el-image
                v-for="(url, i) in row.images.slice(0, 3)"
                :key="i"
                :src="url"
                :preview-src-list="row.images"
                :initial-index="i"
                preview-teleported
                fit="cover"
                class="thumb"
              />
              <span v-if="row.images.length > 3" class="more">+{{ row.images.length - 3 }}</span>
            </div>
            <span v-else class="no-img">暂无图片</span>
          </template>
        </el-table-column>
        <el-table-column label="商品名称" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="name-cell">
              <span class="pname">{{ row.name }}</span>
              <span v-if="row.code" class="pcode">{{ row.code }}</span>
              <span v-if="row.barcode" class="pcode">条码 {{ row.barcode }}</span>
              <span v-if="row.workName" class="pwork">
                作品：{{ row.workName }}<template v-if="row.workTypeText"> · {{ row.workTypeText }}</template>
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="品牌 / 系列" width="140">
          <template #default="{ row }">
            <div class="brand-cell">
              <!-- 厂牌 Logo 用固定比例的长方形缩略图：contain 完整显示，不裁切横版 Logo -->
              <span v-if="row.manufacturerLogo" class="brand-logo">
                <img :src="row.manufacturerLogo" :alt="row.brand || '厂商 Logo'" />
              </span>
              <div class="sub-cell">
                <span>{{ row.brand || '—' }}</span>
                <span class="muted">{{ row.series || '—' }}</span>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="规格（长×宽×高）" width="120">
          <template #default="{ row }">{{ row.specLabel || '—' }}</template>
        </el-table-column>
        <el-table-column label="建议零售价" width="92" align="right">
          <template #default="{ row }">
            <span v-if="row.retailPrice !== null && row.retailPrice !== undefined" class="retail-price">
              ¥{{ Number(row.retailPrice).toFixed(2) }}
            </span>
            <span v-else class="muted">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="带盒重量" width="82" align="center">
          <template #default="{ row }">
            <el-tooltip content="录入的重量包含外包装盒" placement="top">
              <span class="weight-tag">{{ row.weightWithBox }} <small>g</small></span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="66" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="124">
          <template #default="{ row }">{{ formatTime(row.updateTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="!canManage" @click="openEdit(row)">
              <el-icon><Edit /></el-icon>编辑
            </el-button>
            <el-button link type="primary" :disabled="!canManage" @click="toggleStatus(row)">
              {{ row.status === 1 ? '停用' : '启用' }}
            </el-button>
            <el-button link type="danger" :disabled="!canManage" @click="handleDelete(row)">
              <el-icon><Delete /></el-icon>删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          :current-page="query.page"
          :page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <!-- 新增 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑商品' : '新增商品'"
      width="720px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="商品名称" prop="name">
          <el-input v-model="form.name" placeholder="手办全称，如：初音未来 雪未来 1/7 手办" maxlength="200" show-word-limit />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="SKU 编码">
              <el-input
                v-model="form.code"
                :placeholder="isEdit ? '留空则沿用原编码' : '留空由系统自动生成'"
                maxlength="50"
                clearable
              />
              <div class="form-tip">
                {{ isEdit ? '系统唯一标识；留空不会清空，沿用原编码' : '系统内唯一标识；留空自动生成 FP000001 起的流水号' }}
              </div>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="条形码">
              <el-input v-model="form.barcode" placeholder="选填，如 4573346123456" maxlength="50" clearable />
              <div class="form-tip">品类条码（EAN/UPC），可留空；同类商品可共用</div>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="品牌">
          <el-select
            v-model="form.manufacturerId"
            placeholder="选择厂商"
            clearable
            filterable
            style="width: 100%"
            @change="handleManufacturerChange"
          >
            <el-option
              v-for="m in formManufacturerOptions"
              :key="m.id"
              :label="m.name"
              :value="m.id"
            >
              <span class="opt-row">
                <span v-if="m.logo" class="brand-logo brand-logo--sm">
                  <img :src="m.logo" :alt="m.name" />
                </span>
                <span>{{ m.name }}</span>
                <span v-if="m.country" class="opt-country">{{ m.country }}</span>
              </span>
            </el-option>
          </el-select>
          <div class="form-tip">选项来自厂商目录，厂商改名后商品品牌自动同步</div>
        </el-form-item>
        <el-form-item label="作品来自">
          <el-select
            v-model="form.workId"
            placeholder="选择作品，可搜作品名 / 原名"
            clearable
            filterable
            remote
            :remote-method="loadWorkOptions"
            :loading="workLoading"
            style="width: 100%"
          >
            <el-option v-for="w in formWorkOptions" :key="w.id" :label="w.name" :value="w.id">
              <span class="opt-row">
                <span>{{ w.name }}</span>
                <span v-if="w.workTypeText" class="opt-tag">{{ w.workTypeText }}</span>
                <span v-if="w.releaseYear" class="opt-country">{{ w.releaseYear }}</span>
              </span>
            </el-option>
          </el-select>
          <div class="form-tip">选项来自「目录维护 → 作品目录及维护」，作品改名后这里自动同步</div>
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="系列">
              <el-input v-model="form.series" placeholder="如 Scale / Nendoroid" maxlength="100" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="角色名">
              <el-input v-model="form.characterName" placeholder="如 初音未来" maxlength="100" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="材质">
          <el-input v-model="form.material" placeholder="如 PVC/ABS" maxlength="50" />
        </el-form-item>

        <el-form-item label="尺寸（cm）">
          <div class="inline-group">
            <span class="unit">长</span>
            <el-input-number v-model="form.lengthCm" :min="0" :precision="1" :step="0.5" :controls="false" style="width: 110px" />
            <span class="unit">宽</span>
            <el-input-number v-model="form.widthCm" :min="0" :precision="1" :step="0.5" :controls="false" style="width: 110px" />
            <span class="unit">高</span>
            <el-input-number v-model="form.heightCm" :min="0" :precision="1" :step="0.5" :controls="false" style="width: 110px" />
          </div>
        </el-form-item>

        <el-form-item label="带盒重量" prop="weightWithBox">
          <div class="inline-group">
            <el-input-number v-model="form.weightWithBox" :min="1" :step="50" :controls="true" style="width: 160px" />
            <span class="unit">g（含包装盒）</span>
          </div>
          <div class="form-tip">⚠️ 这里填写的是<strong>含外包装盒</strong>的重量，不是手办净重，用于物流计费与仓储估算</div>
        </el-form-item>

        <el-form-item label="建议零售价">
          <div class="retail-block">
            <span class="unit">¥</span>
            <el-input-number
              v-model="form.retailPrice"
              :min="0"
              :precision="2"
              :step="10"
              :controls="false"
              style="width: 160px"
            />
            <span class="form-tip inline">选填；录单选该商品时带出为单价，成交价低于它需主管审批</span>
          </div>
        </el-form-item>

        <el-form-item label="商品图片">
          <div class="upload-wrap">
            <el-upload
              v-model:file-list="fileList"
              list-type="picture-card"
              :limit="4"
              :multiple="true"
              accept="image/*"
              :before-upload="beforeUpload"
              :on-exceed="onExceed"
              :on-remove="handleRemove"
              :http-request="customUpload"
            >
              <el-icon><Plus /></el-icon>
            </el-upload>
            <div class="form-tip">
              <el-icon><ScaleToOriginal /></el-icon>
              需上传 <strong>3~4 张</strong> 商品图片（JPG / PNG / GIF / WEBP，单张 ≤ 5MB），用于详情与展示
            </div>
          </div>
        </el-form-item>

        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>

        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit placeholder="规格差异、限定版说明等" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">保存</el-button>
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

.inline-group {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.unit {
  font-size: 13px;
  color: #606266;
}

.form-tip {
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.6;
  margin-top: 6px;
  display: flex;
  align-items: center;
  gap: 4px;
}

.weight-tag {
  font-weight: 600;
  color: #e6a23c;
  font-size: 15px;
}

.product-table {
  width: 100%;
}

/* 列较多：收紧单元格左右内边距，1440 宽度下完整展示操作列（不横向滚动） */
.product-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

.product-table :deep(.el-table__body .el-button + .el-button) {
  margin-left: 6px;
}

.img-gallery {
  display: flex;
  align-items: center;
  gap: 4px;
}

.thumb {
  width: 40px;
  height: 40px;
  box-sizing: border-box;
  border-radius: 4px;
  overflow: hidden;
  border: 1px solid #ebeef5;
}

.more {
  font-size: 12px;
  color: #909399;
  background: #f4f4f5;
  border-radius: 4px;
  padding: 0 4px;
}

.no-img {
  font-size: 12px;
  color: #c0c4cc;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.pname {
  font-weight: 500;
  color: #303133;
}

.pcode {
  font-size: 12px;
  color: #909399;
}

.pwork {
  font-size: 12px;
  color: #a8abb2;
}

.sub-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.brand-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

/*
 * 厂牌 Logo 缩略图：固定长方形（宽 > 高），白底细边框。
 * 用 contain 而不是 cover —— 厂牌 Logo 多为横版，cover 会把两侧裁掉只剩中间一截。
 */
.brand-logo {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 24px;
  padding: 2px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 3px;
  overflow: hidden;
  box-sizing: border-box;
}

.brand-logo img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.brand-logo--sm {
  width: 30px;
  height: 20px;
  padding: 1px;
}

.opt-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.opt-country {
  margin-left: auto;
  font-size: 12px;
  color: #a8abb2;
}

.opt-tag {
  font-size: 11px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 9px;
  padding: 0 6px;
  line-height: 16px;
}

.muted {
  font-size: 12px;
  color: #909399;
}

.retail-block {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.form-tip.inline {
  margin-top: 0;
}

.retail-price {
  font-variant-numeric: tabular-nums;
  font-weight: 600;
  color: #303133;
}

.upload-wrap {
  width: 100%;
}
</style>
