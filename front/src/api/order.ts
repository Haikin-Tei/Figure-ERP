import request from './request'
import type { PageResult } from './logistics'

/* ---------------- 销售订单（订单管理 → 所有订单） ---------------- */

export interface SalesOrderItem {
  id?: number
  /** 手办商品 ID，可能为空（渠道独有款未建档） */
  productId?: number | null
  /** 商品名称快照 */
  productName: string
  /** SKU / 货号快照 */
  productCode?: string | null
  /** 成交单价（元） */
  unitPrice: number
  /** 下单时商品建议零售价快照（元）；未关联商品或商品未设零售价为空 */
  retailPrice?: number | null
  /** 是否低于建议零售价 */
  belowRetail?: boolean
  quantity: number
  /** 小计（元），后端算 */
  amount?: number
  remark?: string | null
}

export interface SalesOrder {
  id: number
  /** 订单号 */
  orderNo: string
  /** 渠道编码：PDD / DOUYIN / MINIAPP / TAOBAO / JD / XHS / WECHAT / OFFLINE / OTHER */
  channel: string
  /** 渠道中文名 */
  channelText: string
  /** W 待审批 / P 待发货 / S 已发货 / D 已完成 / R 已驳回 / X 已取消 */
  status: string
  statusText: string
  customerName?: string | null
  /** 客户电话，仅详情接口返回明文；列表接口不下发 */
  customerPhone?: string | null
  /** 客户电话掩码（如 138****8001），列表/详情都返回 */
  customerPhoneMasked?: string | null
  /** 关联的大客户 id，为空表示散客下单 */
  customerId?: number | null
  /** 发货仓库 id（warehouse.id，即发货地址），老订单可为空 */
  warehouseId?: number | null
  /** 发货仓库名称，如「上海库」 */
  warehouseName?: string | null
  /** 发货仓库地址 */
  warehouseAddress?: string | null
  /** 收货地址：省 */
  province?: string | null
  /** 收货地址：市（直辖市为「市辖区」，后端拼接时会跳过） */
  city?: string | null
  /** 收货地址：区 / 县 */
  district?: string | null
  /** 收货地址：街道 / 路名 + 门牌号 */
  addressDetail?: string | null
  /** 完整收货地址：后端按 省 + 市 + 区 + 门牌号 拼好的结果 */
  receiverAddress?: string | null
  /** 下单时间（ISO 字符串） */
  orderTime: string
  totalQuantity?: number
  itemAmount?: number
  freightAmount?: number
  discountAmount?: number
  payAmount?: number
  shipTime?: string | null
  finishTime?: string | null
  /** 审批人 ID / 姓名 / 时间 / 意见（低价待审批单通过或驳回时写入） */
  approveUserId?: number | null
  approveUserName?: string | null
  approveTime?: string | null
  approveRemark?: string | null
  operator?: string | null
  remark?: string | null
  /** 明细行数 */
  itemCount?: number
  /** 商品摘要，如「初音未来 等 2 款」 */
  productSummary?: string
  createTime?: string
  updateTime?: string
  /** 仅详情接口返回 */
  items?: SalesOrderItem[]
  canEdit?: boolean
  canCancel?: boolean
  canDelete?: boolean
  nextStatus?: string | null
  nextStatusText?: string | null
  /** 是否含低于建议零售价的明细 */
  belowRetail?: boolean
  /** 当前用户能否审批（待审批 + 主管级及以上） */
  canApprove?: boolean
}

export interface SalesOrderQueryParams {
  page?: number
  size?: number
  /** 订单号 / 客户名 / 客户电话 / 商品名 */
  keyword?: string
  channel?: string
  status?: string
  /** 下单日期起，yyyy-MM-dd */
  startDate?: string
  /** 下单日期止，yyyy-MM-dd */
  endDate?: string
  /** 只看某个大客户的订单 */
  customerId?: number
}

export interface SalesOrderItemParams {
  productId?: number | null
  productName: string
  productCode?: string
  unitPrice: number
  quantity: number
  remark?: string
}

