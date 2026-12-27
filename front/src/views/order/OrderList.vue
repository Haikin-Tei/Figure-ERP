<!-- 订单管理 → 所有订单 -->
<template>
  <div class="page-container">
    <div class="card">
      <!-- 头部 -->
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><Tickets /></el-icon>
          所有订单
        </h2>
        <div class="head-actions">
          <el-button :icon="Refresh" :loading="loading" @click="refreshAll">刷新</el-button>
          <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openCreate">新增订单</el-button>
        </div>
      </div>
      <p class="page-desc">
        汇总各渠道（拼多多、抖音直播、微信小程序、淘宝 / 天猫、京东、小红书、微信私域、线下门店）卖出的手办订单。
        金额按商品明细重算：实付 = 商品金额 + 运费 − 优惠；状态流转「待发货 → 已发货 → 已完成」，待发货 / 已发货可取消。
        录单选择商品会带出建议零售价作为单价，可改价（同一商品也可拆成多行不同价格）；明细单价低于建议零售价的订单会进入「待审批」，主管审批通过后才转为「待发货」。
        客户手机号默认打码，点操作栏眼睛可查看完整号码。
      </p>

      <!-- 关键指标 -->
      <div class="kpi-row">
        <div class="kpi">
          <div class="kpi-label">订单总数</div>
          <div class="kpi-value">{{ summary.total }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">全部渠道累计</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">待审批</div>
          <div class="kpi-value tone-red">{{ summary.pendingApproval }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">低于零售价，待主管审批</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">待发货</div>
          <div class="kpi-value tone-orange">{{ summary.pending }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">需要尽快安排出库</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">本月订单</div>
          <div class="kpi-value tone-blue">{{ summary.monthOrders }}<span class="kpi-unit">单</span></div>
          <div class="kpi-sub">按下单时间统计</div>
        </div>
        <div class="kpi">
          <div class="kpi-label">本月销售额</div>
          <div class="kpi-value tone-green">{{ money(summary.monthAmount) }}</div>
          <div class="kpi-sub">实付金额，已排除取消单</div>
        </div>
      </div>

      <!-- 筛选栏 -->
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="订单号 / 客户 / 电话 / 商品名"
          clearable
          style="width: 240px"
          :prefix-icon="Search"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.channel" placeholder="销售渠道" clearable style="width: 150px">
          <el-option v-for="item in channelOptions" :key="item.code" :label="item.label" :value="item.code" />
        </el-select>
        <el-select v-model="query.status" placeholder="订单状态" clearable style="width: 130px">
          <el-option v-for="item in statusOptions" :key="item.code" :label="item.label" :value="item.code" />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="下单起"
          end-placeholder="下单止"
          style="width: 250px"
        />
        <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="list" stripe border row-key="id" class="order-table">
        <el-table-column label="订单号 / 下单时间" min-width="160">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="w-name">{{ row.orderNo }}</span>
              <span class="muted">{{ formatTime(row.orderTime) }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="渠道" width="96">
          <template #default="{ row }">
            <el-tag :type="channelTagType(row.channel)" effect="light" size="small">
              {{ row.channelText }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="客户" min-width="130">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="customer-line">
                <span>{{ row.customerName || '—' }}</span>
                <el-tag v-if="row.customerId" size="small" type="primary" effect="plain">大客户</el-tag>
              </span>
              <span class="muted phone-text">{{ revealedPhones[row.id] || row.customerPhoneMasked || '未留电话' }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="货物" min-width="150">
          <template #default="{ row }">
            <div class="name-cell">
              <span class="ellipsis" :title="row.productSummary">{{ row.productSummary || '—' }}</span>
              <span class="muted">共 {{ row.totalQuantity ?? 0 }} 件 · {{ row.itemCount ?? 0 }} 款</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="金额" width="132" align="right">
          <template #default="{ row }">
            <div class="name-cell amount-cell">
              <span class="amount">{{ money(row.payAmount) }}</span>
              <span class="muted">商品 {{ money(row.itemAmount) }}</span>
              <span v-if="row.belowRetail" class="retail-flag">低于零售价</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="84" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" effect="light" size="small">{{ row.statusText }}</el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="176" align="center" fixed="right">
          <template #default="{ row }">
            <div class="op-bar">
              <el-tooltip
                :content="
                  !row.customerPhoneMasked
                    ? '该客户未留电话'
                    : revealedPhones[row.id]
                      ? '隐藏完整手机号'
                      : '查看完整手机号'
                "
                placement="top"
                :show-after="200"
              >
                <el-button
                  class="op-icon phone-eye"
                  :class="{ active: !!revealedPhones[row.id] }"
                  circle
                  text
                  :loading="phoneLoadingId === row.id"
                  :disabled="!row.customerPhoneMasked"
                  :aria-label="revealedPhones[row.id] ? '隐藏手机号' : '查看手机号'"
                  @click="togglePhone(row)"
                >
                  <el-icon>
                    <Hide v-if="revealedPhones[row.id]" />
                    <View v-else />
                  </el-icon>
                </el-button>
              </el-tooltip>
              <el-tooltip content="查看详情" placement="top" :show-after="200">
                <el-button class="op-icon" circle text aria-label="查看详情" @click="openDetail(row)">
                  <el-icon><Document /></el-icon>
                </el-button>
              </el-tooltip>
              <template v-if="canWrite">
                <template v-if="row.canApprove">
                  <el-tooltip content="审批通过（转待发货）" placement="top" :show-after="200">
                    <el-button
                      class="op-icon"
                      circle
                      text
                      type="success"
                      aria-label="审批通过"
                      @click="handleApprove(row, true)"
                    >
                      <el-icon><CircleCheck /></el-icon>
                    </el-button>
                  </el-tooltip>
                  <el-tooltip content="审批驳回" placement="top" :show-after="200">
                    <el-button
                      class="op-icon"
                      circle
                      text
                      type="danger"
                      aria-label="审批驳回"
                      @click="handleApprove(row, false)"
                    >
                      <el-icon><CircleClose /></el-icon>
                    </el-button>
                  </el-tooltip>
                </template>
                <el-tooltip v-if="row.canEdit" content="编辑订单" placement="top" :show-after="200">
                  <el-button class="op-icon" circle text type="primary" aria-label="编辑订单" @click="openEdit(row)">
                    <el-icon><EditPen /></el-icon>
                  </el-button>
                </el-tooltip>
                <el-tooltip
                  v-if="row.nextStatus"
                  :content="row.nextStatus === 'S' ? '发货确认' : '标记完成'"
                  placement="top"
                  :show-after="200"
                >
                  <el-button
                    class="op-icon"
                    circle
                    text
                    type="success"
                    :aria-label="row.nextStatus === 'S' ? '发货确认' : '标记完成'"
                    @click="changeStatus(row, row.nextStatus, row.nextStatusText || '更新状态')"
                  >
                    <el-icon>
                      <Van v-if="row.nextStatus === 'S'" />
                      <CircleCheck v-else />
                    </el-icon>
                  </el-button>
                </el-tooltip>
                <el-tooltip
                  v-if="row.canCancel || row.canDelete"
                  content="更多操作"
                  placement="top"
                  :show-after="200"
                >
                  <el-dropdown
                    trigger="click"
                    placement="bottom-end"
                    @command="onMoreCommand($event, row)"
                  >
                    <el-button class="op-icon" circle text aria-label="更多操作">
                      <el-icon><MoreFilled /></el-icon>
                    </el-button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item v-if="row.canCancel" command="cancel" :icon="CircleClose">
                          取消订单
                        </el-dropdown-item>
                        <el-dropdown-item v-if="row.canDelete" command="delete" divided :icon="Delete">
                          删除订单
                        </el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </el-tooltip>
              </template>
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

    <!-- 新增 / 编辑 -->
    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑订单' : '新增订单'"
      width="960px"
      top="5vh"
      destroy-on-close
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <div class="form-grid">
          <el-form-item label="销售渠道" prop="channel">
            <el-select v-model="form.channel" placeholder="选择渠道" filterable style="width: 100%">
              <el-option v-for="item in channelOptions" :key="item.code" :label="item.label" :value="item.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="下单时间" prop="orderTime">
            <el-date-picker
              v-model="form.orderTime"
              type="datetime"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="选择下单时间"
              style="width: 100%"
            />
          </el-form-item>
        </div>

        <div class="form-grid">
          <el-form-item label="订单号" prop="orderNo">
            <el-input v-model="form.orderNo" maxlength="40" placeholder="留空自动生成 SO+日期+序号" />
          </el-form-item>
          <!-- 关联大客户：选中后写入 customer_id，大客户页面的「购买记录」才查得到这笔单 -->
          <el-form-item label="关联大客户">
            <el-select
              v-model="form.customerId"
              filterable
              remote
              clearable
              :remote-method="searchCustomers"
              :loading="customerLoading"
              placeholder="散客可不选；选中会自动带出姓名与电话"
              style="width: 100%"
              @change="onCustomerChange"
            >
              <el-option
                v-for="c in customerOptions"
                :key="c.id"
                :label="c.phone ? `${c.name} · ${c.phone}` : c.name"
                :value="c.id"
              />
            </el-select>
          </el-form-item>
        </div>

        <div class="form-grid">
          <el-form-item label="客户名称" prop="customerName">
            <el-input v-model="form.customerName" maxlength="50" placeholder="买家昵称 / 姓名，如：小林" />
          </el-form-item>
          <el-form-item label="客户电话" prop="customerPhone">
            <el-input v-model="form.customerPhone" maxlength="30" placeholder="方便客服联系，可空" />
          </el-form-item>
        </div>

        <!-- 发货地址：来自仓库设置里的「使用中 + 正常仓」，目前只有上海库，新增默认选中 -->
        <el-form-item label="发货地址" prop="warehouseId">
          <div class="warehouse-block">
            <el-select
              v-model="form.warehouseId"
              :loading="warehouseLoading"
              filterable
              placeholder="选择发货仓库"
              class="warehouse-select"
            >
              <el-option
                v-for="w in warehouseSelectOptions"
                :key="w.id"
                :label="w.warehouseName"
                :value="w.id"
              >
                <span>{{ w.warehouseName }}</span>
                <span v-if="w.warehouseAddress" class="opt-sub">{{ w.warehouseAddress }}</span>
              </el-option>
            </el-select>
            <span v-if="selectedWarehouse?.warehouseAddress" class="warehouse-addr">
              {{ selectedWarehouse.warehouseAddress }}
            </span>
          </div>
        </el-form-item>

        <!-- 收货地址：省市区三级联动 + 门牌号。分开存是为了以后按省统计运费 / 对接物流面单 -->
        <el-form-item label="收货地址" prop="addressDetail">
          <div class="address-block">
            <el-cascader
              v-model="form.areaCodes"
              :options="areaOptions"
              :props="areaProps"
              :loading="areaLoading"
              placeholder="省 / 市 / 区"
              clearable
              filterable
              class="address-area"
              style="flex: 0 0 400px; width: 400px"
            />
            <el-input
              v-model="form.addressDetail"
              maxlength="200"
              placeholder="街道 / 路名 + 门牌号，如：科技园南路 8 号 3 栋 501"
              class="address-detail"
            />
          </div>
          <div v-if="addressPreview" class="address-preview">收货地址预览：{{ addressPreview }}</div>
        </el-form-item>

        <!-- 商品明细 -->
        <div class="items-block">
          <div class="items-head">
            <span class="items-title">商品明细</span>
            <el-button size="small" :icon="Plus" @click="addItem">添加一行</el-button>
          </div>

          <el-table :data="form.items" border size="small" class="items-table">
            <el-table-column label="关联商品（可选）" width="230">
              <template #default="{ row }">
                <!-- 下拉直接选；选项多时在框里输入关键字即可筛选（名称 / SKU 都能搜） -->
                <el-select
                  v-model="row.productId"
                  filterable
                  clearable
                  :loading="productLoading"
                  placeholder="下拉选择，可输入搜索"
                  style="width: 100%"
                  @change="handlePickProduct(row)"
                >
                  <el-option
                    v-for="p in optionsForRow(row)"
                    :key="p.id"
                    :label="p.code ? `${p.name}（${p.code}）` : p.name"
                    :value="p.id"
                  >
                    <span>{{ p.name }}</span>
                    <span v-if="p.code" class="opt-sub">{{ p.code }}</span>
                  </el-option>
                </el-select>
              </template>
            </el-table-column>

            <el-table-column label="商品名称" min-width="180">
              <template #default="{ row }">
                <el-input v-model="row.productName" maxlength="200" placeholder="未建档的款直接填名称" />
              </template>
            </el-table-column>

            <el-table-column label="单价（元）" width="136">
              <template #default="{ row }">
                <el-input-number v-model="row.unitPrice" :min="0" :precision="2" :step="10" :controls="false" style="width: 100%" />
                <div v-if="row.retailPrice != null" class="retail-ref" :class="{ low: isRowBelowRetail(row) }">
                  <span>零售价 ¥{{ Number(row.retailPrice).toFixed(2) }}</span>
                  <span v-if="isRowBelowRetail(row)" class="low-tag">低于零售价</span>
                </div>
              </template>
            </el-table-column>

            <el-table-column label="件数" width="96">
              <template #default="{ row }">
                <el-input-number v-model="row.quantity" :min="1" :precision="0" :controls="false" style="width: 100%" />
              </template>
            </el-table-column>

            <el-table-column label="小计" width="106" align="right">
              <template #default="{ row }">{{ money(itemSubtotal(row)) }}</template>
            </el-table-column>

            <el-table-column label="" width="52" align="center">
              <template #default="{ $index }">
                <el-button link type="danger" size="small" @click="removeItem($index)">删</el-button>
              </template>
            </el-table-column>
          </el-table>

              <div class="items-summary">
                <div class="sum-field">
                  <span>运费</span>
                  <el-input-number v-model="form.freightAmount" :min="0" :precision="2" :step="1" :controls="false" style="width: 110px" />
                </div>
                <div class="sum-field">
                  <span>优惠</span>
                  <el-input-number v-model="form.discountAmount" :min="0" :precision="2" :step="10" :controls="false" style="width: 110px" />
                </div>
                <div class="sum-field">
                  <span>商品金额</span>
                  <b>{{ money(itemTotal) }}</b>
                </div>
                <div class="sum-field">
                  <span>实付</span>
                  <b class="sum-pay">{{ money(payPreview) }}</b>
                </div>
              </div>
              <div v-if="needsApproval" class="approval-hint">
                <el-icon><WarningFilled /></el-icon>
                <span>订单含低于建议零售价的明细，保存后将进入「待审批」，主管审批通过后才转为「待发货」。</span>
              </div>
            </div>

            <el-form-item label="备注" prop="remark" class="remark-item">
              <el-input
                v-model="form.remark"
                type="textarea"
                :rows="2"
                maxlength="500"
                show-word-limit
                placeholder="如：买家要求发顺丰、赠品已附"
              />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" title="订单详情" size="660px" destroy-on-close>
      <div v-if="detail" class="detail">
        <div class="detail-head">
          <div>
            <div class="detail-no">{{ detail.orderNo }}</div>
            <div class="muted">{{ formatTime(detail.orderTime) }} 下单 · {{ detail.channelText }}</div>
          </div>
          <el-tag :type="statusTagType(detail.status)" effect="light">{{ detail.statusText }}</el-tag>
        </div>

        <el-descriptions :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="客户">{{ detail.customerName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="电话">{{ detail.customerPhone || '—' }}</el-descriptions-item>
          <el-descriptions-item label="发货地址" :span="2">
            {{ warehouseText(detail.warehouseName, detail.warehouseAddress) }}
          </el-descriptions-item>
          <el-descriptions-item label="收货地址" :span="2">{{ detail.receiverAddress || '—' }}</el-descriptions-item>
          <el-descriptions-item label="经办人">{{ detail.operator || '—' }}</el-descriptions-item>
          <el-descriptions-item label="件数">{{ detail.totalQuantity ?? 0 }} 件</el-descriptions-item>
          <el-descriptions-item label="商品金额">{{ money(detail.itemAmount) }}</el-descriptions-item>
          <el-descriptions-item label="运费 / 优惠">
            {{ money(detail.freightAmount) }} / −{{ money(detail.discountAmount) }}
          </el-descriptions-item>
          <el-descriptions-item label="实付金额">
            <b class="sum-pay">{{ money(detail.payAmount) }}</b>
          </el-descriptions-item>
          <el-descriptions-item label="发货时间">{{ formatTime(detail.shipTime) }}</el-descriptions-item>
          <el-descriptions-item label="完成时间">{{ formatTime(detail.finishTime) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.status === 'W'" label="审批状态" :span="2">
            <span class="pending-approval-text">含低于建议零售价的明细，等待主管审批</span>
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.approveUserName" label="审批人">{{ detail.approveUserName }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.approveUserName" label="审批时间">{{ formatTime(detail.approveTime) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.approveRemark" label="审批意见" :span="2">{{ detail.approveRemark }}</el-descriptions-item>
          <el-descriptions-item label="创建时间" :span="2">{{ formatTime(detail.createTime) }}</el-descriptions-item>
        </el-descriptions>

        <div class="detail-section-title">商品明细</div>
        <el-table :data="detail.items || []" border size="small">
          <el-table-column label="商品" min-width="170">
            <template #default="{ row }">
              <div class="name-cell">
                <span>{{ row.productName }}</span>
                <span class="muted">{{ row.productCode || '未关联 SKU' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="单价" width="104" align="right">
            <template #default="{ row }">
              <div class="detail-price">
                <span>{{ money(row.unitPrice) }}</span>
                <span v-if="row.belowRetail" class="low-tag">低于零售价</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="建议零售价" width="104" align="right">
            <template #default="{ row }">
              <span v-if="row.retailPrice !== null && row.retailPrice !== undefined">
                {{ money(row.retailPrice) }}
              </span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column label="件数" width="66" align="center" prop="quantity" />
          <el-table-column label="小计" width="100" align="right">
            <template #default="{ row }">{{ money(row.amount) }}</template>
          </el-table-column>
        </el-table>

        <div v-if="detail.remark" class="detail-section-title">备注</div>
        <pre v-if="detail.remark" class="detail-remark">{{ detail.remark }}</pre>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  CircleCheck,
  CircleClose,
  Delete,
  Document,
  EditPen,
  Hide,
  MoreFilled,
  Plus,
  Refresh,
  Search,
  Tickets,
  Van,
  View,
  WarningFilled
} from '@element-plus/icons-vue'
import {
  approveSalesOrderApi,
  changeSalesOrderStatusApi,
  createSalesOrderApi,
  deleteSalesOrderApi,
  getSalesOrderApi,
  getSalesOrderDictsApi,
  getSalesOrderSummaryApi,
  pageSalesOrdersApi,
  updateSalesOrderApi,
  type SalesOrder,
  type SalesOrderQueryParams,
  type SalesOrderSaveParams,
  type SalesOrderSummary
} from '@/api/order'
import { getKeyCustomerOptionsApi, type KeyCustomerOption } from '@/api/customer'
import { pageProductsApi, type FigureProduct } from '@/api/product'
import { pageWarehousesApi, type Warehouse } from '@/api/warehouse'
import { areaLabelsOf, codesOfNames, joinAddress, loadAreaOptions, parseAddress, type AreaOption } from '@/utils/chinaArea'
import { useUserStore } from '@/stores/user'
import { canMaintainSalesOrder } from '@/utils/role'

const userStore = useUserStore()
/** 销售岗 + 主管级才能改单；其他角色只读（与后端 requireWriter 同源） */
const canWrite = computed(() => canMaintainSalesOrder(userStore.userInfo))

/* ==================== 字典 ==================== */

const channelDict = ref<Record<string, string>>({})
const statusDict = ref<Record<string, string>>({})

const channelOptions = computed(() =>
  Object.entries(channelDict.value).map(([code, label]) => ({ code, label }))
)
const statusOptions = computed(() =>
  Object.entries(statusDict.value).map(([code, label]) => ({ code, label }))
)

/* ==================== 统计 ==================== */

const summary = ref<SalesOrderSummary>({ total: 0, pending: 0, pendingApproval: 0, monthOrders: 0, monthAmount: 0 })

/* ==================== 列表 ==================== */

const loading = ref(false)
const list = ref<SalesOrder[]>([])
const total = ref(0)

/** 日期区间与 query.startDate / endDate 双向同步，避免在模板里拆数组 */
const dateRange = ref<[string, string] | null>(null)

const query = reactive({
  page: 1,
  size: 10,
  keyword: '',
  channel: '',
  status: ''
})

async function fetchList() {
  loading.value = true
  try {
    const params: SalesOrderQueryParams = {
      page: query.page,
      size: query.size,
      keyword: query.keyword || undefined,
      channel: query.channel || undefined,
      status: query.status || undefined,
      startDate: dateRange.value?.[0] || undefined,
      endDate: dateRange.value?.[1] || undefined
    }
    const data = await pageSalesOrdersApi(params)
    list.value = data.records
    total.value = data.total
    // 重新拉列表后恢复打码：已展开的完整手机号不保留，避免旁人看到
    revealedPhones.value = {}
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function fetchSummary() {
  try {
    summary.value = await getSalesOrderSummaryApi()
  } catch {
    /* 统计失败不影响列表使用 */
  }
}

async function fetchDicts() {
  try {
    const data = await getSalesOrderDictsApi()
    channelDict.value = data.channels || {}
    statusDict.value = data.statuses || {}
  } catch {
    // 兜底：字典接口挂了也要能看清状态，不能让整页空白
    statusDict.value = { P: '待发货', W: '待审批', S: '已发货', D: '已完成', R: '已驳回', X: '已取消' }
  }
}

async function refreshAll() {
  await Promise.all([fetchList(), fetchSummary(), fetchDicts()])
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.keyword = ''
  query.channel = ''
  query.status = ''
  dateRange.value = null
  query.page = 1
  fetchList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  fetchList()
}

/* ==================== 新增 / 编辑 ==================== */

interface ItemRow {
  productId: number | null
  productName: string
  productCode: string
  unitPrice: number
  /** 商品建议零售价快照（用于改价提示与低价审批预览）；无零售价 / 未建档为 null */
  retailPrice: number | null
  quantity: number
}

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  orderNo: '',
  channel: 'PDD',
  orderTime: nowString(),
  customerName: '',
  customerPhone: '',
  /** 关联大客户 id；散客为 null */
  customerId: null as number | null,
  /** 发货仓库 id（warehouse.id，即发货地址）；默认上海库 */
  warehouseId: null as number | null,
  /** 收货地址：省 / 市 / 区三级 code（cascader 值，长度 0 或 3） */
  areaCodes: [] as string[],
  /** 收货地址：街道 / 路名 + 门牌号 */
  addressDetail: '',
  freightAmount: 0,
  discountAmount: 0,
  remark: '',
  items: [] as ItemRow[]
})

/* ---------- 发货地址（发货仓库） ---------- */

const warehouseOptions = ref<Warehouse[]>([])
const warehouseLoading = ref(false)
/** 编辑老订单时，原发货仓库可能已停用不在可选项里，补一条避免下拉只显示 id */
const legacyWarehouse = ref<Warehouse | null>(null)

const warehouseSelectOptions = computed(() => {
  const list = warehouseOptions.value
  const legacy = legacyWarehouse.value
  return legacy && !list.some((w) => w.id === legacy.id) ? [...list, legacy] : list
})

const selectedWarehouse = computed(
  () => warehouseSelectOptions.value.find((w) => w.id === form.warehouseId) || null
)

/**
 * 可选的发货仓库：只取「使用中 + 正常仓」，按 sort_no 排序。
 * 目前只有上海库；以后在仓库设置里新增正常仓，下拉会自动出现，不用改代码。
 */
async function loadWarehouseOptions() {
  warehouseLoading.value = true
  try {
    const data = await pageWarehousesApi({ page: 1, size: 200, isReturn: 'N', status: 'A' })
    warehouseOptions.value = (data.records || [])
      .slice()
      .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0) || a.id - b.id)
  } catch {
    /* 加载失败不阻塞录单：若已有缓存继续用 */
  } finally {
    warehouseLoading.value = false
  }
}

/** 默认发货仓库：优先上海库，没有就取排序第一的正常仓 */
function defaultWarehouseId(): number | null {
  const list = warehouseOptions.value
  if (!list.length) return null
  const picked = list.find((w) => w.warehouseName.includes('上海')) || list[0]
  return picked ? picked.id : null
}

/* ---------- 省市区三级联动 ---------- */

const areaOptions = ref<AreaOption[]>([])
const areaLoading = ref(false)
let areaRequest: Promise<AreaOption[]> | null = null

const areaProps = {
  value: 'value',
  label: 'label',
  children: 'children',
  expandTrigger: 'hover' as const
}

/**
 * 省市区数据是静态文件，进页面就加载一次；弹窗打开时再调一次也不会重复请求。
 * 加载失败不让录单卡死：联动框空着，门牌号照填，地址仍能存下来。
 */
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
        ElMessage.error('省市区数据加载失败，刷新页面重试；门牌号仍可手动填写')
        return [] as AreaOption[]
      })
      .finally(() => {
        areaLoading.value = false
      })
  }
  return areaRequest
}

/** 发货地址预览：与后端拼接口径一致（跳过「市辖区」这类占位层） */
const addressPreview = computed(() => joinAddress(form.areaCodes, form.addressDetail, areaOptions.value))

/**
 * 把订单上的地址回填到联动框。
 * <p>
 * 优先用 province / city / district 三列；老订单没有这三列，
 * 就试着从整串地址里反解，拆不出来就把整串放进门牌号 —— 原样保存，不丢字。
 */
async function fillAddress(row: SalesOrder) {
  const options = await ensureAreaOptions()
  if (!options.length) {
    form.areaCodes = []
    form.addressDetail = row.receiverAddress || row.addressDetail || ''
    return
  }
  if (row.province || row.city || row.district) {
    form.areaCodes = codesOfNames(options, [row.province, row.city, row.district])
    form.addressDetail = row.addressDetail || ''
    if (form.areaCodes.length === 0) {
      form.addressDetail = row.receiverAddress || row.addressDetail || ''
    }
    return
  }
  const parsed = parseAddress(row.receiverAddress, options)
  form.areaCodes = parsed?.codes || []
  form.addressDetail = parsed ? parsed.detail : row.receiverAddress || ''
}

/* 大客户下拉：远程搜索，避免一次性拉几百条档案 */
const customerOptions = ref<KeyCustomerOption[]>([])
const customerLoading = ref(false)
/** 最近一次拉到的选项，用于选中后回填姓名电话（选中项可能已不在当前搜索结果里） */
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

/** 选中大客户时把姓名 / 电话带出来；清空时不动已填内容，避免误删手填数据 */
function onCustomerChange(id: number | null | undefined) {
  if (!id) return
  const c = customerCache.value[id] || customerOptions.value.find((x) => x.id === id)
  if (!c) return
  form.customerName = c.name
  form.customerPhone = c.phone || ''
}

const rules: FormRules = {
  channel: [{ required: true, message: '请选择销售渠道', trigger: 'change' }],
  orderTime: [{ required: true, message: '请选择下单时间', trigger: 'change' }],
  orderNo: [{ max: 40, message: '订单号最多 40 个字符', trigger: 'blur' }],
  customerName: [{ max: 50, message: '客户名称最多 50 个字符', trigger: 'blur' }],
  customerPhone: [{ max: 30, message: '客户电话最多 30 个字符', trigger: 'blur' }],
  addressDetail: [{ max: 200, message: '门牌号最多 200 个字符', trigger: 'blur' }],
  remark: [{ max: 500, message: '备注最多 500 个字符', trigger: 'blur' }]
}

function emptyItem(): ItemRow {
  return { productId: null, productName: '', productCode: '', unitPrice: 0, retailPrice: null, quantity: 1 }
}

function addItem() {
  form.items.push(emptyItem())
}

function removeItem(index: number) {
  form.items.splice(index, 1)
}

function itemSubtotal(row: ItemRow) {
  const price = Number(row.unitPrice) || 0
  const qty = Number(row.quantity) || 0
  return Math.round(price * qty * 100) / 100
}

/** 单行是否低于商品建议零售价（零售价有值且 > 0 才参与比较） */
function isRowBelowRetail(row: ItemRow) {
  const retail = row.retailPrice
  return retail !== null && retail !== undefined && Number(retail) > 0 && Number(row.unitPrice) < Number(retail)
}

/** 含任一低于建议零售价的已填明细 → 保存后进入待审批（与后端判定口径一致，最终以后端为准） */
const needsApproval = computed(() =>
  form.items.some((row) => row.productName.trim().length > 0 && isRowBelowRetail(row))
)

/** 商品金额合计（前端只用于弹窗内的即时预览，落库金额仍以后端重算为准） */
const itemTotal = computed(() => form.items.reduce((sum, row) => sum + itemSubtotal(row), 0))

/** 实付预览：商品 + 运费 − 优惠，最低 0（与后端 fillTotals 口径一致） */
const payPreview = computed(() => {
  const value = itemTotal.value + (Number(form.freightAmount) || 0) - (Number(form.discountAmount) || 0)
  return Math.max(0, Math.round(value * 100) / 100)
})

/* ---------- 商品库下拉（本地筛选，选项多时可输入名称 / SKU 搜索） ---------- */

const productLoading = ref(false)
const productOptions = ref<FigureProduct[]>([])

/**
 * 一次性拉起启用中的商品，弹窗里的「关联商品」直接下拉选、输入即筛选。
 * 商品数量目前很少，一次取 500 条（接口上限）够用；超过时仍可输入关键字定位。
 */
async function loadProductOptions() {
  productLoading.value = true
  try {
    const data = await pageProductsApi({ page: 1, size: 500, status: 1 })
    productOptions.value = data.records || []
  } catch {
    /* 加载失败不阻塞录单：商品名称仍可手填 */
  } finally {
    productLoading.value = false
  }
}

/**
 * 某一行可选的下拉项。
 * <p>已选中的商品如果不在当前选项里（编辑历史订单、或商品已停用），
 * 补一条合成选项，否则下拉会显示成一个光秃秃的 ID。
 */
function optionsForRow(row: ItemRow) {
  if (row.productId && !productOptions.value.some((p) => p.id === row.productId)) {
    return [
      {
        id: row.productId,
        name: row.productName || `商品 #${row.productId}`,
        code: row.productCode || null
      } as FigureProduct,
      ...productOptions.value
    ]
  }
  return productOptions.value
}

/**
 * 选中商品后回填名称 / SKU，并把商品档案的「建议零售价」带出为成交单价。
 * <p>
 * 单价仍可直接改（低于零售价会提示并触发审批）；同一商品可重复选多行（例如一单里
 * 一款卖 899、另一款同款卖 799），所以这里不做任何去重。清空关联商品时只清零售价基准，
 * 名称与已填单价保留。
 */
function handlePickProduct(row: ItemRow) {
  if (!row.productId) {
    row.retailPrice = null
    return
  }
  const product = optionsForRow(row).find((p) => p.id === row.productId)
  if (!product) return
  row.productName = product.name
  row.productCode = product.code || ''
  const retail = product.retailPrice ?? null
  row.retailPrice = retail
  if (retail !== null && Number(retail) > 0) {
    row.unitPrice = Number(retail)
  }
}

function resetForm() {
  form.orderNo = ''
  form.channel = 'PDD'
  form.orderTime = nowString()
  form.customerName = ''
  form.customerPhone = ''
  form.customerId = null
  form.warehouseId = defaultWarehouseId()
  form.areaCodes = []
  form.addressDetail = ''
  form.freightAmount = 0
  form.discountAmount = 0
  form.remark = ''
  form.items = [emptyItem()]
  editingId.value = null
  legacyWarehouse.value = null
  customerOptions.value = []
  formRef.value?.clearValidate()
}

async function openCreate() {
  resetForm()
  // 新单先加载一页客户选项，方便直接选（不搜也能看到前 200 个维护中的客户）
  searchCustomers('')
  void ensureAreaOptions()
  dialogVisible.value = true
  // 发货仓库每次打开都拉一次最新（仓库设置里新建的正常仓立刻可选），默认选中上海库
  await loadWarehouseOptions()
  if (!form.warehouseId) form.warehouseId = defaultWarehouseId()
  void loadProductOptions()
}

function openEdit(row: SalesOrder) {
  resetForm()
  editingId.value = row.id
  form.orderNo = row.orderNo
  form.channel = row.channel
  form.orderTime = formatTime(row.orderTime)
  form.customerName = row.customerName || ''
  // 列表接口不下发完整手机号：先留空，等详情接口回来再回填，避免保存时把原电话冲掉
  form.customerPhone = ''
  form.customerId = row.customerId ?? null
  form.warehouseId = row.warehouseId ?? null
  if (row.warehouseId) {
    legacyWarehouse.value = {
      id: row.warehouseId,
      warehouseName: row.warehouseName || `仓库 #${row.warehouseId}`,
      warehouseAddress: row.warehouseAddress || ''
    } as Warehouse
  }
  void fillAddress(row)
  form.freightAmount = Number(row.freightAmount) || 0
  form.discountAmount = Number(row.discountAmount) || 0
  form.remark = row.remark || ''
  form.items = []
  void loadWarehouseOptions().then(() => {
    if (editingId.value !== row.id) return
    if (!form.warehouseId) form.warehouseId = defaultWarehouseId()
  })
  void loadProductOptions()

  // 编辑要带出明细：列表里没有，得单独取详情
  dialogVisible.value = true
  // 已关联的客户要先塞进选项，否则下拉只能显示成一个光秃秃的 id
  if (form.customerId) {
    const picked: KeyCustomerOption = {
      id: form.customerId,
      name: form.customerName || `客户 #${form.customerId}`,
      phone: ''
    }
    customerCache.value = { ...customerCache.value, [picked.id]: picked }
    customerOptions.value = [picked]
  } else {
    searchCustomers('')
  }
  getSalesOrderApi(row.id)
    .then((data) => {
      if (editingId.value !== row.id) return
      // 详情接口才带完整客户电话：回填表单与已选大客户选项
      form.customerPhone = data.customerPhone || ''
      if (form.customerId) {
        const picked: KeyCustomerOption = {
          id: form.customerId,
          name: data.customerName || form.customerName || `客户 #${form.customerId}`,
          phone: data.customerPhone || ''
        }
        customerCache.value = { ...customerCache.value, [picked.id]: picked }
        customerOptions.value = [picked]
      }
      form.items = (data.items || []).map((item) => ({
        productId: item.productId ?? null,
        productName: item.productName,
        productCode: item.productCode || '',
        unitPrice: Number(item.unitPrice) || 0,
        retailPrice: item.retailPrice ?? null,
        quantity: Number(item.quantity) || 1
      }))
      if (form.items.length === 0) form.items = [emptyItem()]
    })
    .catch(() => {
      form.items = [emptyItem()]
    })
}

async function handleSubmit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  const items = form.items.filter((row) => row.productName.trim())
  if (items.length === 0) {
    ElMessage.warning('请至少添加一款商品')
    return
  }

  // 省市区拆成三段独立提交，完整地址由后端拼（口径唯一）；这里仍带上拼接结果，
  // 万一遇到还没升级的后端，地址也不会丢
  const areaLabels = areaLabelsOf(form.areaCodes, areaOptions.value)
  const addressDetail = form.addressDetail.trim()

  const payload: SalesOrderSaveParams = {
    orderNo: form.orderNo.trim() || undefined,
    channel: form.channel,
    customerName: form.customerName.trim() || undefined,
    customerPhone: form.customerPhone.trim() || undefined,
    customerId: form.customerId ?? undefined,
    warehouseId: form.warehouseId ?? undefined,
    province: areaLabels[0] || undefined,
    city: areaLabels[1] || undefined,
    district: areaLabels[2] || undefined,
    addressDetail: addressDetail || undefined,
    receiverAddress: addressPreview.value || undefined,
    orderTime: form.orderTime,
    freightAmount: Number(form.freightAmount) || 0,
    discountAmount: Number(form.discountAmount) || 0,
    remark: form.remark.trim() || undefined,
    items: items.map((row) => ({
      productId: row.productId ?? null,
      productName: row.productName.trim(),
      productCode: row.productCode || undefined,
      unitPrice: Number(row.unitPrice) || 0,
      quantity: Number(row.quantity) || 1
    }))
  }

  submitting.value = true
  try {
    const willApprove = needsApproval.value
    if (editingId.value) {
      await updateSalesOrderApi(editingId.value, payload)
      ElMessage.success(willApprove ? '保存成功，订单已重新进入待审批' : '保存成功')
    } else {
      await createSalesOrderApi(payload)
      ElMessage.success(willApprove ? '已保存，订单已提交审批（待审批）' : '新增成功')
    }
    dialogVisible.value = false
    await refreshAll()
  } catch {
    /* 错误提示由请求拦截器统一弹出 */
  } finally {
    submitting.value = false
  }
}

/* ==================== 低价单审批：通过 / 驳回 ==================== */

async function handleApprove(row: SalesOrder, approved: boolean) {
  let remark: string | undefined
  try {
    if (approved) {
      const result = await ElMessageBox.prompt(
        `确认审批通过订单「${row.orderNo}」？明细含低于建议零售价的成交价，通过后转为「待发货」。`,
        '审批通过',
        {
          confirmButtonText: '通过',
          cancelButtonText: '取消',
          inputPlaceholder: '审批意见（可空）',
          inputValue: '',
          type: 'success'
        }
      )
      remark = (result as { value?: string }).value?.trim() || undefined
    } else {
      const result = await ElMessageBox.prompt(
        `确认驳回订单「${row.orderNo}」？驳回后订单变为「已驳回」，不再继续流转。`,
        '审批驳回',
        {
          confirmButtonText: '驳回',
          cancelButtonText: '取消',
          inputPlaceholder: '请填写驳回原因（必填）',
          inputValue: '',
          type: 'warning',
          inputValidator: (value: string) => (value && value.trim() ? true : '请填写驳回原因')
        }
      )
      remark = (result as { value?: string }).value?.trim() || ''
    }
  } catch {
    return
  }
  try {
    await approveSalesOrderApi(row.id, approved, remark)
    ElMessage.success(approved ? '已审批通过，订单转为待发货' : '已驳回该订单')
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 状态流转 / 删除 ==================== */

async function changeStatus(row: SalesOrder, target: string, actionText: string) {
  let remark: string | undefined
  try {
    const result = await ElMessageBox.prompt(
      target === 'X'
        ? `确定取消订单「${row.orderNo}」？取消后订单不再计入销售额。`
        : `确认「${actionText}」订单「${row.orderNo}」？可以顺手写一句备注。`,
      `${actionText}订单`,
      {
        confirmButtonText: actionText,
        cancelButtonText: '取消',
        inputPlaceholder: '备注（可空）',
        inputValue: '',
        type: 'warning'
      }
    )
    remark = (result as { value?: string }).value || undefined
  } catch {
    return
  }
  try {
    await changeSalesOrderStatusApi(row.id, target, remark)
    ElMessage.success(`已${actionText}`)
    await Promise.all([fetchList(), fetchSummary()])
  } catch {
    /* 拦截器已提示 */
  }
}

function onMoreCommand(command: string | number | object, row: SalesOrder) {
  if (command === 'cancel') {
    changeStatus(row, 'X', '取消')
  } else if (command === 'delete') {
    handleDelete(row)
  }
}

async function handleDelete(row: SalesOrder) {
  try {
    await ElMessageBox.confirm(`确定删除订单「${row.orderNo}」？删除后不可恢复，请谨慎操作。`, '删除订单', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteSalesOrderApi(row.id)
    ElMessage.success('删除成功')
    // 删掉当前页最后一条时回退一页，避免停在空页
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    await refreshAll()
  } catch {
    /* 拦截器已提示 */
  }
}

/* ==================== 客户手机号：点操作栏眼睛查看 / 隐藏 ==================== */

/** 已展开完整手机号的记录：id → 完整号码（列表接口不下发明文，需要时调详情接口取） */
const revealedPhones = ref<Record<number, string>>({})
const phoneLoadingId = ref<number | null>(null)

async function togglePhone(row: SalesOrder) {
  if (revealedPhones.value[row.id]) {
    const next = { ...revealedPhones.value }
    delete next[row.id]
    revealedPhones.value = next
    return
  }
  if (!row.customerPhoneMasked) return
  phoneLoadingId.value = row.id
  try {
    const detail = await getSalesOrderApi(row.id)
    if (detail.customerPhone) {
      revealedPhones.value = { ...revealedPhones.value, [row.id]: detail.customerPhone }
    } else {
      ElMessage.info('该客户未留电话')
    }
  } catch {
    /* 错误提示由请求拦截器统一弹出 */
  } finally {
    phoneLoadingId.value = null
  }
}

/* ==================== 详情 ==================== */

const detailVisible = ref(false)
const detail = ref<SalesOrder | null>(null)

async function openDetail(row: SalesOrder) {
  detailVisible.value = true
  detail.value = row
  try {
    detail.value = await getSalesOrderApi(row.id)
  } catch {
    /* 取不到详情就展示列表已有的字段 */
  }
}

/* ==================== 展示辅助 ==================== */

const STATUS_TAG: Record<string, 'primary' | 'success' | 'info' | 'warning' | 'danger'> = {
  W: 'danger',
  P: 'warning',
  S: 'primary',
  D: 'success',
  R: 'danger',
  X: 'info'
}

const CHANNEL_TAG: Record<string, 'primary' | 'success' | 'info' | 'warning' | 'danger'> = {
  PDD: 'danger',
  DOUYIN: 'primary',
  MINIAPP: 'success',
  TAOBAO: 'warning',
  JD: 'danger',
  XHS: 'danger',
  WECHAT: 'success',
  OFFLINE: 'info',
  OTHER: 'info'
}

function statusTagType(status: string) {
  return STATUS_TAG[status] || 'info'
}

function channelTagType(channel: string) {
  return CHANNEL_TAG[channel] || 'info'
}

/** 金额：¥1,299.00；空值显示 ——，不出现 NaN */
function money(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '—'
  return `¥${Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/** 后端 LocalDateTime 是 ISO 串，统一显示成 yyyy-MM-dd HH:mm */
function formatTime(value?: string | null) {
  if (!value) return '—'
  return value.replace('T', ' ').slice(0, 16)
}

/** 当前时间字符串，作为下单时间默认值（格式与后端 @JsonFormat 一致） */
function nowString() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

/** 详情里的发货地址：仓库名（地址），缺名称时显示 —— */
function warehouseText(name?: string | null, address?: string | null) {
  if (!name) return '—'
  return address ? `${name}（${address}）` : name
}

onMounted(() => {
  refreshAll()
  // 提前把省市区 / 发货仓库 / 商品选项拉下来，打开新增弹窗时立即可用
  void ensureAreaOptions()
  void loadWarehouseOptions()
  void loadProductOptions()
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

/* 指标卡（5 列：订单总数 / 待审批 / 待发货 / 本月订单 / 本月销售额） */
.kpi-row {
  display: grid;
  grid-template-columns: repeat(5, minmax(140px, 1fr));
  gap: 12px;
  margin-bottom: 18px;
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
  font-size: 22px;
  font-weight: 700;
  color: #303133;
  margin: 6px 0 4px;
  line-height: 1.1;
}

.kpi-value.tone-green {
  color: #67c23a;
}
.kpi-value.tone-blue {
  color: #409eff;
}
.kpi-value.tone-orange {
  color: #e6a23c;
}

.kpi-value.tone-red {
  color: #f56c6c;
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

.order-table {
  width: 100%;
}

/* 列较多：收紧单元格左右内边距，1280 宽度下也能完整展示操作列 */
.order-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

/* 操作栏：统一正方形图标按钮，行高一致不忽高忽低 */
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

.op-bar .op-icon.el-button.is-text.el-button--danger {
  color: #f56c6c;
}

/* 手机号已展开（眼睛处于「隐藏」态）时用主色高亮，和普通操作区分 */
.op-bar .op-icon.phone-eye.active.el-button.is-text {
  color: #409eff;
  background: #ecf5ff;
}

.op-bar .op-icon.phone-eye.is-disabled.el-button.is-text {
  color: #c0c4cc;
}

/* el-dropdown 默认 inline-flex + vertical-align:top 会把「更多」顶高，这里和相邻按钮同一基线 */
.op-bar :deep(.el-dropdown) {
  display: inline-flex;
  align-items: center;
  height: 28px;
  line-height: 1;
  vertical-align: middle;
}

.name-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.4;
}

/* 客户名 + 「大客户」标签同一行，标签不换行、不挤压名字 */
.customer-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.phone-text {
  font-variant-numeric: tabular-nums;
}

.customer-line > span:first-child {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.w-name {
  font-weight: 500;
  color: #303133;
}

.muted {
  font-size: 12px;
  color: #909399;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.amount-cell {
  align-items: flex-end;
}

.amount {
  font-weight: 600;
  color: #f56c6c;
  font-size: 14px;
}

/* 「低于零售价」标记：列表金额列、明细单价旁、详情里通用 */
.retail-flag {
  font-size: 11px;
  line-height: 16px;
  padding: 0 5px;
  border-radius: 6px;
  color: #f56c6c;
  background: #fef0f0;
  white-space: nowrap;
}

.low-tag {
  font-size: 11px;
  line-height: 16px;
  padding: 0 4px;
  border-radius: 6px;
  color: #f56c6c;
  background: #fef0f0;
  white-space: nowrap;
}

/* 录单弹窗：单价输入框下方的建议零售价参考 */
.retail-ref {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px 4px;
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.4;
  color: #909399;
}

.detail-price {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  line-height: 1.4;
}

.pending-approval-text {
  color: #e6a23c;
}

/* 录单弹窗：低于零售价提示条 */
.approval-hint {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 10px;
  padding: 7px 10px;
  border: 1px solid #fde2e2;
  border-radius: 6px;
  background: #fef0f0;
  color: #f56c6c;
  font-size: 12px;
  line-height: 1.5;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

/* 弹窗表单 */
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}

/* 收货地址：省市区联动 + 门牌号 */
.warehouse-block {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.warehouse-select {
  flex: 0 0 320px;
  width: 320px;
}

.warehouse-addr {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.opt-sub {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
}

.address-block {
  display: flex;
  gap: 8px;
  width: 100%;
}

.address-area {
  /* 要放得下「广东省 / 深圳市 / 南山区」，太窄会被截成「广东省 / 深圳…」 */
  flex: 0 0 400px;
  width: 400px;
}

.address-detail {
  flex: 1 1 auto;
}

.address-preview {
  margin-top: 4px;
  line-height: 1.6;
  font-size: 12px;
  color: #909399;
}

.items-block {
  margin: 4px 0 16px;
  padding: 12px;
  border: 1px solid #f0f2f5;
  border-radius: 8px;
  background: #fafcff;
}

.items-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.items-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.items-table {
  width: 100%;
}

.items-summary {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 24px;
  margin-top: 12px;
  font-size: 13px;
  color: #606266;
}

.sum-field {
  display: flex;
  align-items: center;
  gap: 6px;
}

.sum-pay {
  color: #f56c6c;
  font-size: 16px;
}

.remark-item {
  margin-bottom: 0;
}

/* 详情抽屉 */
.detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.detail-no {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 4px;
}

.detail-desc {
  margin-bottom: 18px;
}

.detail-section-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin: 18px 0 10px;
}

.detail-remark {
  margin: 0;
  padding: 10px 12px;
  background: #fafcff;
  border: 1px solid #f0f2f5;
  border-radius: 6px;
  font-size: 12px;
  color: #606266;
  white-space: pre-wrap;
  font-family: inherit;
}
</style>
