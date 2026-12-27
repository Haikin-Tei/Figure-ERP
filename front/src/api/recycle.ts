import request from './request'
import type { PageResult } from './logistics'

/* ---------------- 回收系统（二手商品回收列表 / 新增回收单） ---------------- */

/**
 * 回收单。
 * 状态：P 待收货 / R 待验货 / D 已收购 / J 已退回 / X 已取消。
 * 操作按钮标识（canEdit / canReceive / canInspect / canCancel / canDelete）由后端算好，
 * 前端照着渲染，不重复写状态机。
 */
export interface RecycleOrder {
  id: number
  /** 回收单号：RC + yyyyMMdd + 4 位 */
  recycleNo: string
  /** 展示图片 URL（可空；/uploads/products/... 或外链） */
  imageUrl?: string | null
  /** 关联大客户 id；散客为空 */
  customerId?: number | null
  /** 客户姓名 / 称呼（建单时快照） */
  customerName: string
  /** 完整客户电话：仅详情接口返回（列表接口恒为 null / 不下发） */
  customerPhone?: string | null
  /** 打码客户电话（保留前 3 后 4，如 138****8001），列表与详情都返回 */
  customerPhoneMasked?: string | null
  /** 回收商品名称 / 描述 */
  itemName: string
  /** 成色编码：MISB / OPENED / DISPLAYED / DAMAGED */
  itemCondition?: string | null
  itemConditionText?: string | null
  quantity: number
  /** 客户期望价（元） */
  expectedAmount?: number | null
  /** 我方初估报价（元） */
  offerAmount?: number | null
  /** 最终收购价 / 打款金额（元）：验货通过时写入 */
  payAmount?: number | null
  /** 客户寄回快递公司 */
  expressCompany?: string | null
  /** 客户寄回快递单号 */
  trackingNo?: string | null
  status: string
  statusText: string
  receivedTime?: string | null
  purchasedTime?: string | null
  payTime?: string | null
  rejectReason?: string | null
  remark?: string | null
  /** 建单人（经办人） */
  operator?: string | null
  createTime?: string
  updateTime?: string
  canEdit?: boolean
  canReceive?: boolean
  canInspect?: boolean
  canCancel?: boolean
  canDelete?: boolean
}

export interface RecycleOrderQueryParams {
  page?: number
  size?: number
  /** 单号 / 客户姓名 / 电话 / 商品名称 / 快递单号 */
  keyword?: string
  /** P / R / D / J / X */
  status?: string
  /** MISB / OPENED / DISPLAYED / DAMAGED */
  itemCondition?: string
  /** 建单日期起，yyyy-MM-dd */
  startDate?: string
  /** 建单日期止，yyyy-MM-dd */
  endDate?: string
  /** createDesc（默认）/ createAsc / payAmountDesc */
  sortBy?: string
}

export interface RecycleOrderSaveParams {
  /** 仅新增生效：留空自动生成 RC + yyyyMMdd + 4 位 */
  recycleNo?: string
  /** 展示图片 URL；传 null / 空串清空 */
  imageUrl?: string | null
  customerId?: number | null
  customerName: string
  customerPhone?: string
  itemName: string
  itemCondition?: string
  quantity: number
  expectedAmount?: number
  offerAmount?: number
  expressCompany?: string
  trackingNo?: string
  remark?: string
}

export interface RecycleOrderStatusParams {
  /** 目标状态：R 确认收货 / D 验货收购 / J 验货退回 / X 取消 */
  status: string
  /** 目标状态为 D 时必填：最终收购价 / 打款金额 */
  payAmount?: number
  /** 目标状态为 J 时必填：退回原因 */
  rejectReason?: string
}

export interface RecycleSummary {
  total: number
  pendingReceive: number
  pendingInspect: number
  purchasedCount: number
  purchasedAmount: number
}

export interface RecycleDicts {
  /** 状态编码 → 中文名 */
  statuses: Record<string, string>
  /** 成色编码 → 中文名 */
  conditions: Record<string, string>
}

export const pageRecycleOrdersApi = (params: RecycleOrderQueryParams) =>
  request<PageResult<RecycleOrder>>({ url: '/recycle/page', method: 'get', params })

export const getRecycleOrderSummaryApi = () =>
  request<RecycleSummary>({ url: '/recycle/summary', method: 'get' })

export const getRecycleOrderDictsApi = () =>
  request<RecycleDicts>({ url: '/recycle/dicts', method: 'get' })

export const getRecycleOrderApi = (id: number) =>
  request<RecycleOrder>({ url: `/recycle/${id}`, method: 'get' })

export const createRecycleOrderApi = (data: RecycleOrderSaveParams) =>
  request<number>({ url: '/recycle', method: 'post', data })

export const updateRecycleOrderApi = (id: number, data: RecycleOrderSaveParams) =>
  request<void>({ url: `/recycle/${id}`, method: 'put', data })

/** 状态流转：确认收货 / 验货收购 / 验货退回 / 取消 */
export const changeRecycleOrderStatusApi = (id: number, data: RecycleOrderStatusParams) =>
  request<void>({ url: `/recycle/${id}/status`, method: 'put', data })

export const deleteRecycleOrderApi = (id: number) =>
  request<void>({ url: `/recycle/${id}`, method: 'delete' })
