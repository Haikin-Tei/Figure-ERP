<template>
  <div class="record-container">
    <!-- 1. 顶部统计 -->
    <el-row :gutter="16" class="stat-row">
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">待入库单</div>
          <div class="stat-value pending">{{ summary.pendingCount ?? 0 }}</div>
          <div class="stat-tip">还没确认入库的单据</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月入库件数</div>
          <div class="stat-value in">{{ summary.monthQuantity ?? 0 }}</div>
          <div class="stat-tip">
            {{ summary.monthOrderCount ?? 0 }} 单 · {{ money(summary.monthAmount) }}
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月出库件数</div>
          <div class="stat-value out">{{ summary.monthOutboundQuantity ?? 0 }}</div>
          <div class="stat-tip">{{ summary.monthOutboundCount ?? 0 }} 单已出库</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月出库成本</div>
          <div class="stat-value amount">{{ money(summary.monthOutboundAmount) }}</div>
          <div class="stat-tip">按库位加权均价结转</div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 2. 筛选栏 -->
    <el-card shadow="never" class="filter-card">
      <div class="filter-bar">
        <el-input
          v-model="filterKeyword"
          placeholder="单号 / 供应商 / 手办名称"
          clearable
          style="width: 205px"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />

        <el-select
          v-model="filterDirection"
          placeholder="全部方向"
          clearable
          style="width: 118px"
          @change="handleDirectionChange"
        >
          <el-option v-for="d in directionOptions" :key="d.code" :label="d.label" :value="d.code" />
        </el-select>

        <el-select v-model="filterWarehouseId" placeholder="仓库" clearable filterable style="width: 150px" @change="handleSearch">
          <el-option
            v-for="w in warehouseOptions"
            :key="w.id"
            :label="`${w.warehouseName} (${w.warehouseCode})`"
            :value="w.id"
          />
        </el-select>

        <el-select v-model="filterType" placeholder="类型" clearable style="width: 120px" @change="handleSearch">
          <el-option v-for="t in filterTypeOptions" :key="t.code" :label="t.label" :value="t.code" />
        </el-select>

        <el-select v-model="filterStatus" placeholder="单据状态" clearable style="width: 112px" @change="handleSearch">
          <el-option v-for="s in filterStatusOptions" :key="s.code" :label="s.label" :value="s.code" />
        </el-select>

        <el-date-picker
          v-model="filterDateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 225px"
          @change="handleSearch"
        />

        <el-button type="primary" @click="handleSearch">
          <el-icon><Search /></el-icon>
          查询
        </el-button>
        <el-button @click="handleReset">
          <el-icon><RefreshLeft /></el-icon>
          重置
        </el-button>

        <div class="flex-grow"></div>

        <el-button type="primary" :disabled="!canManage" @click="handleCreate('IN')">
          <el-icon><Plus /></el-icon>
          新增入库单
        </el-button>
        <el-button type="warning" :disabled="!canManage" @click="handleCreate('OUT')">
          <el-icon><Minus /></el-icon>
          新增出库单
        </el-button>
      </div>
    </el-card>

    <el-alert
      v-if="!canManage"
      type="info"
      show-icon
      :closable="false"
      style="margin-bottom: 12px"
      title="当前账号只能查看出入库记录，新增 / 修改 / 确认请联系管理员或主管"
    />

    <!-- 3. 列表 -->
    <BaseTable
      :data="list"
      :columns="columns"
      :loading="loading"
      :pagination="true"
      :total="total"
      :current-page="query.page"
      :page-size="query.size"
      @pagination-change="handlePaginationChange"
    >
      <template #inboundNo="scope">
        <div class="no-cell">
          <span class="order-no">{{ scope.row.inboundNo }}</span>
          <el-tag v-if="scope.row.status === 'D'" size="small" type="warning" effect="plain">草稿</el-tag>
        </div>
        <!-- 转储标记放时间行，单号那行留给单号本身，避免转储台账的长单号被挤成两行 -->
        <div class="time-sub">
          {{ formatTime(scope.row.inboundTime) }}
          <el-tooltip v-if="scope.row.transferId" content="由转储单自动生成，作废请到「转储」页" placement="top">
            <el-tag size="small" type="info" effect="plain" class="transfer-tag">转储</el-tag>
          </el-tooltip>
        </div>
      </template>

      <template #direction="scope">
        <el-tag size="small" :type="scope.row.direction === 'OUT' ? 'warning' : 'success'" effect="plain">
          {{ scope.row.directionText || (scope.row.direction === 'OUT' ? '出库' : '入库') }}
        </el-tag>
      </template>

      <template #inboundType="scope">
        <el-tag size="small" :type="typeTagType(scope.row.inboundType)" effect="plain">
          {{ scope.row.inboundTypeText || typeLabel(scope.row.inboundType) }}
        </el-tag>
      </template>

      <template #productSummary="scope">
        <span class="product-summary">{{ scope.row.productSummary || '-' }}</span>
      </template>

      <template #totalQuantity="scope">
        <div class="amount-cell">
          <span class="qty" :class="scope.row.direction === 'OUT' ? 'qty-out' : 'qty-in'">
            {{ scope.row.direction === 'OUT' ? '-' : '+' }}{{ scope.row.totalQuantity ?? 0 }}<span class="unit"> 件</span>
          </span>
          <span class="amount-text">{{ money(scope.row.totalAmount) }}</span>
        </div>
      </template>

      <template #warehouse="scope">
        <div class="warehouse-cell">
          <span class="warehouse-name">{{ scope.row.warehouseName || '仓库已删除' }}</span>
          <span class="warehouse-sub">{{ scope.row.shelfCode || '未指定货架' }}</span>
        </div>
      </template>

      <template #remark="scope">
        <el-tooltip :content="scope.row.remark || '—'" placement="top" :show-after="400">
          <span class="ellipsis-text">{{ scope.row.remark || '-' }}</span>
        </el-tooltip>
      </template>

      <template #status="scope">
        <el-tag size="small" :type="statusTagType(scope.row.status)">
          {{ scope.row.statusText || statusLabel(scope.row.status) }}
        </el-tag>
      </template>

      <template #action="scope">
        <!-- 用 flex 容器统一对齐：el-dropdown 默认 vertical-align: top，
             和相邻 link 按钮混排时会比「详情」高 2~3px，看着一行高一行低 -->
        <div class="action-cell">
          <el-button link type="primary" size="small" @click="handleDetail(scope.row)">详情</el-button>
          <el-button
            v-if="scope.row.direction !== 'OUT' && scope.row.status === 'D' && !scope.row.transferId"
            link
            type="primary"
            size="small"
            :disabled="!canManage"
            @click="handleEdit(scope.row)"
          >
            编辑
          </el-button>
          <!-- 状态类操作收进「更多」，一是避免误点，二是别把表格挤到横向滚动 -->
          <el-dropdown
            v-if="rowActions(scope.row).length"
            trigger="click"
            @command="(cmd: string) => handleCommand(cmd, scope.row)"
          >
            <el-button link type="primary" size="small" class="more-trigger">
              更多
              <el-icon class="el-icon--right"><ArrowDown /></el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item
                  v-for="(a, idx) in rowActions(scope.row)"
                  :key="a"
                  :command="a"
                  :divided="idx > 0"
                >
                  {{ ACTION_LABEL[a] }}
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </template>
    </BaseTable>

    <!-- 4. 新增 / 编辑出入库单（同一套弹窗，靠方向切换字段与明细来源） -->
    <el-dialog
      v-model="formVisible"
      :title="dialogTitle"
      width="1120px"
      top="6vh"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-alert
        v-if="form.direction === 'OUT'"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        title="出库单保存即扣减库存、不能修改；填错了请作废后重新开单。成本按所选库位的加权均价自动结转。"
      />

      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item :label="`${dirText}单号`" prop="inboundNo">
              <el-input
                v-model="form.inboundNo"
                :placeholder="`留空自动生成，如 ${form.direction === 'OUT' ? 'CK' : 'RK'}202611070001`"
                maxlength="50"
              />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item :label="`${dirText}类型`" prop="inboundType">
              <el-select v-model="form.inboundType" placeholder="请选择类型" style="width: 100%">
                <el-option v-for="t in formTypeOptions" :key="t.code" :label="t.label" :value="t.code" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item :label="`${dirText}时间`" prop="inboundTime">
              <el-date-picker
                v-model="form.inboundTime"
                type="datetime"
                placeholder="默认当前时间"
                value-format="YYYY-MM-DD HH:mm:ss"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item :label="`${dirText}仓库`" prop="warehouseId">
              <el-select
                v-model="form.warehouseId"
                placeholder="请选择仓库"
                filterable
                style="width: 100%"
                @change="handleWarehouseChange"
              >
                <el-option
                  v-for="w in warehouseOptions"
                  :key="w.id"
                  :label="`${w.warehouseName} (${w.warehouseCode})`"
                  :value="w.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item :label="`${dirText}货架`">
              <div class="shelf-hint">在下方明细里逐行选，可跨多个货架</div>
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col v-if="form.direction !== 'OUT'" :span="8">
            <el-form-item label="供应商">
              <el-select
                v-model="form.supplierId"
                filterable
                clearable
                placeholder="从供应商目录选择"
                style="width: 100%"
              >
                <el-option
                  v-for="s in supplierOptions"
                  :key="s.id"
                  :label="s.masked ? `${s.name}（已脱敏）` : s.name"
                  :value="s.id"
                >
                  <span class="opt-name">{{ s.name }}</span>
                  <span class="opt-type">{{ s.typeText }}</span>
                </el-option>
              </el-select>
              <!-- 目录里没有的临时渠道：允许手工填，后端按自由文本存 -->
              <el-input
                v-if="!form.supplierId"
                v-model="form.supplier"
                placeholder="或手工填写名称（不入目录）"
                maxlength="100"
                class="sup-manual"
              />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="经办人">
              <el-input v-model="form.operator" placeholder="默认当前登录用户" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="form.direction === 'OUT' ? 16 : 8">
            <el-form-item :label="form.direction === 'OUT' ? '出库原因 / 去向' : '备注'">
              <el-input
                v-model="form.remark"
                :placeholder="form.direction === 'OUT' ? '如「发往京东仓」「外箱破损，已报废」' : '选填'"
                maxlength="500"
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <!-- 手办明细 -->
      <div class="items-head">
        <span class="items-title">手办明细</span>
        <span class="items-tip">{{ itemsTip }}</span>
        <div class="flex-grow"></div>
        <el-button type="primary" plain size="small" style="min-width: 96px" :disabled="itemsAddDisabled" @click="addItem">
          添加手办
        </el-button>
      </div>

      <el-table v-loading="stockRowsLoading" :data="form.items" border size="small" class="items-table">
        <el-table-column label="手办" min-width="215">
          <template #default="{ row }">
            <!-- 出库：按手办聚合该仓库的全部库存，一个手办只出现一次，选完再挑货架 -->
            <el-select
              v-if="form.direction === 'OUT'"
              v-model="row.productId"
              placeholder="从该仓库现有库存中选择"
              filterable
              clearable
              :disabled="!form.warehouseId"
              style="width: 100%"
              @change="(v: number) => handleStockProductChange(row, v)"
            >
              <el-option
                v-for="p in stockProductOptions"
                :key="p.productId"
                :label="p.productCode ? `${p.productName}（${p.productCode}）` : p.productName"
                :value="p.productId"
              >
                <span class="option-name">{{ p.productName }}</span>
                <span class="option-extra">
                  <span v-if="p.productOffline" class="offline-tag">已下架</span>
                  {{ p.shelfCount }} 个货架 · 共 {{ p.quantity }} 件
                </span>
              </el-option>
            </el-select>
            <!-- 入库：从商品档案里搜 -->
            <el-select
              v-else
              v-model="row.productId"
              placeholder="搜索手办名称或货号"
              filterable
              clearable
              style="width: 100%"
              @change="(v: number) => handleProductChange(row, v)"
            >
              <el-option
                v-for="p in productOptions"
                :key="p.id"
                :label="p.code ? `${p.name}（${p.code}）` : p.name"
                :value="p.id"
              >
                <span class="option-name">{{ p.name }}</span>
                <span v-if="p.code" class="option-code">{{ p.code }}</span>
              </el-option>
            </el-select>
          </template>
        </el-table-column>

        <!-- 货架跟着「手办」走：出库只列这款手办实际有货的货架，入库列该仓库全部货架 -->
        <el-table-column label="货架" width="142">
          <template #default="{ row }">
            <el-select
              v-model="row.shelfId"
              :placeholder="row.productId ? '请选择货架' : '先选手办'"
              filterable
              :disabled="!row.productId"
              size="small"
              style="width: 100%"
              @change="() => handleRowShelfChange(row)"
            >
              <el-option
                v-for="s in rowShelfOptions(row)"
                :key="s.value"
                :label="s.label"
                :value="s.value"
              />
            </el-select>
            <div v-if="form.direction === 'OUT' && row.productId && row.shelfId === undefined" class="cell-tip">
              选货架后才知道可用量
            </div>
          </template>
        </el-table-column>

        <el-table-column v-if="form.direction === 'OUT'" label="可用" width="80" align="center">
          <template #default="{ row }">
            <span :class="row.available ? 'available' : 'muted'">{{ row.available ?? 0 }} 件</span>
          </template>
        </el-table-column>

        <el-table-column label="数量" width="112" align="center">
          <template #default="{ row }">
            <el-input-number
              v-model="row.quantity"
              :min="1"
              :max="form.direction === 'OUT' ? Math.max(row.available || 1, 1) : 99999"
              size="small"
              controls-position="right"
            />
          </template>
        </el-table-column>

        <!-- 出库成本由后端按库位均价结转，这里只展示，不给人改 -->
        <el-table-column v-if="form.direction === 'OUT'" label="成本单价" width="108" align="right">
          <template #default="{ row }">
            <span class="muted">{{ money(row.avgCost) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-else label="单价（元）" width="140" align="center">
          <template #default="{ row }">
            <el-input-number
              v-model="row.unitPrice"
              :min="0"
              :max="9999999"
              :precision="2"
              :step="10"
              size="small"
              controls-position="right"
            />
          </template>
        </el-table-column>

        <el-table-column label="小计" width="100" align="right">
          <template #default="{ row }">
            <span class="amount-text">{{ money(rowAmount(row)) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="备注" min-width="120">
          <template #default="{ row }">
            <el-input v-model="row.remark" placeholder="选填" maxlength="255" size="small" />
          </template>
        </el-table-column>

        <el-table-column label="操作" width="64" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" size="small" @click="removeItem($index)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="items-total">
        共 <b>{{ form.items.length }}</b> 款、<b>{{ formTotalQuantity }}</b> 件，合计
        <b class="amount-text">{{ money(formTotalAmount) }}</b>
      </div>

      <template #footer>
        <span class="dialog-footer">
          <el-button @click="formVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="handleSave">
            {{ form.direction === 'OUT' ? '确认出库' : '保存' }}
          </el-button>
        </span>
      </template>
    </el-dialog>

    <!-- 5. 详情抽屉 -->
    <el-drawer v-model="detailVisible" :title="`${detailDirText}单详情`" size="820px">
      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-alert
            v-if="detail.transferId"
            type="info"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            title="这条记录由转储单自动生成，不能单独修改或作废，请到「转储」页处理整张转储单"
          />

          <el-descriptions :column="2" border size="small">
            <el-descriptions-item :label="`${detailDirText}单号`">{{ detail.inboundNo }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag size="small" :type="statusTagType(detail.status)">
                {{ detail.statusText || statusLabel(detail.status) }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="方向">
              <el-tag size="small" :type="detail.direction === 'OUT' ? 'warning' : 'success'" effect="plain">
                {{ detail.directionText || (detail.direction === 'OUT' ? '出库' : '入库') }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item :label="`${detailDirText}类型`">
              {{ detail.inboundTypeText || typeLabel(detail.inboundType) }}
            </el-descriptions-item>
            <el-descriptions-item :label="`${detailDirText}时间`">{{ formatTime(detail.inboundTime) }}</el-descriptions-item>
            <el-descriptions-item label="经办人">{{ detail.operator || '-' }}</el-descriptions-item>
            <el-descriptions-item :label="`${detailDirText}仓库`">
              {{ detail.warehouseName || '仓库已删除' }}
              <span v-if="detail.warehouseCode" class="muted">({{ detail.warehouseCode }})</span>
            </el-descriptions-item>
            <el-descriptions-item :label="`${detailDirText}货架`">
              {{ detail.shelfCode || '未指定货架' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.direction !== 'OUT'" label="供应商">
              {{ detail.supplier || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ formatTime(detail.createTime) }}</el-descriptions-item>
            <el-descriptions-item label="更新时间">{{ formatTime(detail.updateTime) }}</el-descriptions-item>
            <el-descriptions-item :label="detail.direction === 'OUT' ? '出库原因 / 去向' : '备注'" :span="2">
              {{ detail.remark || '-' }}
            </el-descriptions-item>
          </el-descriptions>

          <div class="detail-title">手办明细</div>
          <el-table :data="detail.items || []" border size="small">
            <el-table-column label="手办" min-width="200">
              <template #default="{ row }">
                <div class="detail-product">{{ row.productName }}</div>
                <div v-if="row.productCode" class="muted">{{ row.productCode }}</div>
              </template>
            </el-table-column>
            <el-table-column label="货架" width="110">
              <template #default="{ row }">
                <span>{{ row.shelfCode || '未指定货架' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="数量" width="90" align="center" prop="quantity" />
            <el-table-column :label="detail.direction === 'OUT' ? '成本单价' : '单价'" width="110" align="right">
              <template #default="{ row }">{{ money(row.unitPrice) }}</template>
            </el-table-column>
            <el-table-column label="小计" width="110" align="right">
              <template #default="{ row }">
                <span class="amount-text">{{ money(row.amount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="备注" min-width="110">
              <template #default="{ row }">{{ row.remark || '-' }}</template>
            </el-table-column>
          </el-table>

          <div class="items-total">
            共 <b>{{ detail.itemCount ?? 0 }}</b> 款、<b>{{ detail.totalQuantity ?? 0 }}</b> 件，合计
            <b class="amount-text">{{ money(detail.totalAmount) }}</b>
          </div>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Search, RefreshLeft, Plus, Minus, ArrowDown } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import BaseTable from '@/components/common/BaseTable.vue'
import type { Column } from '@/types/common'
import {
  cancelInboundApi,
  confirmInboundApi,
  createInboundApi,
  deleteInboundApi,
  getInboundApi,
  getInboundDictsApi,
  getInboundSummaryApi,
  pageInboundsApi,
  updateInboundApi,
  type DictOption,
  type InboundOrder,
  type InboundSaveParams,
  type InboundSummary,
  type StockDirectionCode
} from '@/api/inbound'
import { getStockRowsApi, type StockRow } from '@/api/stock'
import { pageWarehousesApi, type Warehouse } from '@/api/warehouse'
import { pageShelvesApi, type Shelf } from '@/api/shelf'
import { pageProductsApi, type FigureProduct } from '@/api/product'
import { getSupplierOptionsApi, type SupplierOption } from '@/api/supplier'
import { useUserStore } from '@/stores/user'
import { canManageBusiness } from '@/utils/role'

const router = useRouter()
const userStore = useUserStore()

/** 管理员和主管可以维护出入库记录，普通员工只读 */
const canManage = computed(() => canManageBusiness(userStore.userInfo))

/* ---------------- 字典 ---------------- */
// 默认值先写死一份，接口回来之前页面也不会空着；拿到后端字典后覆盖
const directionOptions = ref<DictOption[]>([
  { code: 'IN', label: '入库' },
  { code: 'OUT', label: '出库' }
])
const typeOptionsIn = ref<DictOption[]>([
  { code: 'P', label: '采购入库' },
  { code: 'R', label: '退货入库' },
  { code: 'T', label: '调拨入库' },
  { code: 'O', label: '其他入库' }
])
const typeOptionsOut = ref<DictOption[]>([
  { code: 'S', label: '销售出库' },
  { code: 'D', label: '报损出库' },
  { code: 'U', label: '领用出库' },
  { code: 'A', label: '盘点盘亏' }
])
const statusOptionsIn = ref<DictOption[]>([
  { code: 'D', label: '待入库' },
  { code: 'C', label: '已入库' },
  { code: 'X', label: '已作废' }
])
const statusOptionsOut = ref<DictOption[]>([
  { code: 'C', label: '已出库' },
  { code: 'X', label: '已作废' }
])

async function fetchDicts() {
  try {
    const d = await getInboundDictsApi()
    if (d.directions?.length) directionOptions.value = d.directions
    if (d.types?.length) typeOptionsIn.value = d.types
    if (d.outboundTypes?.length) typeOptionsOut.value = d.outboundTypes
    if (d.statuses?.length) statusOptionsIn.value = d.statuses
    // 出库没有草稿态，后端字典里的「待出库」永远查不到数据，下拉里去掉
    if (d.outboundStatuses?.length) {
      statusOptionsOut.value = d.outboundStatuses.filter((s) => s.code !== 'D')
    }
  } catch {
    // 用本地兜底字典，页面照常可用
  }
}

/** 筛选栏的类型下拉：没选方向时两组都列出来 */
const filterTypeOptions = computed<DictOption[]>(() => {
  if (filterDirection.value === 'IN') return typeOptionsIn.value
  if (filterDirection.value === 'OUT') return typeOptionsOut.value
  return [...typeOptionsIn.value, ...typeOptionsOut.value]
})

const filterStatusOptions = computed<DictOption[]>(() => {
  if (filterDirection.value === 'IN') return statusOptionsIn.value
  if (filterDirection.value === 'OUT') return statusOptionsOut.value
  // 两个方向都看时，草稿只可能是入库，所以「待入库」保留，其余合并去重
  const merged = [...statusOptionsIn.value]
  statusOptionsOut.value.forEach((s) => {
    if (!merged.some((m) => m.code === s.code)) merged.push(s)
  })
  return merged
})

const typeLabel = (code?: string) => {
  const hit = [...typeOptionsIn.value, ...typeOptionsOut.value].find((t) => t.code === code)
  return hit?.label || code || '-'
}

const statusLabel = (code?: string) => {
  const hit = [...statusOptionsIn.value, ...statusOptionsOut.value].find((s) => s.code === code)
  return hit?.label || code || '-'
}

const typeTagType = (code?: string): 'primary' | 'success' | 'warning' | 'info' => {
  if (code === 'P') return 'primary'
  if (code === 'R') return 'warning'
  if (code === 'T') return 'success'
  // 出库类型：销售 / 报损 / 领用 / 盘点盘亏，用偏冷的色和入库区分
  if (code === 'S') return 'primary'
  if (code === 'D') return 'warning'
  if (code === 'U') return 'success'
  return 'info'
}

const statusTagType = (code?: string): 'success' | 'warning' | 'info' | 'danger' => {
  if (code === 'C') return 'success'
  if (code === 'D') return 'warning'
  return 'info'
}

/* ---------------- 展示格式化 ---------------- */
const money = (value?: number | string | null) => {
  const num = Number(value ?? 0)
  return `¥${(Number.isFinite(num) ? num : 0).toFixed(2)}`
}

/** 后端返回 ISO-8601（2026-11-07T10:30:00），列表里换成 2026-11-07 10:30:00 */
const formatTime = (value?: string | null) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

/** 表单默认时间：当前时间，格式与后端保持一致 */
function nowText() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}:${pad(d.getSeconds())}`
}

/* ---------------- 下拉选项 ---------------- */
const warehouseOptions = ref<Warehouse[]>([])
const shelfOptionsAll = ref<Shelf[]>([])
const productOptions = ref<FigureProduct[]>([])
/** 供应商下拉：后端已按权限脱敏，masked 的选项会带「已脱敏」后缀 */
const supplierOptions = ref<SupplierOption[]>([])

/** 表单里的货架下拉跟着「表单所选仓库」走 */
const formShelfOptions = computed(() =>
  shelfOptionsAll.value.filter((s) => !form.warehouseId || s.warehouseId === form.warehouseId)
)

async function fetchOptions() {
  // 这几个都是主数据，量不大，一次取回来做下拉；筛选和表单共用同一份
  const [warehouses, shelves, products, suppliers] = await Promise.all([
    pageWarehousesApi({ page: 1, size: 200 }).catch(() => null),
    pageShelvesApi({ page: 1, size: 500 }).catch(() => null),
    pageProductsApi({ page: 1, size: 500 }).catch(() => null),
    // 供应商加载失败不应挡住整页：下拉空着，仍可手工填名称
    getSupplierOptionsApi().catch(() => null)
  ])
  warehouseOptions.value = warehouses?.records ?? []
  shelfOptionsAll.value = shelves?.records ?? []
  productOptions.value = products?.records ?? []
  supplierOptions.value = suppliers ?? []
}

/* ---------------- 统计 ---------------- */
const summary = ref<InboundSummary>({
  pendingCount: 0,
  monthOrderCount: 0,
  monthQuantity: 0,
  monthAmount: 0,
  monthOutboundCount: 0,
  monthOutboundQuantity: 0,
  monthOutboundAmount: 0
})

async function fetchSummary() {
  try {
    summary.value = await getInboundSummaryApi()
  } catch {
    // 统计失败不影响列表展示，保持上一次的值
  }
}

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const list = ref<InboundOrder[]>([])
const total = ref(0)

const query = reactive({ page: 1, size: 10 })
const filterKeyword = ref('')
const filterDirection = ref<string>('')
const filterWarehouseId = ref<number | undefined>(undefined)
const filterType = ref('')
const filterStatus = ref('')
const filterDateRange = ref<[string, string] | null>(null)

const columns = ref<Column[]>([
  { prop: 'inboundNo', label: '单号 / 时间', minWidth: 190 },
  { prop: 'direction', label: '方向', width: 74, align: 'center' },
  { prop: 'inboundType', label: '类型', width: 96, align: 'center' },
  { prop: 'status', label: '状态', width: 86, align: 'center' },
  { prop: 'productSummary', label: '手办', minWidth: 150 },
  { prop: 'totalQuantity', label: '数量 / 金额', width: 122, align: 'right' },
  { prop: 'warehouse', label: '仓库 / 货架', minWidth: 140 },
  { prop: 'remark', label: '备注', minWidth: 115 },
  { prop: 'action', label: '操作', width: 172, align: 'center', fixed: 'right' }
])

async function fetchList() {
  loading.value = true
  try {
    const [start, end] = filterDateRange.value ?? []
    const data = await pageInboundsApi({
      page: query.page,
      size: query.size,
      keyword: filterKeyword.value.trim() || undefined,
      direction: filterDirection.value || undefined,
      warehouseId: filterWarehouseId.value || undefined,
      inboundType: filterType.value || undefined,
      status: filterStatus.value || undefined,
      startDate: start || undefined,
      endDate: end || undefined
    })
    list.value = data.records
    total.value = data.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const handleSearch = () => {
  query.page = 1
  fetchList()
}

/** 切方向时把不属于该方向的类型 / 状态清掉，否则会查出空列表还找不到原因 */
function handleDirectionChange() {
  if (filterType.value) {
    const pool = filterTypeOptions.value.map((t) => t.code)
    if (!pool.includes(filterType.value)) filterType.value = ''
  }
  if (filterStatus.value) {
    const pool = filterStatusOptions.value.map((s) => s.code)
    if (!pool.includes(filterStatus.value)) filterStatus.value = ''
  }
  handleSearch()
}

const handleReset = () => {
  filterKeyword.value = ''
  filterDirection.value = ''
  filterWarehouseId.value = undefined
  filterType.value = ''
  filterStatus.value = ''
  filterDateRange.value = null
  query.page = 1
  fetchList()
}

const handlePaginationChange = ({ page, limit }: { page: number; limit: number }) => {
  query.page = page
  query.size = limit
  fetchList()
}

/* ---------------- 新增 / 编辑 ---------------- */
interface ItemRow {
  productId?: number
  /** 本行货架：出库必选（从这款手办实际有货的货架里挑），入库也要求选，避免又出现无库位的库存 */
  shelfId?: number
  quantity: number
  unitPrice: number | null
  remark: string
  /** 出库时该货架的可用件数，仅用于展示与前端限流 */
  available?: number
  /** 出库时的成本单价，仅用于展示与算小计 */
  avgCost?: number
}

interface RecordForm {
  direction: StockDirectionCode
  inboundNo: string
  inboundType: string
  warehouseId: number | undefined
  supplier: string
  supplierId: number | undefined
  inboundTime: string
  operator: string
  remark: string
  items: ItemRow[]
}

const formVisible = ref(false)
const isEdit = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const saving = ref(false)

const form = reactive<RecordForm>({
  direction: 'IN',
  inboundNo: '',
  inboundType: 'P',
  warehouseId: undefined,
  supplier: '',
  supplierId: undefined,
  inboundTime: '',
  operator: '',
  remark: '',
  items: []
})

const rules = reactive<FormRules>({
  inboundType: [{ required: true, message: '请选择类型', trigger: 'change' }],
  warehouseId: [{ required: true, message: '请选择仓库', trigger: 'change' }]
})

const dirText = computed(() => (form.direction === 'OUT' ? '出库' : '入库'))
const detailDirText = computed(() => (detail.value?.direction === 'OUT' ? '出库' : '入库'))
const dialogTitle = computed(() => (isEdit.value ? '编辑入库单' : `新增${dirText.value}单`))
const formTypeOptions = computed(() => (form.direction === 'OUT' ? typeOptionsOut.value : typeOptionsIn.value))

const itemsTip = computed(() =>
  form.direction === 'OUT'
    ? '先选手办（显示该仓库共有多少件），再选这款手办所在的货架；同一款分几个货架就加几行'
    : '先选手办，再选入库货架；同一款要入到不同货架就加几行，金额由数量 × 单价自动计算'
)

/** 出库还没选仓库时没法挑货，直接禁用添加 */
const itemsAddDisabled = computed(() => form.direction === 'OUT' && !form.warehouseId)

/* ---- 出库用的库位库存 ---- */
const stockRows = ref<StockRow[]>([])
const stockRowsLoading = ref(false)

/** 同一款手办在一个仓库里可能散落在多个货架，聚合后下拉里只出现一次 */
interface StockProductOption {
  productId: number
  productName: string
  productCode?: string | null
  productOffline?: boolean
  /** 该仓库内的件数合计 */
  quantity: number
  /** 分布在几个货架 */
  shelfCount: number
}

const stockProductOptions = computed<StockProductOption[]>(() => {
  const map = new Map<number, StockProductOption>()
  for (const row of stockRows.value) {
    const hit = map.get(row.productId)
    if (hit) {
      hit.quantity += row.quantity
      hit.shelfCount += 1
      hit.productOffline = hit.productOffline || row.productOffline
    } else {
      map.set(row.productId, {
        productId: row.productId,
        productName: row.productName,
        productCode: row.productCode,
        productOffline: row.productOffline,
        quantity: row.quantity,
        shelfCount: 1
      })
    }
  }
  // 件数多的排前面，找常用货更快
  return [...map.values()].sort((a, b) => b.quantity - a.quantity)
})

/**
 * 按「表单当前仓库」重新拉可出库的库存行（不传货架 = 该仓库全部货架，一行一个库位）。
 * <p>
 * 换仓库后要把每一行重新对一遍：手办不在新仓库了、或原来选的货架已经没货，都要清掉，
 * 否则提交时才会被后端打回。
 */
async function refreshStockRows() {
  if (form.direction !== 'OUT') return
  if (!form.warehouseId) {
    stockRows.value = []
    return
  }
  stockRowsLoading.value = true
  try {
    stockRows.value = await getStockRowsApi({ warehouseId: form.warehouseId })
  } catch {
    stockRows.value = []
  } finally {
    stockRowsLoading.value = false
  }

  for (const item of form.items) {
    if (!item.productId) continue
    if (!stockProductOptions.value.some((p) => p.productId === item.productId)) {
      item.productId = undefined
      item.shelfId = undefined
      item.available = undefined
      item.avgCost = undefined
      item.quantity = 1
      continue
    }
    const shelves = stockRows.value.filter((r) => r.productId === item.productId)
    if (item.shelfId !== undefined && !shelves.some((r) => (r.shelfId ?? 0) === item.shelfId)) {
      item.shelfId = undefined
    }
    // 只有一处货架时直接带出来，少点一次
    if (item.shelfId === undefined && shelves.length === 1) {
      item.shelfId = shelves[0]?.shelfId ?? 0
    }
    applyShelfToRow(item)
  }
}

/**
 * 把「这款手办 + 这个货架」的可用量与成本均价带到行上。
 * <p>价值 0 的 shelfId 表示「未指定货架」那一层（历史数据），提交时会转回 null。
 */
function applyShelfToRow(row: ItemRow) {
  if (form.direction !== 'OUT') return
  if (!row.productId) {
    row.available = undefined
    row.avgCost = undefined
    return
  }
  const hit = stockRows.value.find(
    (r) => r.productId === row.productId && (r.shelfId ?? 0) === (row.shelfId ?? 0)
  )
  row.available = hit?.quantity ?? 0
  row.avgCost = hit?.avgCost ?? 0
  if (row.available > 0 && row.quantity > row.available) row.quantity = row.available
  if (!row.available) row.quantity = 1
}

/** 某一行的货架下拉：出库只列这款手办实际有货的货架，入库列该仓库全部货架 */
function rowShelfOptions(row: ItemRow): { value: number; label: string }[] {
  if (form.direction === 'OUT') {
    return stockRows.value
      .filter((r) => r.productId === row.productId)
      .map((r) => ({
        value: r.shelfId ?? 0,
        label: `${r.shelfCode || '未指定货架'}（${r.quantity} 件）`
      }))
  }
  return formShelfOptions.value.map((s) => ({
    value: s.id,
    label: s.location ? `${s.shelfCode}（${s.location}）` : s.shelfCode
  }))
}

/** 行内换货架：可用量与成本跟着换，超出可用量的数量顺手压下来 */
function handleRowShelfChange(row: ItemRow) {
  applyShelfToRow(row)
}

const newItemRow = (): ItemRow => ({
  productId: undefined,
  shelfId: undefined,
  quantity: 1,
  unitPrice: null,
  remark: ''
})

function resetForm(direction: StockDirectionCode) {
  Object.assign(form, {
    direction,
    inboundNo: '',
    inboundType: direction === 'OUT' ? 'S' : 'P',
    // 默认带上当前筛选的仓库，连续录入同一个仓库时少点一次
    warehouseId: filterWarehouseId.value,
    supplier: '',
    supplierId: undefined,
    inboundTime: nowText(),
    operator: userStore.displayName || '',
    remark: '',
    items: [newItemRow()]
  })
}

const handleCreate = (direction: StockDirectionCode) => {
  isEdit.value = false
  editingId.value = null
  stockRows.value = []
  resetForm(direction)
  formVisible.value = true
  // 默认带了仓库才需要预拉库存；没带就等用户选完仓库再拉
  if (direction === 'OUT' && form.warehouseId) refreshStockRows()
}

const handleEdit = async (row: InboundOrder) => {
  if (row.direction === 'OUT') {
    ElMessage.warning('出库单保存时已扣减库存，不支持编辑；填错了请作废后重新开单')
    return
  }
  try {
    const data = await getInboundApi(row.id)
    isEdit.value = true
    editingId.value = row.id
    stockRows.value = []
    Object.assign(form, {
      direction: data.direction ?? 'IN',
      inboundNo: data.inboundNo,
      inboundType: data.inboundType,
      warehouseId: data.warehouseId,
      supplier: data.supplier ?? '',
      supplierId: data.supplierId ?? undefined,
      // 后端返回的 ISO 时间去掉 T，和日期选择器的格式对齐
      inboundTime: data.inboundTime ? data.inboundTime.replace('T', ' ').slice(0, 19) : nowText(),
      operator: data.operator ?? '',
      remark: data.remark ?? '',
      items: (data.items ?? []).map((i) => ({
        productId: i.productId,
        // 老明细没写货架时回退主表快照，编辑时不会把库位丢掉
        shelfId: i.shelfId ?? data.shelfId ?? undefined,
        quantity: i.quantity,
        unitPrice: i.unitPrice ?? null,
        remark: i.remark ?? ''
      }))
    })
    if (form.items.length === 0) form.items = [newItemRow()]
    formVisible.value = true
  } catch {
    // 请求层已提示
  }
}

/** 换仓库：明细上的货架都属于旧仓库，一律清掉重选；出库还要重拉新仓库的库存 */
function handleWarehouseChange() {
  form.items.forEach((item) => {
    // 入库的货架属于仓库，换仓库后必须重选；出库连手办都要重新对库存
    item.shelfId = undefined
    if (form.direction === 'OUT') {
      item.productId = undefined
      item.available = undefined
      item.avgCost = undefined
      item.quantity = 1
    }
  })
  if (form.direction === 'OUT') refreshStockRows()
}

function addItem() {
  form.items.push(newItemRow())
}

function removeItem(index: number) {
  form.items.splice(index, 1)
}

/** 入库选品后不自动带价格：不同批次的进货价可能不同，由录入人自己填 */
function handleProductChange(row: ItemRow, value: number) {
  if (!value) row.productId = undefined
}

/**
 * 出库选完手办：先把这一行的货架空着，让用户从「这款货实际在哪几个货架」里挑。
 * 只有一处货架时直接带出来，常见情况少点一次；选完才知道可用量与成本均价。
 */
function handleStockProductChange(row: ItemRow, value: number) {
  if (!value) {
    row.productId = undefined
    row.shelfId = undefined
    row.available = undefined
    row.avgCost = undefined
    return
  }
  const shelves = stockRows.value.filter((r) => r.productId === value)
  row.shelfId = shelves.length === 1 ? (shelves[0]?.shelfId ?? 0) : undefined
  row.available = undefined
  row.avgCost = undefined
  row.quantity = 1
  applyShelfToRow(row)
}

/** 出库按成本均价算小计，入库按手填单价 */
const rowAmount = (row: ItemRow) =>
  form.direction === 'OUT' ? (row.avgCost ?? 0) * (row.quantity || 0) : (row.unitPrice ?? 0) * (row.quantity || 0)

const formTotalQuantity = computed(() => form.items.reduce((sum, i) => sum + (i.quantity || 0), 0))
const formTotalAmount = computed(() => form.items.reduce((sum, i) => sum + rowAmount(i), 0))

/**
 * 明细校验：至少一行、每行都要选手办与货架、数量必须大于 0（出库还要不超该货架可用量）。
 * <p>判重按「手办 + 货架」：同款可以从不同货架各出一行，同货架重复才算错。
 */
function validateItems(): boolean {
  if (form.items.length === 0) {
    ElMessage.warning('请至少添加一条手办明细')
    return false
  }
  const seen = new Set<string>()
  for (let i = 0; i < form.items.length; i++) {
    const row = form.items[i] as ItemRow
    if (!row.productId) {
      ElMessage.warning(`第 ${i + 1} 行：请选择手办`)
      return false
    }
    if (row.shelfId === undefined || row.shelfId === null) {
      ElMessage.warning(`第 ${i + 1} 行：请选择货架（库位 = 仓库 + 货架，出库要靠它定位）`)
      return false
    }
    if (!row.quantity || row.quantity < 1) {
      ElMessage.warning(`第 ${i + 1} 行：${dirText.value}数量必须大于 0`)
      return false
    }
    if (form.direction === 'OUT' && row.available !== undefined && row.quantity > row.available) {
      ElMessage.warning(`第 ${i + 1} 行：该货架只有 ${row.available} 件，不够出库 ${row.quantity} 件`)
      return false
    }
    const key = `${row.productId}#${row.shelfId}`
    if (seen.has(key)) {
      ElMessage.warning(`第 ${i + 1} 行：同一货架上的同一款手办已经有一行了，换货架请另起一行`)
      return false
    }
    seen.add(key)
  }
  return true
}

const handleSave = async () => {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  if (!form.warehouseId) return
  if (form.direction === 'OUT' && !stockRows.value.length) {
    ElMessage.warning('该仓库没有可出库的库存，请先确认仓库')
    return
  }
  if (!validateItems()) return

  const payload: InboundSaveParams = {
    inboundNo: form.inboundNo.trim() || undefined,
    direction: form.direction,
    inboundType: form.inboundType,
    warehouseId: form.warehouseId,
    // 货架按明细行走：0 表示「未指定货架」那一层，提交时转成 null
    supplierId: form.direction === 'OUT' ? null : form.supplierId ?? null,
    supplier:
      form.direction === 'OUT' || form.supplierId ? undefined : form.supplier.trim() || undefined,
    // 日期选择器给的是「2026-11-07 10:30:00」，后端按 ISO-8601 解析，提交前把空格换成 T
    inboundTime: form.inboundTime ? form.inboundTime.replace(' ', 'T') : undefined,
    operator: form.operator.trim() || undefined,
    remark: form.remark.trim() || undefined,
    items: form.items.map((i) => ({
      productId: i.productId as number,
      shelfId: i.shelfId ? i.shelfId : null,
      quantity: i.quantity,
      // 出库单价由后端按库位均价回填，传了也会被覆盖
      unitPrice: form.direction === 'OUT' ? null : i.unitPrice ?? null,
      remark: i.remark.trim() || undefined
    }))
  }

  saving.value = true
  try {
    if (isEdit.value && editingId.value) {
      await updateInboundApi(editingId.value, payload)
      ElMessage.success('保存成功')
    } else {
      await createInboundApi(payload)
      ElMessage.success(form.direction === 'OUT' ? '已出库，库存已扣减' : '新增成功')
    }
    formVisible.value = false
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示（如单号重复、库存不足、货架不属于该仓库）
  } finally {
    saving.value = false
  }
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<InboundOrder | null>(null)

async function handleDetail(row: InboundOrder) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getInboundApi(row.id)
  } catch {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 确认 / 作废 / 删除 ---------------- */
const ACTION_LABEL: Record<string, string> = {
  confirm: '确认入库',
  cancel: '作废',
  delete: '删除',
  gotoTransfer: '查看来源转储单'
}

/**
 * 每行可用的状态类操作。
 * 转储自动生成的台账不给改（要作废得回转储页整单作废），
 * 出库单没有草稿态，所以只有「作废」。
 */
function rowActions(row: InboundOrder): string[] {
  // 转储台账谁都能点过去看，其余状态类操作才要权限
  if (row.transferId) return ['gotoTransfer']
  if (!canManage.value) return []
  if (row.status === 'X') return []
  if (row.direction === 'OUT') return ['cancel']
  return row.status === 'D' ? ['confirm', 'cancel', 'delete'] : ['cancel']
}

function handleCommand(command: string, row: InboundOrder) {
  if (command === 'confirm') handleConfirm(row)
  else if (command === 'cancel') handleCancel(row)
  else if (command === 'delete') handleDelete(row)
  else if (command === 'gotoTransfer') {
    // 台账单号是「ZZ202611100001-OUT」，转储单号去掉后缀就是关键字
    const keyword = row.inboundNo.replace(/-(IN|OUT)$/, '')
    router.push({ path: '/stock/transfer', query: { keyword } })
  }
}

const handleConfirm = async (row: InboundOrder) => {
  try {
    await ElMessageBox.confirm(
      `确认将入库单「${row.inboundNo}」入库吗？确认后库存会增加，且不能再编辑或删除。`,
      '确认入库',
      { type: 'warning', confirmButtonText: '确认入库', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await confirmInboundApi(row.id)
    ElMessage.success('已确认入库')
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示
  }
}

const handleCancel = async (row: InboundOrder) => {
  const isOut = row.direction === 'OUT'
  try {
    await ElMessageBox.confirm(
      isOut
        ? `确定作废出库单「${row.inboundNo}」吗？作废后这批货会加回原库位，单据仍保留在列表中。`
        : `确定作废入库单「${row.inboundNo}」吗？作废后单据仍保留在列表中，但不能再次确认。`,
      '作废确认',
      { type: 'warning', confirmButtonText: '作废', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await cancelInboundApi(row.id)
    ElMessage.success('已作废')
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示
  }
}

const handleDelete = async (row: InboundOrder) => {
  try {
    await ElMessageBox.confirm(
      `确定删除入库单「${row.inboundNo}」吗？删除后列表不再显示，数据仍保留在库中。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteInboundApi(row.id)
    ElMessage.success('已删除')
    // 删掉当前页最后一条时回退一页，避免停在空页
    if (list.value.length === 1 && query.page > 1) {
      query.page -= 1
    }
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示
  }
}

onMounted(async () => {
  await Promise.all([fetchOptions(), fetchDicts()])
  await Promise.all([fetchList(), fetchSummary()])
})
</script>

<style scoped>
/* 供应商下拉：名称占主位，渠道类型靠右灰字，避免只看到一长串公司名 */
.opt-name {
  float: left;
}
.opt-type {
  float: right;
  color: #909399;
  font-size: 12px;
  margin-left: 12px;
}
.sup-manual {
  margin-top: 6px;
}

.record-container {
  padding: 16px;
  background-color: #f5f7fa;
  min-height: 100%;
}

.stat-row {
  margin-bottom: 16px;
}

.stat-card {
  border-radius: 6px;
}

.stat-label {
  color: #909399;
  font-size: 13px;
}

.stat-value {
  margin-top: 6px;
  font-size: 26px;
  font-weight: 600;
  color: #303133;
  line-height: 1.2;
}

.stat-value.pending {
  color: #e6a23c;
}

.stat-value.in {
  color: #67c23a;
}

.stat-value.out {
  color: #e6a23c;
}

.stat-value.amount {
  font-size: 22px;
  color: #f56c6c;
}

.stat-tip {
  margin-top: 4px;
  color: #b1b3b8;
  font-size: 12px;
}

.filter-card {
  margin-bottom: 12px;
  border-radius: 6px;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.flex-grow {
  flex: 1;
  min-width: 0;
}

.no-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.order-no {
  font-weight: 600;
  color: #303133;
}

.time-sub {
  margin-top: 2px;
  color: #909399;
  font-size: 12px;
  line-height: 1.4;
  display: flex;
  align-items: center;
  gap: 6px;
}

.transfer-tag {
  transform: scale(0.88);
  transform-origin: left center;
}

.product-summary {
  color: #606266;
}

.qty {
  font-weight: 600;
}

/* 入库加号绿、出库减号橙：一眼能看出这批货是进还是出 */
.qty-in {
  color: #67c23a;
}

.qty-out {
  color: #e6a23c;
}

.unit {
  color: #909399;
  font-size: 12px;
  font-weight: 400;
}

/* 数量在上、金额在下，两列信息压成一列，省出横向空间 */
.amount-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.5;
}

.ellipsis-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

.amount-text {
  color: #f56c6c;
  font-weight: 600;
}

.warehouse-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.5;
}

.warehouse-name {
  color: #303133;
}

.warehouse-sub {
  color: #909399;
  font-size: 12px;
}

.items-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 4px 0 10px;
}

.items-title {
  font-weight: 600;
  color: #303133;
}

.items-tip {
  color: #909399;
  font-size: 12px;
}

.items-table {
  width: 100%;
}

/* 表头「货架」位置改成说明文案，告诉用户货架已经在明细行里选 */
.shelf-hint {
  line-height: 1.5;
  color: #606266;
  font-size: 13px;
}

.cell-tip {
  margin-top: 2px;
  color: #a8abb2;
  font-size: 11px;
  line-height: 1.3;
}

.items-total {
  margin-top: 10px;
  text-align: right;
  color: #606266;
  font-size: 13px;
}

.detail-title {
  margin: 18px 0 10px;
  font-weight: 600;
  color: #303133;
}

.detail-product {
  color: #303133;
}

.available {
  font-weight: 600;
  color: #67c23a;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.option-name {
  color: #303133;
}

.option-code {
  float: right;
  margin-left: 12px;
  color: #909399;
  font-size: 12px;
}

.option-extra {
  float: right;
  margin-left: 12px;
  color: #909399;
  font-size: 12px;
}

.offline-tag {
  margin-right: 6px;
  color: #e6a23c;
}

/*
 * 操作列对齐：详情 / 编辑 / 更多 统一按 flex 子项垂直居中。
 * 原先 el-dropdown 是 inline-flex + vertical-align: top，和相邻 link 按钮混排时
 * 会比「详情」高 2~3px，视觉上就是一行高一行低。
 */
.action-cell {
  display: flex;
  align-items: center;
  /* 行内按钮数量不同（有的只有「详情」），居中对齐会让「详情」每行左右跳，
     所以固定一个最小宽度、按钮从左排起，保证每行第一个按钮位置一致 */
  justify-content: flex-start;
  gap: 10px;
  min-width: 128px;
  white-space: nowrap;
}

/* link 按钮相邻时自带 margin-left，会和 gap 叠加让间距忽宽忽窄 */
.action-cell :deep(.el-button) {
  margin-left: 0;
}

/* 让下拉容器跟随 flex 居中，而不是自己按 vertical-align 站队 */
.action-cell :deep(.el-dropdown) {
  display: inline-flex;
  align-items: center;
  vertical-align: middle;
}

/* 「更多」里带下拉箭头，统一行高，避免图标把按钮盒子撑高 */
.action-cell .more-trigger {
  line-height: 1;
}
</style>
