<!-- 储值卡充值 → 储值卡模板列表（模板管理 / 查询 / 启停 / 删除） -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><CreditCard /></el-icon>
          储值卡模板列表
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canManage" type="primary" :icon="Plus" @click="goCreate">新增模板</el-button>
        </div>
      </div>
      <p class="page-desc">
        储值卡充值模板定义充值档位规则：充多少送多少（例如充 500 送 100，到账 600）、有效期多久（固定月数或长期有效）、
        每张售出的卡可申请一次延期时顺延几个月。只有启用中的模板能用于售卡；已有售卡记录的模板不能删除，可改为停用。
        查询对所有登录用户开放，新建 / 编辑 / 启停 / 删除限主管级及以上。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">模板总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">个</span></div>
          <div class="kpi-sub">含启用与停用</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">启用中</div>
          <div class="kpi-value tone-green">{{ summary.enabled }}<span class="kpi-unit">个</span></div>
          <div class="kpi-sub">可用于售卡</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">已停用</div>
          <div class="kpi-value tone-orange">{{ summary.disabled }}<span class="kpi-unit">个</span></div>
          <div class="kpi-sub">不再出现在售卡下拉</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">长期有效</div>
          <div class="kpi-value tone-blue">{{ summary.longTerm }}<span class="kpi-unit">个</span></div>
          <div class="kpi-sub">不受时间限制、无到期日</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="模板名称关键字"
          clearable
          style="width: 240px"
          :prefix-icon="Search"
          class="tpl-keyword-input"
          @keyup.enter="handleSearch"
        />
        <el-select
          v-model="query.status"
          placeholder="模板状态"
          clearable
          style="width: 132px"
          class="tpl-status-filter"
          @change="handleSearch"
        >
          <el-option label="启用" :value="1" />
          <el-option label="停用" :value="0" />
        </el-select>
        <el-select v-model="query.sortBy" style="width: 168px" class="tpl-sort-select" @change="handleSearch">
          <el-option label="最近创建" value="createDesc" />
          <el-option label="最早创建" value="createAsc" />
          <el-option label="充值金额从高到低" value="payAmountDesc" />
        </el-select>
        <el-button type="primary" :icon="Search" class="tpl-search-btn" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" class="tpl-reset-btn" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="tpl-table">
        <el-table-column label="模板名称" min-width="196">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="tpl-name">{{ row.name }}</span>
              <span v-if="row.remark" class="muted small remark-text" :title="row.remark">{{ row.remark }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="充值金额" width="112" align="right">
          <template #default="{ row }">
            <span class="money">¥{{ money(row.payAmount) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="赠送金额" width="112" align="right">
          <template #default="{ row }">
            <span v-if="Number(row.bonusAmount) > 0" class="money bonus">+¥{{ money(row.bonusAmount) }}</span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>

        <el-table-column label="到账金额" width="120" align="right">
          <template #default="{ row }">
            <b class="money total">¥{{ money(row.totalAmount) }}</b>
          </template>
        </el-table-column>

        <el-table-column label="有效期" width="112" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.longTerm" type="primary" size="small" effect="light">长期有效</el-tag>
            <span v-else>{{ row.validityText }}</span>
          </template>
        </el-table-column>

        <el-table-column label="延期规则" min-width="164">
          <template #default="{ row }">
            <span v-if="row.extendable">可延期 {{ row.extendMonths }} 个月（限 1 次）</span>
            <span v-else class="muted">不支持延期</span>
          </template>
        </el-table-column>

        <el-table-column label="已售卡" width="82" align="center">
          <template #default="{ row }">
            <span :class="row.usedCount > 0 ? 'used-strong' : 'muted'">{{ row.usedCount }} 张</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="84" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small" effect="light">
              {{ row.statusText }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="156" align="center" fixed="right">
          <template #default="{ row }">
            <div class="op-bar">
              <el-tooltip content="查看详情" placement="top" :show-after="200">
                <el-button class="op-icon" circle text aria-label="查看详情" @click="openDetail(row)">
                  <el-icon><View /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip v-if="row.canEdit" content="编辑模板" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="primary" aria-label="编辑模板" @click="goEdit(row)">
                  <el-icon><EditPen /></el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip
                v-if="row.canToggle"
                :content="row.status === 1 ? '停用模板' : '启用模板'"
                placement="top"
                :show-after="200"
              >
                <el-button
                  class="op-icon"
                  circle
                  text
                  :type="row.status === 1 ? 'warning' : 'success'"
                  :aria-label="row.status === 1 ? '停用模板' : '启用模板'"
                  @click="handleToggle(row)"
                >
                  <el-icon>
                    <CircleClose v-if="row.status === 1" />
                    <CircleCheck v-else />
                  </el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip
                v-if="row.canToggle && !row.canDelete"
                :content="`已有 ${row.usedCount} 张售卡记录，不能删除（可停用）`"
                placement="top"
                :show-after="200"
              >
                <span class="op-disabled">
                  <el-button class="op-icon" circle text disabled aria-label="删除模板">
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </span>
              </el-tooltip>
              <el-tooltip v-else-if="row.canDelete" content="删除模板" placement="top" :show-after="200">
                <el-button class="op-icon" circle text type="danger" aria-label="删除模板" @click="handleDelete(row)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </el-tooltip>
            </div>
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

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" size="520px" destroy-on-close>
      <template #header>
        <div class="drawer-head">
          <span class="drawer-title">储值卡模板详情</span>
          <el-tag
            v-if="detail"
            :type="detail.status === 1 ? 'success' : 'info'"
            size="small"
            effect="light"
          >
            {{ detail.statusText }}
          </el-tag>
        </div>
      </template>

      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-descriptions :column="2" border size="small" class="detail-desc">
            <el-descriptions-item label="模板名称" :span="2">{{ detail.name }}</el-descriptions-item>
            <el-descriptions-item label="充值金额">¥{{ money(detail.payAmount) }}</el-descriptions-item>
            <el-descriptions-item label="赠送金额">
              {{ Number(detail.bonusAmount) > 0 ? `+¥${money(detail.bonusAmount)}` : '不赠送' }}
            </el-descriptions-item>
            <el-descriptions-item label="到账金额">
              <b class="sum-pay">¥{{ money(detail.totalAmount) }}</b>
            </el-descriptions-item>
            <el-descriptions-item label="有效期">{{ detail.validityText }}</el-descriptions-item>
            <el-descriptions-item label="延期规则" :span="2">
              {{ detail.extendable ? `每张卡可申请一次延期，顺延 ${detail.extendMonths} 个月` : '不支持延期' }}
            </el-descriptions-item>
            <el-descriptions-item label="已售卡数量">{{ detail.usedCount }} 张</el-descriptions-item>
            <el-descriptions-item label="创建人">{{ detail.operator || '—' }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ dateTimeOf(detail.createTime) || '—' }}</el-descriptions-item>
            <el-descriptions-item label="更新时间">{{ dateTimeOf(detail.updateTime) || '—' }}</el-descriptions-item>
            <el-descriptions-item v-if="detail.remark" label="备注" :span="2">{{ detail.remark }}</el-descriptions-item>
          </el-descriptions>

          <div class="flow-tip">
            <div class="flow-tip-title">规则说明</div>
            <div>
              客户购买时按模板规则拍快照：实付 {{ detail.payAmount != null ? `¥${money(detail.payAmount)}` : '—' }}，
              到账 ¥{{ money(detail.totalAmount) }}（含赠送 ¥{{ money(detail.bonusAmount) }}）。
              有效期从购买时间起算{{ detail.longTerm ? '：长期有效，无到期日' : `：${detail.validityText}后到期` }}；
              {{ detail.extendable ? `每张卡可申请一次延期，延期时到期时间顺延 ${detail.extendMonths} 个月。` : '该模板不支持延期。' }}
              模板修改只影响之后新卖出的卡，已售出的卡按售卡时快照执行。
            </div>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  CircleCheck,
  CircleClose,
  CreditCard,
  Delete,
  EditPen,
  Plus,
  Refresh,
  Search,
  View
} from '@element-plus/icons-vue'
import {
  changePrepaidTemplateStatusApi,
  deletePrepaidTemplateApi,
  getPrepaidTemplateApi,
  getPrepaidTemplateSummaryApi,
  pagePrepaidTemplatesApi,
  type PrepaidTemplate,
  type PrepaidTemplateQueryParams,
  type PrepaidTemplateSummary
} from '@/api/prepaid'
import { useUserStore } from '@/stores/user'
import { canMaintainPrepaidTemplate } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()
/** 模板维护限主管级及以上（与后端 requireManager 同源） */
const canManage = computed(() => canMaintainPrepaidTemplate(userStore.userInfo))

/* ==================== 统计 ==================== */

const summary = ref<PrepaidTemplateSummary>({ total: 0, enabled: 0, disabled: 0, longTerm: 0 })

async function fetchSummary() {
  try {
    summary.value = await getPrepaidTemplateSummaryApi()
  } catch {
    /* 统计失败不影响列表 */
  }
}

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<PrepaidTemplate[]>([])
const total = ref(0)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: undefined as number | undefined,
  sortBy: 'createDesc'
})

