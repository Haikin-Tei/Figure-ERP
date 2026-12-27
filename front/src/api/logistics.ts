import request from './request'

/** 分页返回结构，与后端 PageResult 对应 */
export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
  pages: number
}

/* ---------------- 字典 ---------------- */

export interface SupplierDict {
  code: string
  label: string
  baseFirstPrice: number
  baseAdditionalPrice: number
}

export interface ProvinceDict {
  name: string
  zone: string
  zoneLabel: string
  cities: string[]
  municipality: boolean
}

export interface OriginDict {
  province: string
  city: string
  district?: string
  label: string
}

export interface ZoneDict {
  code: string
  label: string
  firstOffset: number
  additionalOffset: number
  daysOffset: number
}

export interface LogisticsDict {
  suppliers: SupplierDict[]
  provinces: ProvinceDict[]
  origins: OriginDict[]
  zones: ZoneDict[]
}

/** 物流字典：供应商、省份（含城市与区域）、已配置出发地 */
export const getLogisticsDictApi = () =>
  request<LogisticsDict>({ url: '/logistics/dicts', method: 'get' })

/* ---------------- 价格（只读） ---------------- */

export interface LogisticsPrice {
  id: number
  supplierCode: string
  supplierName: string
  originProvince: string
  originCity: string
  originDistrict?: string
  originLabel: string
  destProvince: string
  destCity?: string | null
  destLabel: string
  zoneLabel: string
  firstWeight: number
  firstPrice: number
  additionalWeight: number
  additionalPrice: number
  priceLabel: string
  estimatedDays?: number
  status: number
  /** 不为空说明这条价格的改动还在等审批，此时 status 会被临时置为停用 */
  pendingChangeNo?: string | null
  pendingChangeId?: number | null
  remark?: string
  createTime?: string
  updateTime?: string
}

export interface LogisticsPriceQueryParams {
  page?: number
  size?: number
  supplierCode?: string
  originProvince?: string
  originCity?: string
  destProvince?: string
  destCity?: string
  keyword?: string
  status?: number
}

export const pagePricesApi = (params: LogisticsPriceQueryParams) =>
  request<PageResult<LogisticsPrice>>({ url: '/logistics/prices', method: 'get', params })

export const getPriceApi = (id: number) =>
  request<LogisticsPrice>({ url: `/logistics/prices/${id}`, method: 'get' })

/* ---------------- 价格变更（审批流） ---------------- */

/** 变更类型：S 单条新增 / U 单条修改 / D 单条删除 / T 启停 / B 批量设置全国价 */
export type PriceChangeTypeCode = 'S' | 'U' | 'D' | 'T' | 'B'

/** 明细动作 */
export type PriceChangeActionCode = 'CREATE' | 'UPDATE' | 'DELETE' | 'STATUS'

/** 单据状态：P 待审批 / A 已通过 / R 已驳回 / C 已撤销 */
export type PriceChangeStatusCode = 'P' | 'A' | 'R' | 'C'

export interface PriceChangeItemParams {
  action: PriceChangeActionCode
  priceId?: number
  supplierCode: string
  originProvince: string
  originCity: string
  originDistrict?: string
  destProvince: string
  destCity?: string
  firstWeight?: number
  firstPrice?: number
  additionalWeight?: number
  additionalPrice?: number
  estimatedDays?: number
  status?: number
  remark?: string
}

export interface PriceChangeSubmitParams {
  changeType: PriceChangeTypeCode
  reason?: string
  items: PriceChangeItemParams[]
}

export interface PriceChangeItem {
  id: number
  priceId?: number | null
  action: PriceChangeActionCode
  actionText: string
  sceneText: string
  supplierCode: string
  supplierName: string
  originLabel: string
  destProvince: string
  destCity?: string | null
  destLabel: string
  zoneLabel?: string | null
  firstWeight?: number
  firstPrice?: number
  additionalWeight?: number
  additionalPrice?: number
  estimatedDays?: number
  status?: number
  statusText?: string | null
  priceLabel?: string | null
  remark?: string | null
  beforeFirstWeight?: number
  beforeFirstPrice?: number
  beforeAdditionalWeight?: number
  beforeAdditionalPrice?: number
  beforeEstimatedDays?: number
  beforeStatus?: number
  beforeStatusText?: string | null
  beforePriceLabel?: string | null
  beforeRemark?: string | null
  changes: string[]
}

