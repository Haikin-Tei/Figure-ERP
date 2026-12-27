import request from './request'
import type { PageResult } from './logistics'

/* ---------------- 预售订单（订单管理 → 预售订单，定金 + 尾款，交期不定） ---------------- */

export interface PresaleOrder {
  id: number
  /** 预售单号：PS + yyyyMMdd + 4 位 */
  presaleNo: string
  /** 预售下单时间（ISO 字符串） */
  presaleTime: string
  productId?: number | null
  /** 预售商品名称快照 */
  productName: string
  productCode?: string | null
  quantity: number
  /** 预售价（单价，元） */
  unitPrice: number
  /** 订单总额 = 预售价 × 件数，后端算 */
  totalAmount: number
  /** 定金（元） */
  depositAmount: number
  /** 尾款 = 总额 − 定金，后端算 */
  balanceAmount: number
  /** 到货说明 / 预计到货时间，仅自由文本，不设时效 */
  arrivalNote?: string | null
  customerId?: number | null
  customerName: string
  /** 完整手机号：仅详情接口返回（列表接口不下发，恒为 null / 缺省）；供列表眼睛与编辑页回填 */
  customerPhone?: string | null
  /** 列表展示用的打码手机号（保留前 3 后 4，如 138****8001） */
  customerPhoneMasked?: string | null
  warehouseId?: number | null
  warehouseName?: string | null
  warehouseAddress?: string | null
  province?: string | null
  city?: string | null
  district?: string | null
  addressDetail?: string | null
  receiverAddress?: string | null
  /** P 待付定金 / A 已付定金 / B 待付尾款 / D 已完成 / X 已取消 */
  status: string
  statusText: string
  depositTime?: string | null
  arrivalTime?: string | null
  balanceTime?: string | null
  finishTime?: string | null
  cancelTime?: string | null
  cancelReason?: string | null
  operator?: string | null
  remark?: string | null
  createTime?: string
  updateTime?: string
  canEdit?: boolean
  canCancel?: boolean
  canDelete?: boolean
  nextStatus?: string | null
  nextStatusText?: string | null
}

export interface PresaleOrderQueryParams {
  page?: number
  size?: number
  /** 预售单号 / 商品名 / 客户名 / 电话 */
  keyword?: string
  /** P / A / B / D / X */
  status?: string
  /** 预售日期起，yyyy-MM-dd */
  startDate?: string
  /** 预售日期止，yyyy-MM-dd */
  endDate?: string
}

export interface PresaleOrderSaveParams {
  /** 留空自动生成 PS + yyyyMMdd + 4 位；编辑时保持原值 */
  presaleNo?: string
  /** 预售下单时间，yyyy-MM-dd HH:mm:ss */
  presaleTime: string
  productId?: number | null
  productName: string
  productCode?: string
  quantity: number
  unitPrice: number
  depositAmount: number
  arrivalNote?: string
  customerId?: number | null
  customerName?: string
  customerPhone?: string
  warehouseId?: number
  province?: string
  city?: string
  district?: string
  addressDetail?: string
  receiverAddress?: string
  remark?: string
}

export interface PresaleSummary {
  /** 预售单总数（不含已删除） */
  total: number
  /** 待付定金（P） */
  pendingDeposit: number
  /** 已付定金（A） */
  depositPaid: number
  /** 待付尾款（B） */
  pendingBalance: number
  /** 已完成（D） */
  finishedCount: number
  /** 已收定金合计（A + B + D） */
  depositReceived: number
  /** 待收尾款合计（A + B） */
  balancePending: number
  /** 已完成成交额（D） */
  finishedAmount: number
}

export interface PresaleOrderDicts {
  /** 状态编码 → 中文名 */
  statuses: Record<string, string>
}

export const pagePresaleOrdersApi = (params: PresaleOrderQueryParams) =>
  request<PageResult<PresaleOrder>>({ url: '/presale-orders/page', method: 'get', params })

export const getPresaleSummaryApi = () =>
  request<PresaleSummary>({ url: '/presale-orders/summary', method: 'get' })

export const getPresaleDictsApi = () =>
  request<PresaleOrderDicts>({ url: '/presale-orders/dicts', method: 'get' })

export const getPresaleOrderApi = (id: number) =>
  request<PresaleOrder>({ url: `/presale-orders/${id}`, method: 'get' })

export const createPresaleOrderApi = (data: PresaleOrderSaveParams) =>
  request<number>({ url: '/presale-orders', method: 'post', data })

export const updatePresaleOrderApi = (id: number, data: PresaleOrderSaveParams) =>
  request<void>({ url: `/presale-orders/${id}`, method: 'put', data })

/** 状态流转：A 确认收定金 / B 确认到货 / D 确认收尾款 / X 取消 */
export const changePresaleOrderStatusApi = (id: number, status: string, remark?: string) =>
  request<void>({ url: `/presale-orders/${id}/status`, method: 'put', data: { status, remark } })

export const deletePresaleOrderApi = (id: number) =>
  request<void>({ url: `/presale-orders/${id}`, method: 'delete' })