export interface SalesOrderSaveParams {
  /** 留空自动生成 SO + yyyyMMdd + 4 位 */
  orderNo?: string
  channel: string
  customerName?: string
  customerPhone?: string
  /** 从大客户目录选中的客户；散客不传 */
  customerId?: number | null
  /** 发货仓库 id（warehouse.id，即发货地址）；不传则新增默认上海库、编辑保持原值 */
  warehouseId?: number
  /** 收货地址：省 / 市 / 区（省市区联动选出来的三段） */
  province?: string
  city?: string
  district?: string
  /** 收货地址：街道 / 路名 + 门牌号 */
  addressDetail?: string
  /** 完整地址，可不传：后端会按三段 + 门牌号重新拼 */
  receiverAddress?: string
  /** 下单时间，yyyy-MM-dd HH:mm:ss */
  orderTime: string
  freightAmount?: number
  discountAmount?: number
  remark?: string
  items: SalesOrderItemParams[]
}

export interface SalesOrderSummary {
  total: number
  pending: number
  /** 待审批单数（低于建议零售价） */
  pendingApproval: number
  monthOrders: number
  monthAmount: number
}

export interface SalesOrderDicts {
  /** 渠道编码 → 中文名 */
  channels: Record<string, string>
  /** 状态编码 → 中文名 */
  statuses: Record<string, string>
}

/* ---------------- 大客户购买记录（大客户页面「查看购买记录」抽屉） ---------------- */

export interface PurchaseLine {
  productName: string
  productCode?: string | null
  quantity: number
  unitPrice: number
  amount?: number
}

export interface PurchaseOrder {
  id: number
  orderNo: string
  channel: string
  channelText: string
  status: string
  statusText: string
  orderTime: string
  payAmount?: number
  totalQuantity?: number
  lines: PurchaseLine[]
}

export interface CustomerPurchaseHistory {
  customerId: number
  customerName: string
  /** 有效成交笔数（不含已取消） */
  orderCount: number
  /** 累计实付金额，不含已取消 */
  totalAmount: number
  firstOrderTime?: string | null
  lastOrderTime?: string | null
  /** 含已取消订单，前端按状态标注 */
  orders: PurchaseOrder[]
}

/** 某个大客户的购买记录：汇总 + 订单 + 每单明细，一次返回 */
export const getCustomerPurchaseHistoryApi = (customerId: number) =>
  request<CustomerPurchaseHistory>({ url: `/orders/purchase-history/${customerId}`, method: 'get' })

export const pageSalesOrdersApi = (params: SalesOrderQueryParams) =>
  request<PageResult<SalesOrder>>({ url: '/orders/page', method: 'get', params })

export const getSalesOrderSummaryApi = () =>
  request<SalesOrderSummary>({ url: '/orders/summary', method: 'get' })

export const getSalesOrderDictsApi = () =>
  request<SalesOrderDicts>({ url: '/orders/dicts', method: 'get' })

export const getSalesOrderApi = (id: number) =>
  request<SalesOrder>({ url: `/orders/${id}`, method: 'get' })

export const createSalesOrderApi = (data: SalesOrderSaveParams) =>
  request<number>({ url: '/orders', method: 'post', data })

export const updateSalesOrderApi = (id: number, data: SalesOrderSaveParams) =>
  request<void>({ url: `/orders/${id}`, method: 'put', data })

/** 状态流转：S 发货 / D 完成 / X 取消（待审批只能取消，通过 / 驳请走审批接口） */
export const changeSalesOrderStatusApi = (id: number, status: string, remark?: string) =>
  request<void>({ url: `/orders/${id}/status`, method: 'put', data: { status, remark } })

/** 低价单审批：approved=true 通过（转待发货）/ false 驳回（转已驳回，remark 必填） */
export const approveSalesOrderApi = (id: number, approved: boolean, remark?: string) =>
  request<void>({ url: `/orders/${id}/approval`, method: 'put', data: { approved, remark } })

export const deleteSalesOrderApi = (id: number) =>
  request<void>({ url: `/orders/${id}`, method: 'delete' })