export interface PriceChange {
  id: number
  changeNo: string
  changeType: PriceChangeTypeCode
  changeTypeText: string
  title: string
  supplierCode?: string
  supplierName?: string
  originLabel?: string
  itemCount: number
  reason?: string | null
  status: PriceChangeStatusCode
  statusText: string
  requiredLevel: number
  requiredLevelText: string
  applyUserId: number
  applyUserName?: string
  applyRole?: string
  applyRoleLabel?: string
  applyTime?: string
  approveUserId?: number | null
  approveUserName?: string | null
  approveTime?: string | null
  approveRemark?: string | null
  canApprove: boolean
  canCancel: boolean
  items?: PriceChangeItem[]
  createTime?: string
  updateTime?: string
}

export interface PriceChangeQueryParams {
  page?: number
  size?: number
  keyword?: string
  status?: PriceChangeStatusCode | ''
  changeType?: PriceChangeTypeCode | ''
  supplierCode?: string
  onlyMine?: boolean
  onlyPendingForMe?: boolean
  sortBy?: 'createDesc' | 'applyAsc'
}

export interface PriceChangeSummary {
  total: number
  pendingTotal: number
  pendingForMe: number
  approvedThisMonth: number
  rejectedThisMonth: number
}

export const pagePriceChangesApi = (params: PriceChangeQueryParams) =>
  request<PageResult<PriceChange>>({ url: '/logistics/price-changes/page', method: 'get', params })

export const getPriceChangeSummaryApi = () =>
  request<PriceChangeSummary>({ url: '/logistics/price-changes/summary', method: 'get' })

export const getPriceChangeApi = (id: number) =>
  request<PriceChange>({ url: `/logistics/price-changes/${id}`, method: 'get' })

/** 提交变更：提交后涉及的旧价立即停用，审批通过才写入新价 */
export const submitPriceChangeApi = (data: PriceChangeSubmitParams) =>
  request<number>({ url: '/logistics/price-changes', method: 'post', data })

export const approvePriceChangeApi = (id: number, result: 'A' | 'R', remark?: string) =>
  request<void>({ url: `/logistics/price-changes/${id}/approve`, method: 'put', data: { result, remark } })

export const cancelPriceChangeApi = (id: number) =>
  request<void>({ url: `/logistics/price-changes/${id}/cancel`, method: 'put' })

/* ---------------- 报价 ---------------- */

export interface QuoteItem {
  supplierCode: string
  supplierName: string
  totalPrice: number
  firstWeight: number
  firstPrice: number
  additionalWeight: number
  additionalPrice: number
  additionalUnits: number
  formula: string
  estimatedDays?: number
  cheapest: boolean
  fastest: boolean
  remark?: string
}

export interface QuoteResult {
  originLabel: string
  destLabel: string
  zoneLabel: string
  weight: number
  items: QuoteItem[]
  count: number
  lowestPrice?: number
  lowestSupplier?: string
  fastestDays?: number
  advice?: string
}

export interface QuoteParams {
  originProvince?: string
  originCity?: string
  originDistrict?: string
  destProvince: string
  destCity?: string
  weight: number
}

/** 运费报价：给定路线与重量，返回各供应商对比 */
export const quoteApi = (params: QuoteParams) =>
  request<QuoteResult>({ url: '/logistics/quote', method: 'get', params })

/* ---------------- 物流单（发货运输单） ---------------- */

/** 物流单状态：C 已创建 / T 运输中 / A 已到达 / X 已取消 */
export type LogisticsOrderStatusCode = 'C' | 'T' | 'A' | 'X'

export interface LogisticsOrderItem {
  id?: number
  productId: number
  productName?: string
  productCode?: string | null
  quantity: number
  /** 单件带盒重量（g），由后端按商品档案回填 */
  unitWeight?: number
  /** 该行重量合计（g） */
  totalWeight?: number
  weightLabel?: string
  remark?: string | null
}

