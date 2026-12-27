import request from './request'
import type { PageResult } from './logistics'

/* ---------------- 拍卖订单（订单管理 → 拍卖订单，直播间一口价） ---------------- */

export interface AuctionOrder {
  id: number
  /** 拍卖单号：AU + yyyyMMdd + 4 位 */
  auctionNo: string
  /** 拍品展示图片 URL（单张，可空） */
  imageUrl?: string | null
  /** 直播场次说明，如「抖音直播 · 12月20日晚场」 */
  auctionSession?: string | null
  /** 成交时间（ISO 字符串） */
  auctionTime: string
  /** 关联的手办商品 id，可空（未建档拍品） */
  productId?: number | null
  /** 拍品名称快照 */
  productName: string
  /** SKU / 货号快照 */
  productCode?: string | null
  /** 是否二手拍品（默认 true） */
  secondHand: boolean
  /** 产品状态编码列表（多选，可空）：MISB / OPENED / DISPLAYED / DAMAGED */
  productStatuses?: string[]
  /** 产品状态中文名列表（顺序与编码一致） */
  productStatusTexts?: string[]
  /** 一口价（元） */
  price: number
  /** 件数（通常 1 件） */
  quantity: number
  /** 成交金额 = 一口价 × 件数，后端算 */
  totalAmount: number
  /** 关联大客户 id，为空表示散客买家 */
  customerId?: number | null
  customerName: string
  /** 完整手机号：仅详情接口返回（列表接口恒为 null / 不下发） */
  customerPhone?: string | null
  /** 打码手机号，如 138****8001（列表与详情均返回） */
  customerPhoneMasked?: string | null
  /** 发货仓库 id（warehouse.id，即发货地址） */
  warehouseId?: number | null
  /** 发货仓库名称 */
  warehouseName?: string | null
  /** 发货仓库地址 */
  warehouseAddress?: string | null
  province?: string | null
  city?: string | null
  district?: string | null
  addressDetail?: string | null
  /** 完整收货地址（后端拼好） */
  receiverAddress?: string | null
  /** P 待发货 / S 已发货 / D 已完成 / X 已取消 */
  status: string
  statusText: string
  shipTime?: string | null
  finishTime?: string | null
  operator?: string | null
  remark?: string | null
  /** 二手 / 全新 */
  secondHandText?: string | null
  createTime?: string
  updateTime?: string
  canEdit?: boolean
  canCancel?: boolean
  canDelete?: boolean
  nextStatus?: string | null
  nextStatusText?: string | null
}

export interface AuctionOrderQueryParams {
  page?: number
  size?: number
  /** 拍卖单号 / 拍品 / 买家 / 电话 / 场次 */
  keyword?: string
  /** P / S / D / X */
  status?: string
  /** true 只看二手拍品，false 只看全新拍品，不传看全部 */
  secondHand?: boolean
  /** 成交日期起，yyyy-MM-dd */
  startDate?: string
  /** 成交日期止，yyyy-MM-dd */
  endDate?: string
}

export interface AuctionOrderSaveParams {
  /** 留空自动生成 AU + yyyyMMdd + 4 位；编辑时保持原值 */
  auctionNo?: string
  /** 拍品展示图片 URL（单张），可空；传空清空 */
  imageUrl?: string | null
  auctionSession?: string
  /** 成交时间，yyyy-MM-dd HH:mm:ss */
  auctionTime: string
  productId?: number | null
  productName: string
  productCode?: string
  secondHand: boolean
  /** 产品状态多选（可空）：MISB / OPENED / DISPLAYED / DAMAGED */
  productStatuses?: string[]
  price: number
  quantity: number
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

export interface AuctionSummary {
  /** 拍卖单总数（不含已删除） */
  total: number
  /** 待发货（P） */
  pendingShip: number
  /** 已完成（D） */
  finishedCount: number
  /** 累计成交额（P + S + D，不含已取消） */
  totalAmount: number
}

export interface AuctionOrderDicts {
  /** 状态编码 → 中文名 */
  statuses: Record<string, string>
  /** 成色编码 → 中文名 */
  conditions: Record<string, string>
}

export const pageAuctionOrdersApi = (params: AuctionOrderQueryParams) =>
  request<PageResult<AuctionOrder>>({ url: '/auction-orders/page', method: 'get', params })

export const getAuctionSummaryApi = () =>
  request<AuctionSummary>({ url: '/auction-orders/summary', method: 'get' })

export const getAuctionDictsApi = () =>
  request<AuctionOrderDicts>({ url: '/auction-orders/dicts', method: 'get' })

export const getAuctionOrderApi = (id: number) =>
  request<AuctionOrder>({ url: `/auction-orders/${id}`, method: 'get' })

export const createAuctionOrderApi = (data: AuctionOrderSaveParams) =>
  request<number>({ url: '/auction-orders', method: 'post', data })

export const updateAuctionOrderApi = (id: number, data: AuctionOrderSaveParams) =>
  request<void>({ url: `/auction-orders/${id}`, method: 'put', data })

/** 状态流转：S 发货 / D 完成 / X 取消 */
export const changeAuctionOrderStatusApi = (id: number, status: string, remark?: string) =>
  request<void>({ url: `/auction-orders/${id}/status`, method: 'put', data: { status, remark } })

export const deleteAuctionOrderApi = (id: number) =>
  request<void>({ url: `/auction-orders/${id}`, method: 'delete' })
