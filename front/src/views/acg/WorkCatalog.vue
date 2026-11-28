<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Reading /></el-icon>
          目录维护
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="fetchList">刷新</el-button>
          <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增作品</el-button>
        </div>
      </div>
      <p class="page-desc">
        维护 ACG 作品主数据，供商品、订单等业务作为可选作品引用。
      </p>

      <div class="filter-bar">
        <el-input
          v-model="query.name"
          placeholder="作品名 / 原名"
          clearable
          style="width: 180px"
          :prefix-icon="Search"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.workType" placeholder="作品类型" clearable style="width: 120px">
          <el-option v-for="t in WORK_TYPES" :key="t.value" :label="t.label" :value="t.value" />
        </el-select>
        <el-select v-model="query.releaseStatus" placeholder="连载状态" clearable style="width: 120px">
          <el-option v-for="s in RELEASE_STATUSES" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-select v-model="query.status" placeholder="启用状态" clearable style="width: 120px">
          <el-option label="可选" :value="1" />
          <el-option label="停用" :value="0" />
        </el-select>
        <el-select v-model="query.sortBy" style="width: 170px">
          <el-option v-for="s in SORT_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="acg-table">
        <el-table-column label="封面" width="72">
          <template #default="{ row }">
            <el-image
              v-if="row.coverImage"
              :src="row.coverImage"
              :preview-src-list="[row.coverImage]"
              preview-teleported
              fit="cover"
              class="cover"
            />
            <div v-else class="cover cover-empty">{{ row.name.slice(0, 1) }}</div>
          </template>
        </el-table-column>

        <el-table-column label="作品" min-width="220">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="w-name">{{ row.name }}</span>
              <span class="muted ellipsis">{{ row.originalName || '—' }}</span>
              <span class="muted">
                {{ row.workCode || '未编号' }}<template v-if="row.releaseYear"> · {{ row.releaseYear }} 年</template>
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="类型" width="92">
          <template #default="{ row }">
            <el-tag :type="tagType(row.workType)" size="small" effect="light">
              {{ row.workTypeText }}
            </el-tag>
            <div class="muted mt4">{{ row.releaseStatusText }}</div>
          </template>
        </el-table-column>

        <el-table-column label="版权 / 制作" min-width="150">
          <template #default="{ row }">
            <div class="sub-cell">
              <span class="ellipsis">{{ row.ipOwner || '—' }}</span>
              <span class="muted ellipsis">{{ row.studio || '—' }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="标签" min-width="130">
          <template #default="{ row }">
            <div class="tags">
              <el-tag v-for="t in row.tags" :key="t" size="small" type="info" effect="plain">{{ t }}</el-tag>
              <span v-if="!row.tags.length" class="muted">—</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="76" align="center">
          <template #default="{ row }">
            <el-tag
              :type="row.status === 1 ? 'success' : 'info'"
              size="small"
              :class="{ 'status-clickable': canManage }"
              :title="canManage ? '点击切换可选 / 停用' : ''"
              @click="canManage && toggleStatus(row)"
            >
              {{ row.status === 1 ? '可选' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <template v-if="canManage">
              <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
              <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
            </template>
            <span v-else class="muted">只读</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          :current-page="query.page"
          :page-size="query.size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <!-- ============ 新增 / 编辑 ============ -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑作品' : '新增作品'"
      width="720px"
      top="6vh"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="作品名称" prop="name">
              <el-input v-model="form.name" placeholder="如：葬送的芙莉莲" maxlength="120" show-word-limit />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="作品编号">
              <el-input v-model="form.workCode" placeholder="如：ACG-006，可留空" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="原名">
              <el-input v-model="form.originalName" placeholder="日文 / 英文原名" maxlength="160" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="类型" prop="workType">
              <el-select v-model="form.workType" style="width: 100%">
                <el-option v-for="t in WORK_TYPES" :key="t.value" :label="t.label" :value="t.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="连载状态">
              <el-select v-model="form.releaseStatus" style="width: 100%">
                <el-option v-for="s in RELEASE_STATUSES" :key="s.value" :label="s.label" :value="s.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="发行年份">
              <el-input-number v-model="form.releaseYear" :min="1950" :max="2100" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="版权方">
              <el-input v-model="form.ipOwner" placeholder="如：集英社 / 米哈游" maxlength="100" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="制作公司">
              <el-input v-model="form.studio" placeholder="如：MAPPA / ufotable" maxlength="100" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="作者 / 原作">
              <el-input v-model="form.author" placeholder="如：芥见下下" maxlength="100" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-radio-group v-model="form.status">
                <el-radio :value="1">可选</el-radio>
                <el-radio :value="0">停用</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>

        <el-divider content-position="left">其他</el-divider>
        <el-form-item label="标签">
          <el-select
            v-model="form.tags"
            multiple
            filterable
            allow-create
            default-first-option
            placeholder="输入后回车创建，如：热血、战斗"
            style="width: 100%"
          >
            <el-option v-for="t in tagOptions" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="封面图">
          <div class="cover-uploader">
            <el-image
              v-if="form.coverImage"
              :src="form.coverImage"
              :preview-src-list="[form.coverImage]"
              preview-teleported
              fit="cover"
              class="cover-preview"
            />
            <div v-else class="cover-preview cover-empty">无封面</div>
            <div class="cover-actions">
              <el-upload
                :show-file-list="false"
                :http-request="uploadCover"
                :before-upload="beforeCoverUpload"
                accept="image/jpeg,image/png,image/gif,image/webp"
              >
                <el-button size="small" :loading="coverUploading">
                  {{ form.coverImage ? '更换封面' : '上传封面' }}
                </el-button>
              </el-upload>
              <el-button v-if="form.coverImage" size="small" text type="danger" @click="form.coverImage = ''">
                移除
              </el-button>
            </div>
            <div class="form-tip">JPG / PNG / WEBP，单张不超过 5MB</div>
          </div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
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
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Reading, Refresh, Search } from '@element-plus/icons-vue'
import axios from 'axios'
import {
  createAcgWorkApi,
  deleteAcgWorkApi,
  pageAcgWorksApi,
  updateAcgStatusApi,
  updateAcgWorkApi,
  type AcgWork,
  type AcgWorkQueryParams,
  type AcgWorkSaveParams
} from '@/api/acg'
import { useUserStore } from '@/stores/user'
import { canManageBusiness } from '@/utils/role'
import { getToken } from '@/utils/auth'
import { RELEASE_STATUSES, SORT_OPTIONS, WORK_TYPES, tagType } from './acgDict'

const userStore = useUserStore()
/** 管理员和主管可以维护作品，普通员工只读 */
const canManage = computed(() => canManageBusiness(userStore.userInfo))

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<AcgWork[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  name: '',
  workType: '',
  releaseStatus: '',
  status: undefined as number | undefined,
  sortBy: 'createDesc'
})

async function fetchList() {
  loading.value = true
  try {
    const params: AcgWorkQueryParams = {
      page: query.page,
      size: query.size,
      name: query.name || undefined,
      workType: query.workType || undefined,
      releaseStatus: query.releaseStatus || undefined,
      status: query.status,
      sortBy: query.sortBy
    }
    const data = await pageAcgWorksApi(params)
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
  query.workType = ''
  query.releaseStatus = ''
  query.status = undefined
  query.sortBy = 'createDesc'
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

/* ==================== 新增 / 编辑 ==================== */

const dialogVisible = ref(false)
const isEdit = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const coverUploading = ref(false)

const form = reactive({
  name: '',
  workCode: '',
  originalName: '',
  workType: 'ANIME',
  releaseStatus: 'ONGOING',
  ipOwner: '',
  studio: '',
  author: '',
  releaseYear: undefined as number | undefined,
  tags: [] as string[],
  coverImage: '',
  remark: '',
  status: 1
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入作品名称', trigger: 'blur' }],
  workType: [{ required: true, message: '请选择作品类型', trigger: 'change' }]
}

/** 已用过的标签，作为输入建议 */
const tagOptions = computed(() => Array.from(new Set(list.value.flatMap((w) => w.tags))).sort())

function resetForm() {
  Object.assign(form, {
    name: '',
    workCode: '',
    originalName: '',
    workType: 'ANIME',
    releaseStatus: 'ONGOING',
    ipOwner: '',
    studio: '',
    author: '',
    releaseYear: undefined,
    tags: [],
    coverImage: '',
    remark: '',
    status: 1
  })
}

function openCreate() {
  isEdit.value = false
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: AcgWork) {
  isEdit.value = true
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    workCode: row.workCode ?? '',
    originalName: row.originalName ?? '',
    workType: row.workType,
    releaseStatus: row.releaseStatus,
    ipOwner: row.ipOwner ?? '',
    studio: row.studio ?? '',
    author: row.author ?? '',
    releaseYear: row.releaseYear ?? undefined,
    tags: [...(row.tags ?? [])],
    coverImage: row.coverImage ?? '',
    remark: row.remark ?? '',
    status: row.status
  })
  dialogVisible.value = true
}

async function handleSubmit() {
  if (!formRef.value) return
  const ok = await formRef.value.validate().catch(() => false)
  if (!ok) return

  const params: AcgWorkSaveParams = {
    name: form.name.trim(),
    workCode: form.workCode || undefined,
    originalName: form.originalName || undefined,
    workType: form.workType,
    releaseStatus: form.releaseStatus,
    ipOwner: form.ipOwner || undefined,
    studio: form.studio || undefined,
    author: form.author || undefined,
    releaseYear: form.releaseYear,
    tags: form.tags,
    coverImage: form.coverImage || undefined,
    remark: form.remark || undefined,
    status: form.status
  }

  submitting.value = true
  try {
    if (isEdit.value && editingId.value) {
      await updateAcgWorkApi(editingId.value, params)
      ElMessage.success('保存成功')
    } else {
      await createAcgWorkApi(params)
      ElMessage.success('新增成功')
    }
    dialogVisible.value = false
    await fetchList()
  } catch {
    // 错误提示由 request 拦截器统一弹出
  } finally {
    submitting.value = false
  }
}

async function handleDelete(row: AcgWork) {
  try {
    await ElMessageBox.confirm(
      `确定删除《${row.name}》吗？删除后不再出现在商品、订单等业务的作品下拉中。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteAcgWorkApi(row.id)
    ElMessage.success('已删除')
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    await fetchList()
  } catch {
    /* 拦截器已提示 */
  }
}

async function toggleStatus(row: AcgWork) {
  const next = row.status === 1 ? 0 : 1
  try {
    await updateAcgStatusApi(row.id, next)
    ElMessage.success(next === 1 ? '已设为可选' : '已停用')
    await fetchList()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ---------- 封面上传 ---------- */

function beforeCoverUpload(file: File) {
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

async function uploadCover(options: any) {
  const fd = new FormData()
  fd.append('file', options.file)
  coverUploading.value = true
  try {
    const resp = await axios.post('/api/acg/upload', fd, {
      headers: { Authorization: `Bearer ${getToken() ?? ''}` }
    })
    const body = resp.data
    if (body && body.code === 200) {
      form.coverImage = body.data
      options.onSuccess?.(body.data)
      ElMessage.success('封面上传成功')
    } else {
      options.onError?.(new Error(body?.message || '上传失败'))
      ElMessage.error(body?.message || '封面上传失败')
    }
  } catch {
    options.onError?.(new Error('上传失败'))
    ElMessage.error('封面上传失败')
  } finally {
    coverUploading.value = false
  }
}

/* ==================== 生命周期 ==================== */

onMounted(() => {
  fetchList()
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

/* 筛选栏 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

/* 表格 */
.acg-table {
  width: 100%;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.w-name {
  font-weight: 500;
  color: #303133;
}

.sub-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.muted {
  font-size: 12px;
  color: #909399;
}

.mt4 {
  margin-top: 4px;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  display: block;
}

.cover {
  width: 48px;
  height: 62px;
  border-radius: 4px;
  overflow: hidden;
  border: 1px solid #ebeef5;
}

.cover-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f5f7fa;
  color: #c0c4cc;
  font-size: 18px;
  font-weight: 600;
}

.tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.status-clickable {
  cursor: pointer;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}

/* 表单 */
.cover-uploader {
  display: flex;
  align-items: flex-end;
  gap: 14px;
  flex-wrap: wrap;
}

.cover-preview {
  width: 72px;
  height: 96px;
  border-radius: 6px;
  border: 1px dashed #dcdfe6;
  overflow: hidden;
}

.cover-actions {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.form-tip {
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.6;
  margin-top: 4px;
}
</style>