export interface LogisticsOrder {
  id: number
  orderNo: string
  supplierCode?: string | null
  supplierName: string
  waybillNo?: string | null
  /** 来源类型：S 销售订单 / T 转储（预留）/ 空为手工或历史单 */
  sourceType?: string | null
  /** 来源类型文案：销售订单 / 转储单 / 手工单 */
  sourceTypeText?: string | null
  sourceId?: number | null
  sourceNo?: string | null
  status: LogisticsOrderStatusCode
  statusText: string
  originProvince: string
  originCity: string
  originDistrict?: string | null
  originLabel: string
  destProvince: string
  destCity?: string | null
  destDistrict?: string | null
  destAddress?: string | null
  destLabel: string
  receiverName?: string | null
  receiverPhone?: string | null
  totalQuantity: number
  totalWeight: number
  weightLabel: string
  freightAmount?: number | null
  shipTime?: string | null
  arriveTime?: string | null
  operator?: string | null
  remark?: string | null
  itemCount?: number
  productSummary?: string
  createTime?: string
  updateTime?: string
  /** 仅详情接口返回 */
  items?: LogisticsOrderItem[]
  canEdit?: boolean
  canCancel?: boolean
  canDelete?: boolean
  nextStatus?: LogisticsOrderStatusCode | null
  nextStatusText?: string | null
}

export interface LogisticsOrderQueryParams {
  page?: number
  size?: number
  /** 单号 / 运单号 / 收件人 / 电话 / 商品名 */
  keyword?: string
  status?: LogisticsOrderStatusCode | ''
  supplierCode?: string
  /** 创建日期起，yyyy-MM-dd */
  startDate?: string
  /** 创建日期止，yyyy-MM-dd */
  endDate?: string
}

export interface LogisticsOrderItemParams {
  productId: number
  quantity: number
  remark?: string
}

export interface LogisticsOrderSaveParams {
  /** 留空自动生成 LO + yyyyMMdd + 4 位 */
  orderNo?: string
  supplierCode?: string
  waybillNo?: string
  originProvince?: string
  originCity?: string
  originDistrict?: string
  destProvince: string
  destCity?: string
  destDistrict?: string
  destAddress?: string
  receiverName?: string
  receiverPhone?: string
  freightAmount?: number | null
  operator?: string
  remark?: string
  items: LogisticsOrderItemParams[]
}

export interface LogisticsOrderSummary {
  total: number
  created: number
  inTransit: number
  arrived: number
  cancelled: number
  monthCreated: number
  monthArrived: number
}

export interface LogisticsOrderDict {
  suppliers: Array<{ code: string; label: string }>
  statuses: Array<{ value: LogisticsOrderStatusCode; label: string }>
  provinces: Array<{ name: string; cities: string[]; municipality: boolean }>
  origins: Array<{ province: string; city: string; district?: string; label: string }>
}

export const pageLogisticsOrdersApi = (params: LogisticsOrderQueryParams) =>
  request<PageResult<LogisticsOrder>>({ url: '/logistics/orders/page', method: 'get', params })

export const getLogisticsOrderSummaryApi = () =>
  request<LogisticsOrderSummary>({ url: '/logistics/orders/summary', method: 'get' })

export const getLogisticsOrderDictApi = () =>
  request<LogisticsOrderDict>({ url: '/logistics/orders/dicts', method: 'get' })

export const getLogisticsOrderApi = (id: number) =>
  request<LogisticsOrder>({ url: `/logistics/orders/${id}`, method: 'get' })

export const createLogisticsOrderApi = (data: LogisticsOrderSaveParams) =>
  request<number>({ url: '/logistics/orders', method: 'post', data })

export const updateLogisticsOrderApi = (id: number, data: LogisticsOrderSaveParams) =>
  request<void>({ url: `/logistics/orders/${id}`, method: 'put', data })

/** 状态流转：T 发货 / A 到达 / X 取消 */
export const changeLogisticsOrderStatusApi = (
  id: number,
  status: LogisticsOrderStatusCode,
  remark?: string
) =>
  request<void>({
    url: `/logistics/orders/${id}/status`,
    method: 'put',
    data: { status, remark }
  })