async function fetchList() {
  loading.value = true
  try {
    const params: PrepaidTemplateQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword.trim() || undefined,
      status: query.status,
      sortBy: query.sortBy
    }
    const data = await pagePrepaidTemplatesApi(params)
    // 删掉当页最后一条后页码可能越界：回到上一页重取
    if (data.records.length === 0 && query.page > 1 && data.total > 0) {
      query.page -= 1
      loading.value = false
      await fetchList()
      return
    }
    list.value = data.records
    total.value = data.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function refreshAll() {
  await Promise.all([fetchList(), fetchSummary()])
}

function handleSearch() {
  query.page = 1
  void fetchList()
}

function handleReset() {
  query.keyword = ''
  query.status = undefined
  query.sortBy = 'createDesc'
  query.page = 1
  void fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  void fetchList()
}

function goCreate() {
  router.push('/prepaid/template/create')
}

function goEdit(row: PrepaidTemplate) {
  router.push({ path: '/prepaid/template/create', query: { id: row.id } })
}

/* ==================== 启停 / 删除 ==================== */

async function handleToggle(row: PrepaidTemplate) {
  const toEnabled = row.status !== 1
  const action = toEnabled ? '启用模板' : '停用模板'
  try {
    await ElMessageBox.confirm(
      toEnabled
        ? `确定启用模板「${row.name}」吗？启用后即可在「客户购买储值卡」里选到该档位。`
        : `确定停用模板「${row.name}」吗？停用后不再出现在售卡下拉，已售出的卡不受影响。`,
      action,
      { type: toEnabled ? 'info' : 'warning', confirmButtonText: action, cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  try {
    await changePrepaidTemplateStatusApi(row.id, toEnabled ? 1 : 0)
    ElMessage.success(toEnabled ? '模板已启用' : '模板已停用')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

async function handleDelete(row: PrepaidTemplate) {
  try {
    await ElMessageBox.confirm(
      `确定删除模板「${row.name}」吗？删除后不可恢复；已有售卡记录的模板不能删除，只能停用。`,
      '删除模板',
      { type: 'warning', confirmButtonText: '删除模板', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  try {
    await deletePrepaidTemplateApi(row.id)
    ElMessage.success('模板已删除')
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 详情抽屉 ==================== */

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<PrepaidTemplate | null>(null)

async function openDetail(row: PrepaidTemplate) {
  detail.value = null
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await getPrepaidTemplateApi(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    detailLoading.value = false
  }
}

/* ==================== 展示辅助 ==================== */

function money(value?: number | null): string {
  const n = typeof value === 'number' ? value : Number(value) || 0
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function dateTimeOf(value?: string | null): string {
  if (!value) return ''
  return value.replace('T', ' ').slice(0, 16)
}

onMounted(async () => {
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

/* 筛选栏 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 16px;
}

.tpl-table {
  width: 100%;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  line-height: 1.5;
}

.tpl-name {
  font-weight: 600;
  color: #303133;
}

.remark-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}

.money {
  font-variant-numeric: tabular-nums;
}

.money.bonus {
  color: #67c23a;
}

.money.total {
  color: #e6a23c;
  font-size: 15px;
}

.used-strong {
  color: #303133;
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.muted.small {
  font-size: 11px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

/* 操作栏：圆形图标按钮，统一 28px 高、垂直居中（与订单 / 回收列表同一套样式） */
.op-bar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  height: 28px;
  line-height: 1;
  vertical-align: middle;
}

.op-bar .op-icon.el-button {
  width: 28px;
  height: 28px;
  min-height: 28px;
  padding: 0;
  margin: 0;
  border-radius: 8px;
  font-size: 16px;
}

.op-bar .op-icon.el-button + .op-icon.el-button {
  margin-left: 0;
}

.op-bar .op-icon.el-button:hover {
  background: #f0f2f5;
}

.op-bar .op-icon.el-button.is-text {
  color: #606266;
}

.op-bar .op-icon.el-button.is-text.el-button--primary {
  color: #409eff;
}

.op-bar .op-icon.el-button.is-text.el-button--success {
  color: #67c23a;
}

.op-bar .op-icon.el-button.is-text.el-button--warning {
  color: #e6a23c;
}

.op-bar .op-icon.el-button.is-text.el-button--danger {
  color: #f56c6c;
}

.op-disabled {
  display: inline-flex;
  vertical-align: middle;
}

/* 详情抽屉 */
.drawer-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.drawer-title {
  font-size: 17px;
  font-weight: 600;
  color: #303133;
}

.detail-body {
  min-height: 200px;
}

.detail-desc {
  width: 100%;
}

.sum-pay {
  color: #e6a23c;
  font-size: 15px;
}

.flow-tip {
  margin-top: 16px;
  padding: 12px;
  border: 1px solid #eef1f6;
  border-radius: 8px;
  background: #fafcff;
  font-size: 12px;
  color: #909399;
  line-height: 1.7;
}

.flow-tip-title {
  font-size: 13px;
  font-weight: 600;
  color: #606266;
  margin-bottom: 4px;
}
</style>
