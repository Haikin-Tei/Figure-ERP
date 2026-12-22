<!-- 首页 → 数据概览（经营数据看板，数据全部来自 /api/dashboard/overview 实时聚合） -->
<template>
  <div ref="pageRef" v-loading="loading" class="page-container dashboard-page">
    <!-- 头部 + 核心指标 -->
    <div class="card head-card">
      <div class="card-head">
        <h2 class="page-title">
          <el-icon><DataAnalysis /></el-icon>
          数据概览
        </h2>
        <div class="head-actions">
          <span v-if="overview" class="dash-updated">数据更新于 {{ fmtTime(overview.updatedAt) }}</span>
          <el-button class="dash-refresh-btn" :icon="Refresh" :loading="loading" @click="loadOverview">
            刷新
          </el-button>
        </div>
      </div>
      <p class="page-desc">
        汇总库存、出入库、销售订单、回收与储值卡的实时经营数据：顶部为核心指标，运营速览可直达对应模块；
        出入库趋势只统计已完成单据（不含转储调拨），本月销售额按实付金额统计并排除已取消订单。
      </p>

      <div v-if="loadError && !overview" class="dash-error">
        <el-empty :image-size="72" :description="loadError">
          <el-button type="primary" :icon="Refresh" @click="loadOverview">重新加载</el-button>
        </el-empty>
      </div>

      <template v-else>
        <!-- 核心指标（4 张） -->
        <div class="kpi-row dash-kpi-row">
          <div class="kpi dash-kpi" data-kpi="stock">
            <div class="kpi-main">
              <div class="kpi-label">库存总数</div>
              <div class="kpi-value tone-blue">
                {{ formatInt(summary.stockQuantity) }}<span class="kpi-unit">件</span>
              </div>
              <div class="kpi-sub">
                {{ formatInt(summary.stockSkuCount) }} 款在库 · 成本 ¥{{ money(summary.stockCost) }}
              </div>
            </div>
            <div class="kpi-icon icon-blue">
              <el-icon><Goods /></el-icon>
            </div>
          </div>

          <div class="kpi dash-kpi" data-kpi="inbound">
            <div class="kpi-main">
              <div class="kpi-label">今日入库</div>
              <div class="kpi-value tone-green">
                {{ formatInt(summary.todayInboundQuantity) }}<span class="kpi-unit">件</span>
              </div>
              <div class="kpi-sub">今日已入库 {{ formatInt(summary.todayInboundCount) }} 单</div>
            </div>
            <div class="kpi-icon icon-green">
              <el-icon><Upload /></el-icon>
            </div>
          </div>

          <div class="kpi dash-kpi" data-kpi="pending">
            <div class="kpi-main">
              <div class="kpi-label">待发货订单</div>
              <div class="kpi-value tone-orange">
                {{ formatInt(summary.pendingShipCount) }}<span class="kpi-unit">单</span>
              </div>
              <div class="kpi-sub">待发货金额 ¥{{ money(summary.pendingShipAmount) }}</div>
            </div>
            <div class="kpi-icon icon-orange">
              <el-icon><Van /></el-icon>
            </div>
          </div>

          <div class="kpi dash-kpi" data-kpi="sales">
            <div class="kpi-main">
              <div class="kpi-label">本月销售额</div>
              <div class="kpi-value tone-purple">¥{{ money(summary.monthSalesAmount) }}</div>
              <div class="kpi-sub">
                本月 {{ formatInt(summary.monthSalesCount) }} 单 · {{ formatInt(summary.monthSalesQuantity) }} 件（已排除取消单）
              </div>
            </div>
            <div class="kpi-icon icon-purple">
              <el-icon><TrendCharts /></el-icon>
            </div>
          </div>
        </div>
      </template>
    </div>

    <!-- 运营速览 -->
    <div class="card ops-card">
      <div class="section-head">
        <div class="section-titles">
          <span class="section-title">运营速览</span>
          <span class="section-sub">跨模块待办与存量，点击卡片直达对应页面</span>
        </div>
      </div>
      <div class="ops-grid">
        <div
          class="ops-item"
          data-ops="inbound"
          role="button"
          tabindex="0"
          @click="go('/stock/record')"
          @keyup.enter="go('/stock/record')"
        >
          <div class="ops-icon icon-orange"><el-icon><Box /></el-icon></div>
          <div class="ops-main">
            <div class="ops-label">待入库单</div>
            <div class="ops-value">{{ formatInt(ops.pendingInboundCount) }}<span class="ops-unit">单</span></div>
            <div class="ops-sub">草稿未确认</div>
          </div>
        </div>
        <div
          class="ops-item"
          data-ops="recycle"
          role="button"
          tabindex="0"
          @click="go('/recycle/list')"
          @keyup.enter="go('/recycle/list')"
        >
          <div class="ops-icon icon-cyan"><el-icon><RefreshLeft /></el-icon></div>
          <div class="ops-main">
            <div class="ops-label">待处理回收单</div>
            <div class="ops-value">{{ formatInt(ops.pendingRecycleCount) }}<span class="ops-unit">单</span></div>
            <div class="ops-sub">待收货 + 待验货</div>
          </div>
        </div>
        <div
          class="ops-item"
          data-ops="prepaid"
          role="button"
          tabindex="0"
          @click="go('/prepaid/order/list')"
          @keyup.enter="go('/prepaid/order/list')"
        >
          <div class="ops-icon icon-blue"><el-icon><CreditCard /></el-icon></div>
          <div class="ops-main">
            <div class="ops-label">有效储值卡</div>
            <div class="ops-value">{{ formatInt(ops.activePrepaidCount) }}<span class="ops-unit">张</span></div>
            <div class="ops-sub">未过期未退卡</div>
          </div>
        </div>
        <div
          class="ops-item"
          data-ops="balance"
          role="button"
          tabindex="0"
          @click="go('/prepaid/aftersale')"
          @keyup.enter="go('/prepaid/aftersale')"
        >
          <div class="ops-icon icon-amber"><el-icon><Wallet /></el-icon></div>
          <div class="ops-main">
            <div class="ops-label">储值余额</div>
            <div class="ops-value ops-money">¥{{ money(ops.prepaidBalance) }}</div>
            <div class="ops-sub">到账余额含赠送</div>
          </div>
        </div>
        <div
          class="ops-item"
          data-ops="customer"
          role="button"
          tabindex="0"
          @click="go('/acg/key-customer')"
          @keyup.enter="go('/acg/key-customer')"
        >
          <div class="ops-icon icon-purple"><el-icon><User /></el-icon></div>
          <div class="ops-main">
            <div class="ops-label">维护中大客户</div>
            <div class="ops-value">{{ formatInt(ops.customerCount) }}<span class="ops-unit">位</span></div>
            <div class="ops-sub">维护中档案</div>
          </div>
        </div>
        <div
          class="ops-item"
          data-ops="product"
          role="button"
          tabindex="0"
          @click="go('/stock/figure')"
          @keyup.enter="go('/stock/figure')"
        >
          <div class="ops-icon icon-green"><el-icon><Goods /></el-icon></div>
          <div class="ops-main">
            <div class="ops-label">在售商品</div>
            <div class="ops-value">{{ formatInt(ops.productCount) }}<span class="ops-unit">款</span></div>
            <div class="ops-sub">启用中档案</div>
          </div>
        </div>
      </div>
    </div>

    <!-- 图表区：出入库趋势 + 库存分布 -->
    <div class="chart-grid">
      <div class="card chart-card trend-card">
        <div class="section-head">
          <div class="section-titles">
            <span class="section-title">出入库趋势</span>
            <span class="section-sub">已完成单据，不含转储调拨；无业务的天计 0</span>
          </div>
          <el-radio-group v-model="trendDays" size="small" class="trend-days" @change="handleDaysChange">
            <el-radio-button :value="7">近 7 天</el-radio-button>
            <el-radio-button :value="30">近 30 天</el-radio-button>
            <el-radio-button :value="90">近 90 天</el-radio-button>
          </el-radio-group>
        </div>
        <div class="chart-body">
          <div v-show="hasTrendData" ref="lineChartRef" class="chart-canvas"></div>
          <el-empty
            v-if="!hasTrendData && !loading"
            class="chart-empty trend-empty"
            :image-size="72"
            :description="`近 ${trendDays} 天暂无出入库记录`"
          />
        </div>
        <div class="chart-foot trend-total">
          近 {{ overview?.days ?? trendDays }} 天合计：入库
          <b class="foot-in">{{ formatInt(trendInboundTotal) }}</b> 件 · 出库
          <b class="foot-out">{{ formatInt(trendOutboundTotal) }}</b> 件
        </div>
      </div>

      <div class="card chart-card pie-card">
        <div class="section-head">
          <div class="section-titles">
            <span class="section-title">库存分布</span>
            <span class="section-sub">按在库件数占比</span>
          </div>
          <el-radio-group v-model="pieDimension" size="small" class="pie-dimension" @change="renderPieChart">
            <el-radio-button value="brand">按品牌</el-radio-button>
            <el-radio-button value="warehouse">按仓库</el-radio-button>
          </el-radio-group>
        </div>
        <div class="chart-body">
          <div v-show="hasPieData" ref="pieChartRef" class="chart-canvas"></div>
          <el-empty
            v-if="!hasPieData && !loading"
            class="chart-empty pie-empty"
            :image-size="72"
            description="暂无库存数据"
          />
        </div>
        <div class="chart-foot">
          在库合计 <b>{{ formatInt(stockTotalQuantity) }}</b> 件 · 成本
          <b>¥{{ money(stockTotalCost) }}</b>
        </div>
      </div>
    </div>

    <!-- 底部：最新入库记录 + 最新销售订单 -->
    <div class="table-grid">
      <div class="card table-card recent-inbound-card">
        <div class="section-head">
          <div class="section-titles">
            <span class="section-title">最新入库记录</span>
            <span class="section-sub">已入库单，按入库时间倒序</span>
          </div>
          <el-button class="view-all-inbound" type="primary" link :icon="ArrowRight" @click="go('/stock/record')">
            查看全部
          </el-button>
        </div>
        <el-table
          :data="recentInbound"
          size="small"
          stripe
          class="dash-table recent-inbound-table"
          empty-text="暂无入库记录"
        >
          <el-table-column label="入库时间" width="92">
            <template #default="{ row }">
              <span :title="fmtTime(row.inboundTime)">{{ fmtShort(row.inboundTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="单号 / 来源" min-width="152">
            <template #default="{ row }">
              <div class="cell-col">
                <span class="mono strong">{{ row.inboundNo }}</span>
                <span class="muted">
                  <el-tag :type="inboundTagType(row.inboundType)" size="small" effect="plain">
                    {{ row.inboundTypeText }}
                  </el-tag>
                  <span class="ml4">{{ row.warehouseName || '—' }}</span>
                </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="商品" min-width="152">
            <template #default="{ row }">
              <div class="cell-col">
                <span class="ellipsis" :title="row.productSummary || ''">{{ row.productSummary || '—' }}</span>
                <span class="muted">共 {{ row.totalQuantity }} 件 · {{ row.itemCount }} 款</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="金额" width="100" align="right">
            <template #default="{ row }">
              <span class="amount">¥{{ money(row.totalAmount) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <div class="card table-card recent-orders-card">
        <div class="section-head">
          <div class="section-titles">
            <span class="section-title">最新销售订单</span>
            <span class="section-sub">按渠道成交时间倒序，含已取消单</span>
          </div>
          <el-button class="view-all-orders" type="primary" link :icon="ArrowRight" @click="go('/order/list')">
            查看全部
          </el-button>
        </div>
        <el-table
          :data="recentOrders"
          size="small"
          stripe
          class="dash-table recent-orders-table"
          empty-text="暂无销售订单"
        >
          <el-table-column label="订单号 / 下单时间" min-width="164">
            <template #default="{ row }">
              <div class="cell-col">
                <span class="mono strong">{{ row.orderNo }}</span>
                <span class="muted" :title="fmtTime(row.orderTime)">{{ fmtShort(row.orderTime) }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="客户 / 渠道" min-width="140">
            <template #default="{ row }">
              <div class="cell-col">
                <span class="ellipsis">{{ row.customerName || '散客' }}</span>
                <span class="muted">{{ row.channelText }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="金额" width="96" align="right">
            <template #default="{ row }">
              <span class="amount">¥{{ money(row.payAmount) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="84" align="center">
            <template #default="{ row }">
              <el-tag :type="orderTagType(row.status)" size="small" effect="light">{{ row.statusText }}</el-tag>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import {
  ArrowRight,
  Box,
  CreditCard,
  DataAnalysis,
  Goods,
  Refresh,
  RefreshLeft,
  TrendCharts,
  Upload,
  User,
  Van,
  Wallet
} from '@element-plus/icons-vue'
import {
  getDashboardOverviewApi,
  type DashboardOps,
  type DashboardOverview,
  type DashboardSummary,
  type InboundTrendPoint,
  type StockDistributionItem
} from '@/api/dashboard'

const router = useRouter()

/* ==================== 状态 ==================== */

const pageRef = ref<HTMLElement>()
const lineChartRef = ref<HTMLElement>()
const pieChartRef = ref<HTMLElement>()

const loading = ref(false)
const loadError = ref('')
const overview = ref<DashboardOverview | null>(null)

/** 趋势天数：7 / 30 / 90（默认 30，与后端默认一致） */
const trendDays = ref<number>(30)
/** 库存分布维度：brand 品牌 / warehouse 仓库 */
const pieDimension = ref<'brand' | 'warehouse'>('brand')

/** 首次加载前用 0 占位，避免模板到处写可选链 */
const EMPTY_SUMMARY: DashboardSummary = {
  stockQuantity: 0,
  stockSkuCount: 0,
  stockCost: 0,
  todayInboundQuantity: 0,
  todayInboundCount: 0,
  pendingShipCount: 0,
  pendingShipAmount: 0,
  monthSalesCount: 0,
  monthSalesQuantity: 0,
  monthSalesAmount: 0
}
const EMPTY_OPS: DashboardOps = {
  pendingInboundCount: 0,
  pendingRecycleCount: 0,
  activePrepaidCount: 0,
  prepaidBalance: 0,
  customerCount: 0,
  productCount: 0
}

const summary = computed<DashboardSummary>(() => overview.value?.summary ?? EMPTY_SUMMARY)
const ops = computed<DashboardOps>(() => overview.value?.ops ?? EMPTY_OPS)
const recentInbound = computed(() => overview.value?.recentInbound ?? [])
const recentOrders = computed(() => overview.value?.recentOrders ?? [])

/* ==================== 趋势 / 分布派生数据 ==================== */

const trendPoints = computed<InboundTrendPoint[]>(() => overview.value?.inboundTrend ?? [])
const hasTrendData = computed(() =>
  trendPoints.value.some((p) => (p.inboundQuantity ?? 0) > 0 || (p.outboundQuantity ?? 0) > 0)
)
const trendInboundTotal = computed(() =>
  trendPoints.value.reduce((sum, p) => sum + (p.inboundQuantity ?? 0), 0)
)
const trendOutboundTotal = computed(() =>
  trendPoints.value.reduce((sum, p) => sum + (p.outboundQuantity ?? 0), 0)
)

const pieItems = computed<StockDistributionItem[]>(() => {
  if (!overview.value) return []
  return pieDimension.value === 'brand' ? overview.value.stockByBrand : overview.value.stockByWarehouse
})
const hasPieData = computed(() => pieItems.value.some((i) => (i.quantity ?? 0) > 0))
const stockTotalQuantity = computed(() => pieItems.value.reduce((sum, i) => sum + (i.quantity ?? 0), 0))
const stockTotalCost = computed(() => pieItems.value.reduce((sum, i) => sum + (Number(i.cost) || 0), 0))

/* ==================== 格式化 ==================== */

function formatInt(value?: number | null): string {
  return Number(value ?? 0).toLocaleString('zh-CN')
}

function money(value?: number | null): string {
  const n = typeof value === 'number' ? value : Number(value) || 0
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/** yyyy-MM-dd HH:mm */
function fmtTime(value?: string | null): string {
  return value ? value.replace('T', ' ').slice(0, 16) : '—'
}

/** MM-DD HH:mm（卡片 / 表格里省空间） */
function fmtShort(value?: string | null): string {
  return value ? value.replace('T', ' ').slice(5, 16) : '—'
}

function inboundTagType(type: string): 'primary' | 'warning' | 'info' {
  if (type === 'P') return 'primary'
  if (type === 'R') return 'warning'
  return 'info'
}

function orderTagType(status: string): 'warning' | 'primary' | 'success' | 'info' {
  if (status === 'P') return 'warning'
  if (status === 'S') return 'primary'
  if (status === 'D') return 'success'
  return 'info'
}

function go(path: string) {
  router.push(path)
}

/* ==================== 数据加载 ==================== */

async function loadOverview() {
  loading.value = true
  loadError.value = ''
  try {
    const data = await getDashboardOverviewApi(trendDays.value)
    overview.value = data
    // 等 v-show 生效、容器有宽高后再初始化 / 重绘图表
    await nextTick()
    renderLineChart()
    renderPieChart()
  } catch (e) {
    const msg = e instanceof Error ? e.message : '数据加载失败'
    loadError.value = '数据概览加载失败，请稍后重试'
    // 已有旧数据时保留旧数据，只弹一次提示；首次加载失败走页面错误态
    if (overview.value) ElMessage.warning(msg || '刷新失败，当前显示的是上次数据')
  } finally {
    loading.value = false
  }
}

async function handleDaysChange() {
  await loadOverview()
}

/* ==================== 图表 ==================== */

let lineChart: echarts.ECharts | null = null
let pieChart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

const PIE_COLORS = ['#409eff', '#67c23a', '#e6a23c', '#f56c6c', '#9c27b0', '#13c2c2', '#d48806', '#eb2f96']

function buildLineOption(list: InboundTrendPoint[]) {
  const labels = list.map((p) => p.label)
  const inbound = list.map((p) => p.inboundQuantity ?? 0)
  const outbound = list.map((p) => p.outboundQuantity ?? 0)
  return {
    color: ['#409eff', '#67c23a'],
    tooltip: {
      trigger: 'axis',
      backgroundColor: '#fff',
      borderColor: '#ebeef5',
      textStyle: { color: '#303133', fontSize: 12 },
      formatter: (params: any[]) => {
        const first = params?.[0]
        const point = list[first?.dataIndex ?? 0]
        if (!point) return ''
        const lines = (params || [])
          .map((item: any) => `${item.marker}${item.seriesName}：<b>${item.value ?? 0}</b> 件`)
          .join('<br/>')
        return `${point.date}<br/>${lines}`
      }
    },
    legend: {
      data: ['入库件数', '出库件数'],
      top: 0,
      right: 0,
      itemWidth: 14,
      itemHeight: 8,
      itemGap: 16,
      textStyle: { color: '#606266', fontSize: 12 }
    },
    grid: { left: 8, right: 14, top: 38, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: labels,
      axisLine: { lineStyle: { color: '#e4e7ed' } },
      axisTick: { show: false },
      axisLabel: {
        color: '#909399',
        fontSize: 11,
        interval: labels.length <= 10 ? 0 : 'auto'
      }
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitLine: { lineStyle: { color: '#f0f2f5' } },
      axisLabel: { color: '#909399', fontSize: 11 }
    },
    series: [
      {
        name: '入库件数',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        showSymbol: labels.length <= 31,
        data: inbound,
        itemStyle: { color: '#409eff' },
        lineStyle: { width: 2 },
        areaStyle: { color: 'rgba(64, 158, 255, 0.10)' }
      },
      {
        name: '出库件数',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        showSymbol: labels.length <= 31,
        data: outbound,
        itemStyle: { color: '#67c23a' },
        lineStyle: { width: 2 },
        areaStyle: { color: 'rgba(103, 194, 58, 0.10)' }
      }
    ]
  }
}

function renderLineChart() {
  if (!hasTrendData.value || !lineChartRef.value) return
  if (!lineChart) {
    lineChart = echarts.init(lineChartRef.value)
  }
  lineChart.setOption(buildLineOption(trendPoints.value), true)
  lineChart.resize()
}

function buildPieOption(items: StockDistributionItem[]) {
  const total = items.reduce((sum, i) => sum + (i.quantity ?? 0), 0)
  return {
    color: PIE_COLORS,
    tooltip: {
      trigger: 'item',
      backgroundColor: '#fff',
      borderColor: '#ebeef5',
      textStyle: { color: '#303133', fontSize: 12 },
      formatter: (p: any) => {
        const item = items[p.dataIndex]
        return `${p.marker}${p.name}<br/>在库 <b>${p.value}</b> 件（${p.percent}%）<br/>成本 ¥${money(item?.cost ?? 0)}`
      }
    },
    title: {
      text: String(total),
      subtext: '在库件数',
      left: 'center',
      top: '34%',
      textAlign: 'center',
      itemGap: 4,
      textStyle: { fontSize: 24, fontWeight: 700, color: '#303133', lineHeight: 30 },
      subtextStyle: { fontSize: 11, color: '#909399' }
    },
    legend: {
      type: 'scroll',
      bottom: 0,
      left: 'center',
      icon: 'circle',
      itemWidth: 8,
      itemHeight: 8,
      itemGap: 14,
      pageIconSize: 10,
      textStyle: { color: '#606266', fontSize: 12 },
      formatter: (name: string) => {
        const item = items.find((i) => i.name === name)
        return item ? `${name}  ${item.quantity} 件` : name
      }
    },
    series: [
      {
        name: '库存分布',
        type: 'pie',
        radius: ['48%', '70%'],
        center: ['50%', '45%'],
        avoidLabelOverlap: true,
        minAngle: 4,
        itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 2 },
        label: { show: false },
        labelLine: { show: false },
        emphasis: { scale: true, scaleSize: 5 },
        data: items.map((i) => ({ name: i.name, value: i.quantity ?? 0 }))
      }
    ]
  }
}

function renderPieChart() {
  if (!hasPieData.value || !pieChartRef.value) return
  if (!pieChart) {
    pieChart = echarts.init(pieChartRef.value)
  }
  pieChart.setOption(buildPieOption(pieItems.value), true)
  pieChart.resize()
}

function handleResize() {
  // 容器被 v-show 隐藏时宽高为 0，此时不要 resize，等重新显示后由 ResizeObserver 再触发
  if (lineChart && lineChartRef.value && lineChartRef.value.offsetWidth > 0) lineChart.resize()
  if (pieChart && pieChartRef.value && pieChartRef.value.offsetWidth > 0) pieChart.resize()
}

/* ==================== 生命周期 ==================== */

onMounted(async () => {
  window.addEventListener('resize', handleResize)
  if (typeof ResizeObserver !== 'undefined' && pageRef.value) {
    resizeObserver = new ResizeObserver(() => handleResize())
    resizeObserver.observe(pageRef.value)
  }
  await loadOverview()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  resizeObserver?.disconnect()
  resizeObserver = null
  lineChart?.dispose()
  pieChart?.dispose()
  lineChart = null
  pieChart = null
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

.card + .card,
.card + .chart-grid,
.chart-grid + .table-grid {
  margin-top: 16px;
}

/* ---------- 头部 ---------- */
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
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
  align-items: center;
  gap: 12px;
}

.dash-updated {
  font-size: 12px;
  color: #909399;
}

.page-desc {
  margin: 8px 0 18px;
  font-size: 13px;
  color: #909399;
  line-height: 1.6;
}

.dash-error {
  padding: 12px 0 4px;
}

/* ---------- 核心指标 ---------- */
.kpi-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.kpi {
  border-radius: 8px;
  padding: 14px 16px;
  border: 1px solid #f0f2f5;
  background: #fafcff;
}

.dash-kpi {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  min-width: 0;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.dash-kpi:hover {
  border-color: #d9ecff;
  box-shadow: 0 4px 14px rgba(64, 158, 255, 0.08);
}

.kpi-main {
  min-width: 0;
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
  line-height: 1.15;
  white-space: nowrap;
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
.kpi-value.tone-purple {
  color: #722ed1;
  font-size: 22px;
}

.kpi-unit {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  margin-left: 3px;
}

.kpi-sub {
  font-size: 11px;
  color: #a8abb2;
  line-height: 1.5;
}

.kpi-icon {
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.icon-blue {
  background: #ecf5ff;
  color: #409eff;
}
.icon-green {
  background: #f0f9eb;
  color: #67c23a;
}
.icon-orange {
  background: #fdf6ec;
  color: #e6a23c;
}
.icon-purple {
  background: #f9f0ff;
  color: #722ed1;
}
.icon-cyan {
  background: #e6fffb;
  color: #13c2c2;
}
.icon-amber {
  background: #fffbe6;
  color: #d48806;
}

/* ---------- 区块标题 ---------- */
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.section-titles {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.section-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.section-sub {
  font-size: 12px;
  color: #909399;
}

/* ---------- 运营速览 ---------- */
.ops-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
}

.ops-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px;
  border-radius: 8px;
  border: 1px solid #f0f2f5;
  background: #fafcff;
  cursor: pointer;
  min-width: 0;
  transition: border-color 0.2s, box-shadow 0.2s, transform 0.2s;
}

.ops-item:hover,
.ops-item:focus-visible {
  border-color: #d9ecff;
  box-shadow: 0 4px 14px rgba(64, 158, 255, 0.1);
  transform: translateY(-1px);
  outline: none;
}

.ops-icon {
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
}

.ops-main {
  min-width: 0;
}

.ops-label {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.ops-value {
  font-size: 20px;
  font-weight: 700;
  color: #303133;
  line-height: 1.25;
  margin: 2px 0;
  white-space: nowrap;
}

.ops-value.ops-money {
  font-size: 17px;
}

.ops-unit {
  font-size: 11px;
  font-weight: 400;
  color: #909399;
  margin-left: 2px;
}

.ops-sub {
  font-size: 11px;
  color: #a8abb2;
  line-height: 1.4;
  white-space: normal;
  word-break: keep-all;
}

/* ---------- 图表 ---------- */
.chart-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.85fr) minmax(0, 1fr);
  gap: 16px;
}

.chart-card {
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.chart-body {
  position: relative;
  min-height: 320px;
  flex: 1;
}

.chart-canvas {
  width: 100%;
  height: 320px;
}

.chart-empty {
  height: 320px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 0;
}

.chart-foot {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #ebeef5;
  font-size: 12px;
  color: #909399;
  text-align: right;
}

.chart-foot b {
  color: #303133;
  font-weight: 600;
}

.chart-foot .foot-in {
  color: #409eff;
}

.chart-foot .foot-out {
  color: #67c23a;
}

/* ---------- 底部表格 ---------- */
.table-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.table-card {
  min-width: 0;
}

.dash-table {
  width: 100%;
}

.cell-col {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  line-height: 1.45;
}

.mono {
  font-family: 'SF Mono', Menlo, Consolas, monospace;
  font-size: 12px;
}

.strong {
  font-weight: 600;
  color: #303133;
}

.muted {
  font-size: 11px;
  color: #909399;
  display: inline-flex;
  align-items: center;
}

.ml4 {
  margin-left: 4px;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #303133;
}

.amount {
  font-weight: 600;
  color: #303133;
}

/* ---------- 响应式 ---------- */
@media (max-width: 1300px) {
  .ops-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

/* 两张底部表格列较多，1320 以下改为上下堆叠，避免出现横向滚动条 */
@media (max-width: 1320px) {
  .table-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 1180px) {
  .kpi-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .chart-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 640px) {
  .ops-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .kpi-row {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