export const deleteLogisticsOrderApi = (id: number) =>
  request<void>({ url: `/logistics/orders/${id}`, method: 'delete' })

/* ---------------- 物流任务混合列表（物流单列表改版） ---------------- */

/** 混合任务统一状态：销售待发货 / 回收待接收 / 回收已接收 / 物流单 C·T·A·X */
export type LogisticsTaskStatusCode =
  | 'PENDING_SHIP'
  | 'PENDING_RECEIVE'
  | 'RECEIVED'
  | 'C'
  | 'T'
  | 'A'
  | 'X'

/** 来源类型：S 销售订单 / R 回收退货 / M 手工单 */
export type LogisticsTaskSourceType = 'S' | 'R' | 'M'

export interface LogisticsTask {
  key: string
  kind: 'SALE' | 'LOGISTICS' | 'RETURN'
  sourceType: LogisticsTaskSourceType
  sourceTypeText: string
  sourceId?: number | null
  sourceNo?: string | null
  logisticsId?: number | null
  orderNo: string
  status: LogisticsTaskStatusCode
  statusText: string
  supplierCode?: string | null
  supplierName?: string | null
  waybillNo?: string | null
  expressCompany?: string | null
  trackingNo?: string | null
  originProvince?: string | null
  originCity?: string | null
  originDistrict?: string | null
  originLabel: string
  originWarehouseName?: string | null
  originWarehouseAddress?: string | null
  destProvince?: string | null
  destCity?: string | null
  destDistrict?: string | null
  destAddress?: string | null
  destLabel: string
  receiverName?: string | null
  receiverPhone?: string | null
  receiverPhoneMasked?: string | null
  totalQuantity?: number
  totalWeight?: number
  weightLabel?: string
  freightAmount?: number | null
  operator?: string | null
  remark?: string | null
  orderTime?: string | null
  shipTime?: string | null
  arriveTime?: string | null
  receivedTime?: string | null
  createTime?: string | null
  itemCount?: number
  productSummary?: string
  canShip?: boolean
  canConfirmReceive?: boolean
  canEdit?: boolean
  canCancel?: boolean
  canDelete?: boolean
  nextStatus?: LogisticsOrderStatusCode | null
  nextStatusText?: string | null
}

export interface LogisticsTaskQueryParams {
  page?: number
  size?: number
  keyword?: string
  status?: LogisticsTaskStatusCode | ''
  sourceType?: LogisticsTaskSourceType | ''
  startDate?: string
  endDate?: string
}

export interface LogisticsTaskSummary {
  total: number
  pendingShip: number
  pendingReceive: number
  receivedReturn: number
  created: number
  inTransit: number
  arrived: number
  cancelled: number
  monthCreated: number
  monthArrived: number
}

/** 销售订单发货物流参数：明细由后端按销售单明细生成，不在这里传 */
export interface LogisticsShipParams {
  orderId: number
  supplierCode?: string
  waybillNo?: string
  originProvince?: string
  originCity?: string
  originDistrict?: string
  destProvince: string
  destCity?: string
  destDistrict?: string
  destAddress?: string
  receiverName?: string
  receiverPhone?: string
  freightAmount?: number | null
  remark?: string
}

export interface LogisticsReceiveParams {
  expressCompany?: string
  trackingNo?: string
}

export const pageLogisticsTasksApi = (params: LogisticsTaskQueryParams) =>
  request<PageResult<LogisticsTask>>({ url: '/logistics/orders/tasks', method: 'get', params })

export const getLogisticsTaskSummaryApi = () =>
  request<LogisticsTaskSummary>({ url: '/logistics/orders/tasks/summary', method: 'get' })

/** 销售订单发货物流：生成物流单（运输中）+ 销售单 P→S */
export const shipLogisticsOrderApi = (data: LogisticsShipParams) =>
  request<number>({ url: '/logistics/orders/ship', method: 'post', data })

/** 退货（回收单）确认接收：P→R，可补录快递信息 */
export const confirmLogisticsReturnApi = (id: number, data?: LogisticsReceiveParams) =>
  request<void>({ url: `/logistics/orders/returns/${id}/receive`, method: 'post', data })
