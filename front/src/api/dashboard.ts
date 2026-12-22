import request from './request'

/* ---------------- 数据概览（首页 → 数据概览 /dashboard） ---------------- */

/** 顶部 4 张核心指标卡（口径见后端 DashboardSummaryVO） */
export interface DashboardSummary {
  /** 在库件数（stock.quantity 合计） */
  stockQuantity: number
  /** 在库 SKU 款数（有货的去重商品数） */
  stockSkuCount: number
  /** 库存成本总额（元） */
  stockCost: number
  /** 今日已入库件数 */
  todayInboundQuantity: number
  /** 今日已入库单数 */
  todayInboundCount: number
  /** 待发货订单数（sales_order.status = P） */
  pendingShipCount: number
  /** 待发货订单实付金额合计（元） */
  pendingShipAmount: number
  /** 本月订单数（已排除取消单） */
  monthSalesCount: number
  /** 本月销售件数（已排除取消单） */
  monthSalesQuantity: number
  /** 本月销售额（实付金额，已排除取消单，元） */
  monthSalesAmount: number
}

/** 运营速览（跨模块待办 / 存量，点卡片直达对应模块） */
export interface DashboardOps {
  /** 待入库单数（入库方向、待入库草稿） */
  pendingInboundCount: number
  /** 待处理回收单数（待收货 + 待验货） */
  pendingRecycleCount: number
  /** 有效储值卡张数（未作废、未退卡、未过期） */
  activePrepaidCount: number
  /** 有效储值卡余额合计（元，含赠送） */
  prepaidBalance: number
  /** 维护中大客户数（status = 1） */
  customerCount: number
  /** 启用手办商品数（status = 1） */
  productCount: number
}

/** 出入库趋势的一天（已完成单，不含转储调拨；无业务的天后端补 0） */
export interface InboundTrendPoint {
  /** yyyy-MM-dd */
  date: string
  /** MM-dd */
  label: string
  inboundQuantity: number
  outboundQuantity: number
  inboundCount: number
  outboundCount: number
}

/** 库存分布的一项（按品牌或按仓库聚合） */
export interface StockDistributionItem {
  name: string
  quantity: number
  cost: number
  skuCount: number
}

/** 最新入库记录 */
export interface RecentInbound {
  id: number
  inboundNo: string
  inboundType: string
  inboundTypeText: string
  warehouseName?: string | null
  totalQuantity: number
  totalAmount: number
  itemCount: number
  productSummary?: string | null
  inboundTime?: string | null
  operator?: string | null
}

/** 最新销售订单 */
export interface RecentOrder {
  id: number
  orderNo: string
  channel: string
  channelText: string
  customerName?: string | null
  totalQuantity: number
  payAmount: number
  status: string
  statusText: string
  orderTime?: string | null
}

/** 数据概览总览（GET /api/dashboard/overview 出参） */
export interface DashboardOverview {
  /** 本次返回的趋势天数 */
  days: number
  /** 数据生成时间（服务器当前时间） */
  updatedAt: string
  summary: DashboardSummary
  ops: DashboardOps
  inboundTrend: InboundTrendPoint[]
  stockByBrand: StockDistributionItem[]
  stockByWarehouse: StockDistributionItem[]
  recentInbound: RecentInbound[]
  recentOrders: RecentOrder[]
}

/**
 * 数据概览总览。
 * 仅管理员、总经理、销售主管可查看（其他角色 403）。
 * @param days 出入库趋势天数（含今天），默认 30，可选 7 / 30 / 90
 */
export const getDashboardOverviewApi = (days?: number) =>
  request<DashboardOverview>({ url: '/dashboard/overview', method: 'get', params: { days } })
