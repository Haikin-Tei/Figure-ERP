<template>
  <div class="transfer-container">
    <!-- 1. 顶部统计 -->
    <el-row :gutter="16" class="stat-row">
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">转储单总数</div>
          <div class="stat-value">{{ summary.totalCount ?? 0 }}</div>
          <div class="stat-tip">
            待审核 {{ summary.pendingCount ?? 0 }} 张 · 转储中 {{ summary.inTransitCount ?? 0 }} 张 · 含已作废
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月转储单</div>
          <div class="stat-value">{{ summary.monthCount ?? 0 }}</div>
          <div class="stat-tip">本月已完成转储的笔数</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月转储件数</div>
          <div class="stat-value in">{{ summary.monthQuantity ?? 0 }}</div>
          <div class="stat-tip">已完成转储的明细件数</div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="6">
        <el-card shadow="never" class="stat-card">
          <div class="stat-label">本月转储成本</div>
          <div class="stat-value amount">{{ money(summary.monthCost) }}</div>
          <div class="stat-tip">按完成时源库位均价结转</div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 2. 筛选栏 -->
    <el-card shadow="never" class="filter-card">
      <div class="filter-bar">
        <el-input
          v-model="filterKeyword"
          placeholder="单号 / 经办人 / 手办名称"
          clearable
          style="width: 210px"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />

        <el-select v-model="filterFromWarehouseId" placeholder="源仓库" clearable filterable style="width: 150px" @change="handleSearch">
          <el-option
            v-for="w in warehouseOptions"
            :key="w.id"
            :label="`${w.warehouseName} (${w.warehouseCode})`"
            :value="w.id"
          />
        </el-select>

        <el-select v-model="filterToWarehouseId" placeholder="目标仓库" clearable filterable style="width: 150px" @change="handleSearch">
          <el-option
            v-for="w in warehouseOptions"
            :key="w.id"
            :label="`${w.warehouseName} (${w.warehouseCode})`"
            :value="w.id"
          />
        </el-select>

        <el-select v-model="filterStatus" placeholder="单据状态" clearable style="width: 112px" @change="handleSearch">
          <el-option v-for="s in statusOptions" :key="s.code" :label="s.label" :value="s.code" />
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

        <el-button type="primary" :disabled="!canManage" @click="handleCreate">
          <el-icon><Sort /></el-icon>
          新建转储
        </el-button>
      </div>
    </el-card>

    <el-alert
      v-if="permissionTip"
      type="info"
      show-icon
      :closable="false"
      style="margin-bottom: 12px"
      :title="permissionTip"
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
      <template #transferNo="scope">
        <div class="no-cell">
          <span class="order-no">{{ scope.row.transferNo }}</span>
        </div>
        <div class="time-sub">{{ formatTime(scope.row.transferTime) }}</div>
      </template>

      <template #status="scope">
        <el-tag size="small" :type="statusTag(scope.row.status)">
          {{ scope.row.statusText || statusLabel(scope.row.status) }}
        </el-tag>
      </template>

      <template #productSummary="scope">
        <span class="product-summary">{{ scope.row.productSummary || '-' }}</span>
      </template>

      <template #totalQuantity="scope">
        <div class="amount-cell">
          <span class="qty">{{ scope.row.totalQuantity ?? 0 }}<span class="unit"> 件</span></span>
          <span class="amount-text">{{ money(scope.row.totalCost) }}</span>
        </div>
      </template>

      <!-- 源 → 目标：上下两行加箭头，比并排两列更省横向空间 -->
      <template #route="scope">
        <div class="route-cell">
          <div class="route-line">
            <span class="route-tag from">源</span>
            <span class="route-text">{{ scope.row.fromWarehouseName || '仓库已删除' }}</span>
            <span class="route-sub">{{ scope.row.fromShelfCode || '未指定货架' }}</span>
          </div>
          <div class="route-line">
            <span class="route-tag to">到</span>
            <span class="route-text">{{ scope.row.toWarehouseName || '仓库已删除' }}</span>
            <span class="route-sub">{{ scope.row.toShelfCode || '未指定货架' }}</span>
          </div>
        </div>
      </template>

      <template #operator="scope">
        <span class="ellipsis-text">{{ scope.row.operator || '-' }}</span>
      </template>

      <template #remark="scope">
        <el-tooltip :content="scope.row.remark || '—'" placement="top" :show-after="400">
          <span class="ellipsis-text">{{ scope.row.remark || '-' }}</span>
        </el-tooltip>
      </template>

      <template #action="scope">
        <el-button link type="primary" size="small" @click="handleDetail(scope.row)">详情</el-button>
        <el-button
          v-if="scope.row.status === 'W' && canManage"
          link
          type="warning"
          size="small"
          class="audit-btn"
          @click="handleAudit(scope.row)"
        >
          审核
        </el-button>
        <el-button
          v-if="scope.row.status === 'A' && canComplete"
          link
          type="success"
          size="small"
          class="complete-btn"
          @click="handleComplete(scope.row)"
        >
          完成转储
        </el-button>
        <el-button
          v-if="canManage && (scope.row.status === 'A' || scope.row.status === 'C')"
          link
          type="danger"
          size="small"
          @click="handleCancel(scope.row)"
        >
          作废
        </el-button>
      </template>
    </BaseTable>

    <!-- 4. 新建转储 -->
    <el-dialog
      v-model="formVisible"
      title="新建转储"
      width="1010px"
      top="6vh"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-alert
        type="info"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        title="提交后进入「待审核」，不会立即变动库存；主管级及以上审核通过后进入「转储中」，由物流人员或管理员点击「转储完成」时才真正扣减源库位、增加目标库位，并自动生成两条出入库台账。"
      />

      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="源仓库" prop="fromWarehouseId">
              <el-select
                v-model="form.fromWarehouseId"
                placeholder="从哪个仓库搬出"
                filterable
                style="width: 100%"
                @change="handleFromWarehouseChange"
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
            <el-form-item label="源货架">
              <el-select
                v-model="form.fromShelfId"
                placeholder="不选 = 未指定货架层（历史未上架库存）"
                clearable
                filterable
                :disabled="!form.fromWarehouseId"
                style="width: 100%"
                @change="syncItemsWithLocation"
              >
                <el-option
                  v-for="s in fromShelfOptions"
                  :key="s.id"
                  :label="`${s.shelfCode}（可用 ${shelfQty(s.id)} 件）`"
                  :value="s.id"
                />
              </el-select>
              <div v-if="form.fromWarehouseId" class="form-tip">
                当前源库位：{{ currentLocationText }}（{{ stockRows.length }} 款 / {{ currentStockQty }} 件）
              </div>
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="目标仓库" prop="toWarehouseId">
              <el-select
                v-model="form.toWarehouseId"
                placeholder="搬到哪个仓库（如退货库）"
                filterable
                style="width: 100%"
                @change="handleToWarehouseChange"
              >
                <el-option
                  v-for="w in warehouseOptions"
                  :key="w.id"
                  :label="`${w.warehouseName} (${w.warehouseCode})${w.isReturn === 'Y' ? ' · 退货仓' : ''}`"
                  :value="w.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="目标货架">
              <el-select
                v-model="form.toShelfId"
                placeholder="可不选"
                clearable
                filterable
                :disabled="!form.toWarehouseId"
                style="width: 100%"
              >
                <el-option v-for="s in toShelfOptions" :key="s.id" :label="s.shelfCode" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="转储时间">
              <el-date-picker
                v-model="form.transferTime"
                type="datetime"
                placeholder="默认当前时间"
                value-format="YYYY-MM-DD HH:mm:ss"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="经办人">
              <el-input v-model="form.operator" placeholder="默认当前登录用户" maxlength="50" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="转储原因">
              <el-input v-model="form.remark" placeholder="如「外箱破损，转退货库」" maxlength="500" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <!-- 手办明细：只能从当前源库位（仓库 + 源货架）现有的货里挑 -->
      <div class="items-head">
        <span class="items-title">手办明细</span>
        <span class="items-tip">
          只能从当前源库位（{{ currentLocationText }}）现有库存里挑，数量不能超过可用件数；成本按源库位均价结转
        </span>
        <div class="flex-grow"></div>
        <el-button
          type="primary"
          plain
          size="small"
          style="min-width: 96px"
          :disabled="!form.fromWarehouseId"
          @click="addItem"
        >
          添加手办
        </el-button>
      </div>

      <el-alert
        v-if="form.fromWarehouseId && !stockRowsLoading && stockRows.length === 0"
        type="warning"
        show-icon
        :closable="false"
        class="location-empty-alert"
        :title="emptyLocationTip"
      />

      <el-table v-loading="stockRowsLoading" :data="form.items" border size="small" class="items-table">
        <el-table-column label="手办" min-width="250">
          <template #default="{ row }">
            <el-select
              v-model="row.productId"
              :placeholder="`从「${currentLocationText}」现有库存中选择`"
              filterable
              clearable
              :disabled="!form.fromWarehouseId"
              :no-data-text="
                form.fromWarehouseId ? '当前源库位没有库存，请检查上方仓库 / 源货架' : '请先选择源仓库'
              "
              style="width: 100%"
              @change="(v: number) => handleProductChange(row, v)"
            >
              <el-option
                v-for="s in stockOptions"
                :key="s.productId"
                :label="s.productCode ? `${s.productName}（${s.productCode}）` : s.productName"
                :value="s.productId"
              >
                <span class="option-name">{{ s.productName }}</span>
                <span class="option-extra">
                  <span v-if="s.productOffline" class="offline-tag">已下架</span>
                  货架 {{ s.shelfCode || '未指定货架' }} · 可用 {{ s.quantity }} 件
                </span>
              </el-option>
            </el-select>
          </template>
        </el-table-column>

        <el-table-column label="可用 / 货架" width="100" align="center">
          <template #default="{ row }">
            <span :class="row.available ? 'available' : 'muted'">{{ row.available ?? 0 }} 件</span>
            <div v-if="row.productId" class="shelf-sub">货架 {{ row.shelfCode || '未指定货架' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="数量" width="120" align="center">
          <template #default="{ row }">
            <el-input-number
              v-model="row.quantity"
              :min="1"
              :max="Math.max(row.available || 1, 1)"
              size="small"
              controls-position="right"
            />
          </template>
        </el-table-column>

        <el-table-column label="成本单价（预估）" width="126" align="right">
          <template #default="{ row }">
            <span class="muted">{{ money(row.unitCost) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="小计（预估）" width="116" align="right">
          <template #default="{ row }">
            <span class="amount-text">{{ money(rowAmount(row)) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="备注" min-width="140">
          <template #default="{ row }">
            <el-input v-model="row.remark" placeholder="选填" maxlength="255" size="small" />
          </template>
        </el-table-column>

        <el-table-column label="操作" width="70" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" size="small" @click="removeItem($index)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="items-total">
        共 <b>{{ form.items.length }}</b> 款、<b>{{ formTotalQuantity }}</b> 件，预估成本合计
        <b class="amount-text">{{ money(formTotalAmount) }}</b>
        <span class="muted">（转储完成时按源库位实际均价重算）</span>
      </div>

      <template #footer>
        <span class="dialog-footer">
          <el-button @click="formVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="handleSave">提交转储申请</el-button>
        </span>
      </template>
    </el-dialog>

    <!-- 5. 详情抽屉 -->
    <el-drawer v-model="detailVisible" title="转储单详情" size="760px">
      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-alert
            v-if="detail.status === 'W'"
            type="warning"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            title="待审核：库存尚未变动，等待主管级及以上审核（通过后进入「转储中」，驳回则变为「已驳回」）"
          />
          <el-alert
            v-else-if="detail.status === 'A'"
            type="info"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            title="转储中：审核已通过，库存尚未变动，等待物流人员或管理员点击「转储完成」"
          />
          <el-alert
            v-else-if="detail.status === 'C'"
            type="success"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            title="已转储：库存已从源库位搬到目标库位，并已生成两条出入库台账"
          />
          <el-alert
            v-else-if="detail.status === 'R'"
            type="error"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            title="已驳回：审核未通过，库存未发生变动"
          />
          <el-alert
            v-else-if="detail.status === 'X'"
            type="info"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            :title="
              detail.completeTime
                ? '该转储单已作废，两端库存已回滚到转储前的状态'
                : '该转储单在完成前已作废，库存未发生变动'
            "
          />

          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="转储单号">{{ detail.transferNo }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <el-tag size="small" :type="statusTag(detail.status)">
                {{ detail.statusText || statusLabel(detail.status) }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="源库位">
              {{ detail.fromWarehouseName || '仓库已删除' }} / {{ detail.fromShelfCode || '未指定货架' }}
            </el-descriptions-item>
            <el-descriptions-item label="目标库位">
              {{ detail.toWarehouseName || '仓库已删除' }} / {{ detail.toShelfCode || '未指定货架' }}
            </el-descriptions-item>
            <el-descriptions-item label="转储时间">{{ formatTime(detail.transferTime) }}</el-descriptions-item>
            <el-descriptions-item label="经办人">{{ detail.operator || '-' }}</el-descriptions-item>
            <el-descriptions-item label="转储原因" :span="2">{{ detail.remark || '-' }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">{{ formatTime(detail.createTime) }}</el-descriptions-item>
            <el-descriptions-item label="更新时间">{{ formatTime(detail.updateTime) }}</el-descriptions-item>
          </el-descriptions>

          <template v-if="detail.approveTime || detail.approveUserName">
            <div class="detail-title">审核信息</div>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="审核结果">
                <el-tag size="small" :type="detail.status === 'R' ? 'danger' : 'success'">
                  {{ detail.status === 'R' ? '驳回' : '通过' }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="审核人">{{ detail.approveUserName || '-' }}</el-descriptions-item>
              <el-descriptions-item label="审核时间">{{ formatTime(detail.approveTime) }}</el-descriptions-item>
              <el-descriptions-item label="审核意见">{{ detail.approveRemark || '-' }}</el-descriptions-item>
            </el-descriptions>
          </template>

          <template v-if="detail.completeTime || detail.completeUserName">
            <div class="detail-title">完成信息</div>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="完成操作人">{{ detail.completeUserName || '-' }}</el-descriptions-item>
              <el-descriptions-item label="完成时间">{{ formatTime(detail.completeTime) }}</el-descriptions-item>
            </el-descriptions>
          </template>

          <div class="detail-title">手办明细</div>
          <el-table :data="detail.items || []" border size="small">
            <el-table-column label="手办" min-width="220">
              <template #default="{ row }">
                <div class="detail-product">{{ row.productName }}</div>
                <div v-if="row.productCode" class="muted">{{ row.productCode }}</div>
              </template>
            </el-table-column>
            <el-table-column label="数量" width="90" align="center" prop="quantity" />
            <el-table-column label="成本单价" width="120" align="right">
              <template #default="{ row }">{{ row.unitCost != null ? money(row.unitCost) : '—' }}</template>
            </el-table-column>
            <el-table-column label="小计" width="120" align="right">
              <template #default="{ row }">
                <span class="amount-text">{{ row.amount != null ? money(row.amount) : '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="备注" min-width="130">
              <template #default="{ row }">{{ row.remark || '-' }}</template>
            </el-table-column>
          </el-table>

          <div class="items-total">
            共 <b>{{ detail.itemCount ?? 0 }}</b> 款、<b>{{ detail.totalQuantity ?? 0 }}</b> 件，成本合计
            <b class="amount-text">{{ money(detail.totalCost) }}</b>
            <span v-if="detail.status === 'W' || detail.status === 'A'" class="muted">
              （预估，转储完成时按实际均价重算）
            </span>
          </div>
        </template>
      </div>
    </el-drawer>

    <!-- 6. 转储审核 -->
    <el-dialog
      v-model="auditVisible"
      title="转储审核"
      width="600px"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <template v-if="auditRow">
        <el-descriptions :column="2" border size="small" style="margin-bottom: 14px">
          <el-descriptions-item label="转储单号">{{ auditRow.transferNo }}</el-descriptions-item>
          <el-descriptions-item label="申请人">{{ auditRow.operator || '-' }}</el-descriptions-item>
          <el-descriptions-item label="源库位">
            {{ auditRow.fromWarehouseName || '仓库已删除' }} / {{ auditRow.fromShelfCode || '未指定货架' }}
          </el-descriptions-item>
          <el-descriptions-item label="目标库位">
            {{ auditRow.toWarehouseName || '仓库已删除' }} / {{ auditRow.toShelfCode || '未指定货架' }}
          </el-descriptions-item>
          <el-descriptions-item label="手办 / 数量">
            {{ auditRow.productSummary || '-' }}，共 {{ auditRow.totalQuantity ?? 0 }} 件
          </el-descriptions-item>
          <el-descriptions-item label="预估成本">{{ money(auditRow.totalCost) }}</el-descriptions-item>
          <el-descriptions-item label="转储原因" :span="2">{{ auditRow.remark || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-form label-width="84px">
          <el-form-item label="审核结果">
            <el-radio-group v-model="auditForm.result" class="audit-result-group">
              <el-radio-button value="A">通过</el-radio-button>
              <el-radio-button value="R">驳回</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item :label="auditForm.result === 'R' ? '驳回原因' : '审核意见'">
            <el-input
              v-model="auditForm.remark"
              type="textarea"
              :rows="3"
              maxlength="255"
              show-word-limit
              class="audit-remark-input"
              :placeholder="auditForm.result === 'R' ? '驳回必须填写原因' : '选填'"
            />
          </el-form-item>
        </el-form>

        <el-alert
          v-if="auditForm.result === 'A'"
          type="success"
          show-icon
          :closable="false"
          title="通过后进入「转储中」：库存仍不变动，需物流人员或管理员点击「转储完成」才真正搬库存并生成台账"
        />
        <el-alert
          v-else
          type="warning"
          show-icon
          :closable="false"
          title="驳回后进入「已驳回」（终态），库存未变动，不会生成台账"
        />
      </template>
      <template #footer>
        <span class="dialog-footer">
          <el-button @click="auditVisible = false">取消</el-button>
          <el-button
            :type="auditForm.result === 'A' ? 'primary' : 'danger'"
            :loading="auditSaving"
            class="audit-submit-btn"
            @click="handleAuditSubmit"
          >
            {{ auditForm.result === 'A' ? '确认通过' : '确认驳回' }}
          </el-button>
        </span>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { Search, RefreshLeft, Sort } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import BaseTable from '@/components/common/BaseTable.vue'
import type { Column } from '@/types/common'
import {
  approveTransferApi,
  cancelTransferApi,
  completeTransferApi,
  createTransferApi,
  getTransferApi,
  getTransferDictsApi,
  getTransferSummaryApi,
  pageTransfersApi,
  type TransferOrder,
  type TransferSaveParams,
  type TransferSummary
} from '@/api/transfer'
import type { DictOption } from '@/api/inbound'
import { getStockRowsApi, type StockRow } from '@/api/stock'
import { pageWarehousesApi, type Warehouse } from '@/api/warehouse'
import { pageShelvesApi, type Shelf } from '@/api/shelf'
import { useUserStore } from '@/stores/user'
import { canCompleteTransfer, canManageBusiness } from '@/utils/role'

const route = useRoute()
const userStore = useUserStore()

/** 主管级及以上：新建 / 审核 / 作废；物流岗（物流专员 / 物流主管）或管理级：转储完成 */
const canManage = computed(() => canManageBusiness(userStore.userInfo))
const canComplete = computed(() => canCompleteTransfer(userStore.userInfo))

/** 角色权限提示：能做什么、不能做什么写清楚，避免误以为按钮丢了 */
const permissionTip = computed(() => {
  if (canManage.value && canComplete.value) return ''
  if (canManage.value) return '当前账号可新建 / 审核 / 作废转储单；「转储完成」由物流人员或管理员操作'
  if (canComplete.value) return '当前账号可对「转储中」的单据点击「完成转储」；新建 / 审核 / 作废需主管级及以上'
  return '当前账号只能查看转储记录，新建 / 审核 / 作废请联系管理员或主管'
})

/* 状态展示：W 待审核 / A 转储中 / C 已转储 / R 已驳回 / X 已作废 */
const STATUS_TAG: Record<string, 'warning' | 'primary' | 'success' | 'danger' | 'info'> = {
  W: 'warning',
  A: 'primary',
  C: 'success',
  R: 'danger',
  X: 'info'
}
const STATUS_LABEL: Record<string, string> = {
  W: '待审核',
  A: '转储中',
  C: '已转储',
  R: '已驳回',
  X: '已作废'
}
const statusTag = (status: string) => STATUS_TAG[status] ?? 'info'
const statusLabel = (status: string) => STATUS_LABEL[status] ?? status

/* ---------------- 字典 ---------------- */
const statusOptions = ref<DictOption[]>([
  { code: 'W', label: '待审核' },
  { code: 'A', label: '转储中' },
  { code: 'C', label: '已转储' },
  { code: 'R', label: '已驳回' },
  { code: 'X', label: '已作废' }
])

async function fetchDicts() {
  try {
    const d = await getTransferDictsApi()
    if (d.statuses?.length) statusOptions.value = d.statuses
  } catch {
    // 用本地兜底字典，页面照常可用
  }
}

/* ---------------- 展示格式化 ---------------- */
const money = (value?: number | string | null) => {
  const num = Number(value ?? 0)
  return `¥${(Number.isFinite(num) ? num : 0).toFixed(2)}`
}

const formatTime = (value?: string | null) => (value ? value.replace('T', ' ').slice(0, 19) : '-')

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

const fromShelfOptions = computed(() =>
  shelfOptionsAll.value.filter((s) => !form.fromWarehouseId || s.warehouseId === form.fromWarehouseId)
)
const toShelfOptions = computed(() =>
  shelfOptionsAll.value.filter((s) => !form.toWarehouseId || s.warehouseId === form.toWarehouseId)
)

async function fetchOptions() {
  const [warehouses, shelves] = await Promise.all([
    pageWarehousesApi({ page: 1, size: 200 }).catch(() => null),
    pageShelvesApi({ page: 1, size: 500 }).catch(() => null)
  ])
  warehouseOptions.value = warehouses?.records ?? []
  shelfOptionsAll.value = shelves?.records ?? []
}

/* ---------------- 统计 ---------------- */
const summary = ref<TransferSummary>({
  totalCount: 0,
  pendingCount: 0,
  inTransitCount: 0,
  monthCount: 0,
  monthQuantity: 0,
  monthCost: 0
})

async function fetchSummary() {
  try {
    summary.value = await getTransferSummaryApi()
  } catch {
    // 统计失败不影响列表展示
  }
}

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const list = ref<TransferOrder[]>([])
const total = ref(0)

const query = reactive({ page: 1, size: 10 })
const filterKeyword = ref('')
const filterFromWarehouseId = ref<number | undefined>(undefined)
const filterToWarehouseId = ref<number | undefined>(undefined)
const filterStatus = ref('')
const filterDateRange = ref<[string, string] | null>(null)

const columns = ref<Column[]>([
  { prop: 'transferNo', label: '转储单号 / 时间', minWidth: 180 },
  { prop: 'status', label: '状态', width: 84, align: 'center' },
  { prop: 'productSummary', label: '手办', minWidth: 150 },
  { prop: 'totalQuantity', label: '数量 / 成本', width: 125, align: 'right' },
  { prop: 'route', label: '源库位 → 目标库位', minWidth: 235 },
  { prop: 'operator', label: '经办人', width: 88 },
  { prop: 'remark', label: '转储原因', minWidth: 120 },
  { prop: 'action', label: '操作', width: 160, align: 'center', fixed: 'right' }
])

async function fetchList() {
  loading.value = true
  try {
    const [start, end] = filterDateRange.value ?? []
    const data = await pageTransfersApi({
      page: query.page,
      size: query.size,
      keyword: filterKeyword.value.trim() || undefined,
      fromWarehouseId: filterFromWarehouseId.value || undefined,
      toWarehouseId: filterToWarehouseId.value || undefined,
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

const handleReset = () => {
  filterKeyword.value = ''
  filterFromWarehouseId.value = undefined
  filterToWarehouseId.value = undefined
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

/* ---------------- 新建转储 ---------------- */
interface ItemRow {
  productId?: number
  quantity: number
  unitCost: number | null
  remark: string
  /** 当前源库位可用件数，仅用于展示与前端限流 */
  available?: number
  /** 该手办所在的源货架编码（null = 未指定货架层），随选品带出用于展示 */
  shelfCode?: string | null
}

interface TransferForm {
  fromWarehouseId: number | undefined
  fromShelfId: number | null
  toWarehouseId: number | undefined
  toShelfId: number | null
  transferTime: string
  operator: string
  remark: string
  items: ItemRow[]
}

const formVisible = ref(false)
const formRef = ref<FormInstance>()
const saving = ref(false)

const form = reactive<TransferForm>({
  fromWarehouseId: undefined,
  fromShelfId: null,
  toWarehouseId: undefined,
  toShelfId: null,
  transferTime: '',
  operator: '',
  remark: '',
  items: []
})

const rules = reactive<FormRules>({
  fromWarehouseId: [{ required: true, message: '请选择源仓库', trigger: 'change' }],
  toWarehouseId: [{ required: true, message: '请选择目标仓库', trigger: 'change' }]
})

/** 当前所选源仓库下**全部货架**的库存行（一次拉全，前端按源货架过滤，避免切换货架时来回请求） */
const allStockRows = ref<StockRow[]>([])
const stockRowsLoading = ref(false)
let stockRowsSeq = 0

/**
 * 当前源库位（源仓库 + 源货架；货架为空 = 「未指定货架」那一层）能转储的库存行。
 * <p>后端 /stock/rows 不传 shelfId 时返回整仓所有货架的行，这里必须按 shelfId 精确过滤：
 * 保证「下拉里能选的货」与「后端 estimateTransfer 校验的源库位库存」是同一批，
 * 否则未选源货架时会选出其他货架上的手办，提交却报「在源库位只有 0 件」。</p>
 */
const stockRows = computed(() => {
  const shelfId = form.fromShelfId ?? null
  return allStockRows.value.filter((r) => (r.shelfId ?? null) === shelfId)
})

/** 同一库位同款若残留多条历史库存行，下拉只保留第一条（与后端 findRow 按 id 升序取首行的口径一致） */
const stockOptions = computed(() => {
  const seen = new Set<number>()
  const list: StockRow[] = []
  for (const r of stockRows.value) {
    if (seen.has(r.productId)) continue
    seen.add(r.productId)
    list.push(r)
  }
  return list
})

const currentShelf = computed(() => fromShelfOptions.value.find((s) => s.id === form.fromShelfId) || null)
const currentLocationText = computed(() => {
  const wh = warehouseOptions.value.find((w) => w.id === form.fromWarehouseId)
  return `${wh ? wh.warehouseName : '源仓库'} / ${currentShelf.value?.shelfCode || '未指定货架'}`
})
const currentStockQty = computed(() => stockRows.value.reduce((sum, r) => sum + (r.quantity || 0), 0))

/** 当前源库位无库存时，该仓库其他货架还有多少可转储库存（用于指引先选源货架） */
const otherStock = computed(() => {
  const shelfId = form.fromShelfId ?? null
  const rows = allStockRows.value.filter((r) => (r.shelfId ?? null) !== shelfId)
  return { count: rows.length, quantity: rows.reduce((sum, r) => sum + (r.quantity || 0), 0) }
})

const emptyLocationTip = computed(() => {
  if (!form.fromWarehouseId) return ''
  if (allStockRows.value.length === 0) {
    const wh = warehouseOptions.value.find((w) => w.id === form.fromWarehouseId)
    return `「${wh?.warehouseName || '所选仓库'}」当前没有任何库存，无法新建转储`
  }
  if (!form.fromShelfId) {
    return `「未指定货架」这一层没有库存；该仓库其他货架还有 ${otherStock.value.count} 条库存 / ${otherStock.value.quantity} 件，请在上方「源货架」里选择具体货架`
  }
  return `「${currentShelf.value?.shelfCode || '所选货架'}」没有库存；该仓库其他库位还有 ${otherStock.value.count} 条库存 / ${otherStock.value.quantity} 件，请重新选择「源货架」`
})

/** 源货架下拉选项上带出该货架的可转储件数 */
function shelfQty(shelfId: number): number {
  return allStockRows.value
    .filter((r) => (r.shelfId ?? null) === shelfId)
    .reduce((sum, r) => sum + (r.quantity || 0), 0)
}

/** 源库位变化后同步已选明细：不在当前源库位的清空，仍在的刷新可用量 / 成本 / 货架 */
function syncItemsWithLocation() {
  const ids = new Set(stockRows.value.map((r) => r.productId))
  form.items.forEach((item) => {
    if (item.productId && !ids.has(item.productId)) {
      item.productId = undefined
      item.available = undefined
      item.shelfCode = undefined
      item.unitCost = null
      item.quantity = 1
    } else if (item.productId) {
      const hit = stockOptions.value.find((r) => r.productId === item.productId)
      item.available = hit?.quantity
      item.shelfCode = hit?.shelfCode ?? null
      item.unitCost = hit?.avgCost ?? null
      if (item.available && item.quantity > item.available) item.quantity = item.available
    }
  })
}

/**
 * 换了源仓库才重拉库存（整仓一次拉回，货架切换只做本地过滤）。
 * 请求用序号防竞态：连续切仓库时旧请求晚到会被丢弃，不会把上一仓库的货留在下拉里。
 */
async function refreshStockRows() {
  const seq = ++stockRowsSeq
  if (!form.fromWarehouseId) {
    allStockRows.value = []
    stockRowsLoading.value = false
    return
  }
  stockRowsLoading.value = true
  try {
    const rows = await getStockRowsApi({ warehouseId: form.fromWarehouseId })
    if (seq !== stockRowsSeq) return
    allStockRows.value = rows
  } catch {
    if (seq !== stockRowsSeq) return
    allStockRows.value = []
  } finally {
    if (seq === stockRowsSeq) stockRowsLoading.value = false
  }
  if (seq === stockRowsSeq) syncItemsWithLocation()
}

const newItemRow = (): ItemRow => ({ productId: undefined, quantity: 1, unitCost: null, remark: '' })

function resetForm() {
  Object.assign(form, {
    fromWarehouseId: filterFromWarehouseId.value,
    fromShelfId: null,
    toWarehouseId: filterToWarehouseId.value,
    toShelfId: null,
    transferTime: nowText(),
    operator: userStore.displayName || '',
    remark: '',
    items: [newItemRow()]
  })
  stockRowsSeq++
  allStockRows.value = []
}

const handleCreate = () => {
  resetForm()
  formVisible.value = true
  if (form.fromWarehouseId) refreshStockRows()
}

function handleFromWarehouseChange() {
  if (form.fromShelfId && !fromShelfOptions.value.some((s) => s.id === form.fromShelfId)) {
    form.fromShelfId = null
  }
  refreshStockRows()
}

function handleToWarehouseChange() {
  if (form.toShelfId && !toShelfOptions.value.some((s) => s.id === form.toShelfId)) {
    form.toShelfId = null
  }
}

function addItem() {
  form.items.push(newItemRow())
}

function removeItem(index: number) {
  form.items.splice(index, 1)
}

/** 选品后带出可用量、成本单价与所在货架，数量上限也就有了 */
function handleProductChange(row: ItemRow, value: number) {
  if (!value) {
    row.productId = undefined
    row.available = undefined
    row.shelfCode = undefined
    row.unitCost = null
    return
  }
  const hit = stockOptions.value.find((r) => r.productId === value)
  row.available = hit?.quantity ?? 0
  row.shelfCode = hit?.shelfCode ?? null
  row.unitCost = hit?.avgCost ?? null
  if (row.quantity > row.available) row.quantity = Math.max(row.available, 1)
}

const rowAmount = (row: ItemRow) => (row.unitCost ?? 0) * (row.quantity || 0)
const formTotalQuantity = computed(() => form.items.reduce((sum, i) => sum + (i.quantity || 0), 0))
const formTotalAmount = computed(() => form.items.reduce((sum, i) => sum + rowAmount(i), 0))

function validateForm(): boolean {
  if (!form.fromWarehouseId || !form.toWarehouseId) {
    ElMessage.warning('请选择源仓库和目标仓库')
    return false
  }
  if (form.fromWarehouseId === form.toWarehouseId && (form.fromShelfId || null) === (form.toShelfId || null)) {
    ElMessage.warning('源库位和目标库位是同一处，不需要转储')
    return false
  }
  if (form.items.length === 0) {
    ElMessage.warning('请至少添加一条手办明细')
    return false
  }
  const seen = new Set<number>()
  for (let i = 0; i < form.items.length; i++) {
    const row = form.items[i] as ItemRow
    if (!row.productId) {
      ElMessage.warning(`第 ${i + 1} 行：请选择手办`)
      return false
    }
    if (!row.quantity || row.quantity < 1) {
      ElMessage.warning(`第 ${i + 1} 行：转储数量必须大于 0`)
      return false
    }
    if (row.available !== undefined && row.quantity > row.available) {
      ElMessage.warning(`第 ${i + 1} 行：源库位只有 ${row.available} 件，不够转储 ${row.quantity} 件`)
      return false
    }
    if (seen.has(row.productId)) {
      ElMessage.warning(`第 ${i + 1} 行：同一款手办不能重复添加`)
      return false
    }
    seen.add(row.productId)
  }
  return true
}

const handleSave = async () => {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  if (!validateForm()) return

  const payload: TransferSaveParams = {
    fromWarehouseId: form.fromWarehouseId as number,
    fromShelfId: form.fromShelfId || null,
    toWarehouseId: form.toWarehouseId as number,
    toShelfId: form.toShelfId || null,
    // 日期选择器给的是「2026-11-10 10:30:00」，后端按 ISO-8601 解析，提交前把空格换成 T
    transferTime: form.transferTime ? form.transferTime.replace(' ', 'T') : undefined,
    operator: form.operator.trim() || undefined,
    remark: form.remark.trim() || undefined,
    items: form.items.map((i) => ({
      productId: i.productId as number,
      quantity: i.quantity,
      remark: i.remark.trim() || undefined
    }))
  }

  saving.value = true
  try {
    await createTransferApi(payload)
    ElMessage.success('已提交转储申请，等待审核')
    formVisible.value = false
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示（如源库位库存不足、源与目标相同）
  } finally {
    saving.value = false
  }
}

/* ---------------- 审核（通过 / 驳回） ---------------- */
const auditVisible = ref(false)
const auditSaving = ref(false)
const auditRow = ref<TransferOrder | null>(null)
const auditForm = reactive<{ result: 'A' | 'R'; remark: string }>({ result: 'A', remark: '' })

const handleAudit = (row: TransferOrder) => {
  auditRow.value = row
  auditForm.result = 'A'
  auditForm.remark = ''
  auditVisible.value = true
}

const handleAuditSubmit = async () => {
  if (!auditRow.value) return
  const remark = auditForm.remark.trim()
  if (auditForm.result === 'R' && !remark) {
    ElMessage.warning('驳回时请填写驳回原因')
    return
  }
  auditSaving.value = true
  try {
    await approveTransferApi(auditRow.value.id, {
      approved: auditForm.result === 'A',
      remark: remark || undefined
    })
    ElMessage.success(auditForm.result === 'A' ? '审核通过，转储单进入「转储中」' : '已驳回该转储单')
    auditVisible.value = false
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示（如源库位库存已不足）
  } finally {
    auditSaving.value = false
  }
}

/* ---------------- 转储完成（物流岗 / 管理级） ---------------- */
const handleComplete = async (row: TransferOrder) => {
  try {
    await ElMessageBox.confirm(
      `确认完成转储单「${row.transferNo}」吗？完成后将把 ${row.totalQuantity ?? 0} 件由「${
        row.fromWarehouseName || '源仓库'
      } / ${row.fromShelfCode || '未指定货架'}」搬到「${row.toWarehouseName || '目标仓库'} / ${
        row.toShelfCode || '未指定货架'
      }」，扣减源库位、增加目标库位，按实际均价重算成本，并生成两条出入库台账。`,
      '转储完成',
      { type: 'warning', confirmButtonText: '确认完成', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await completeTransferApi(row.id)
    ElMessage.success('转储完成，库存已更新，台账已生成')
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示（如源库位库存不足）
  }
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<TransferOrder | null>(null)

async function handleDetail(row: TransferOrder) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getTransferApi(row.id)
  } catch {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 作废 ---------------- */
const handleCancel = async (row: TransferOrder) => {
  const inTransit = row.status === 'A'
  const text = inTransit
    ? `确定作废转储单「${row.transferNo}」吗？该单处于「转储中」，尚未搬动库存，作废后不会变动库存、也不会生成台账。`
    : `确定作废转储单「${row.transferNo}」吗？作废后货源会从「${row.toWarehouseName || '目标仓库'}」退回「${
        row.fromWarehouseName || '源仓库'
      }」，出入库记录里对应的两条台账也会一并作废。`
  try {
    await ElMessageBox.confirm(text, '作废确认', {
      type: 'warning',
      confirmButtonText: '作废',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await cancelTransferApi(row.id)
    ElMessage.success(inTransit ? '已作废，库存未发生变动' : '已作废，库存已回滚')
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    // 请求层已提示
  }
}

onMounted(async () => {
  // 从出入库记录页点「查看来源转储单」跳过来时，带着单号做初始筛选
  const kw = route.query.keyword
  if (typeof kw === 'string' && kw) filterKeyword.value = kw
  await Promise.all([fetchOptions(), fetchDicts()])
  await Promise.all([fetchList(), fetchSummary()])
})
</script>

<style scoped>
.transfer-container {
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

.stat-value.in {
  color: #67c23a;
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
}

.product-summary {
  color: #606266;
}

.qty {
  font-weight: 600;
  color: #303133;
}

.unit {
  color: #909399;
  font-size: 12px;
  font-weight: 400;
}

.amount-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.5;
}

.amount-text {
  color: #f56c6c;
  font-weight: 600;
}

.ellipsis-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

/* 源 → 目标：两行小卡片，一眼看清货从哪搬到哪 */
.route-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.5;
}

.route-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.route-tag {
  flex: none;
  padding: 0 4px;
  border-radius: 2px;
  font-size: 11px;
  line-height: 16px;
}

.route-tag.from {
  color: #e6a23c;
  background: #fdf6ec;
}

.route-tag.to {
  color: #67c23a;
  background: #f0f9eb;
}

.route-text {
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.route-sub {
  flex: none;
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
  flex: none;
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

.form-tip {
  width: 100%;
  margin-top: 2px;
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
}

.location-empty-alert {
  margin-bottom: 10px;
}

.shelf-sub {
  margin-top: 2px;
  color: #909399;
  font-size: 12px;
  line-height: 1.4;
}
</style>
