import request from './request'
import type { PageResult } from './logistics'

/* ---------------- 优惠管理（优惠券创建 / 发放 / 核销） ---------------- */

/** 券类型：满减券 / 折扣券 */
export type CouponType = 'FULL_REDUCTION' | 'DISCOUNT'
/** 有效期类型：固定时间 / 发放后 N 天有效 */
export type CouponValidityType = 'FIXED' | 'DAYS'
/** 发放方式：指定客户 / 客群 */
export type CouponSourceType = 'USER' | 'GROUP'
/** 展示状态：未使用 / 已核销 / 已过期 / 已作废 */
export type CouponIssueStatus = 'U' | 'D' | 'E' | 'V'

export interface CustomerGroup {
  code: string
  name: string
  description: string
  customerCount: number
  sampleNames: string[]
}

/** 已发放到客户的券（列表 / 详情同结构；列表不下发明文客户手机号） */
export interface CouponIssue {
  id: number
  couponId: number
  couponCode: string
  couponName: string
  couponType: CouponType
  couponTypeText: string
  ruleText: string
  thresholdAmount: number
  reduceAmount?: number | null
  discountRate?: number | null
  maxDiscount?: number | null
  customerId: number
  customerName: string
  /** 完整手机号：仅详情接口返回 */
  customerPhone?: string | null
  customerPhoneMasked?: string | null
  sourceType: CouponSourceType
  sourceTypeText: string
  sourceCode?: string | null
  sourceName?: string | null
  batchNo: string
  validStart: string
  validEnd: string
  issuedTime: string
  issuedBy?: string | null
  remark?: string | null
  status: CouponIssueStatus
  statusText: string
  expired: boolean
  notStarted: boolean
  canRedeem: boolean
  canVoid: boolean
  usedTime?: string | null
  usedBy?: string | null
  usedOrderNo?: string | null
  usedOrderAmount?: number | null
  usedDiscountAmount?: number | null
  usedRemark?: string | null
  voidTime?: string | null
  voidBy?: string | null
  voidReason?: string | null
}

export interface CouponIssueQueryParams {
  page?: number
  size?: number
  keyword?: string
  type?: CouponType
  status?: CouponIssueStatus
  sourceType?: CouponSourceType
  couponId?: number
}

export interface CouponIssueSummary {
  total: number
  unused: number
  used: number
  expired: number
  voidCount: number
  usedDiscountAmount: number
}

export interface CouponCreateParams {
  name: string
  type: CouponType
  /** 使用门槛（元）；满减券有值，折扣券不传或传 0 表示无门槛 */
  thresholdAmount: number
  /** 满减金额（元）；满减券必填 */
  reduceAmount?: number
  /** 折扣率（0~1，如 9.5 折传 0.95）；折扣券必填 */
  discountRate?: number
  /** 最高优惠（元）；折扣券必填 */
  maxDiscount?: number
  validityType: CouponValidityType
  /** 固定有效期开始 / 结束（ISO LocalDateTime，如 2026-12-26T00:00:00） */
  validStart?: string
  validEnd?: string
  /** 发放后有效天数（DAYS 必填） */
  validDays?: number
  remark?: string
  targetType: CouponSourceType
  /** 指定客户发放时传大客户 id 列表 */
  customerIds?: number[]
  /** 按客群发放时传客群编码 */
  groupCode?: string
  /** 每人发放张数 */
  perUserCount: number
}

export interface CouponCreateResult {
  couponId: number
  couponName: string
  typeText: string
  ruleText: string
  batchNo: string
  customerCount: number
  issuedCount: number
  validStart: string
  validEnd: string
}

export interface CouponRedeemParams {
  orderNo?: string
  orderAmount: number
  remark?: string
}

export interface CouponRedeemResult {
  couponCode: string
  couponName: string
  ruleText: string
  orderNo?: string | null
  orderAmount: number
  discountAmount: number
  usedTime: string
}

/** 预设客群（含人数与示例客户） */
export const getCouponGroupsApi = () =>
  request<CustomerGroup[]>({ url: '/promo/customer-groups', method: 'get' })

/** 券类型 / 有效期类型 / 券状态 / 发放方式字典 */
export const getCouponDictsApi = () =>
  request<Record<string, Record<string, string>>>({ url: '/promo/coupons/dicts', method: 'get' })

/** 创建优惠券并发放（主管级及以上） */
export const createCouponApi = (data: CouponCreateParams) =>
  request<CouponCreateResult>({ url: '/promo/coupons', method: 'post', data })

/** 分页查询已发放优惠券 */
export const pageCouponsApi = (params: CouponIssueQueryParams) =>
  request<PageResult<CouponIssue>>({ url: '/promo/coupons/page', method: 'get', params })

/** 优惠券统计 */
export const getCouponSummaryApi = () =>
  request<CouponIssueSummary>({ url: '/promo/coupons/summary', method: 'get' })

/** 优惠券详情（含完整客户手机号） */
export const getCouponDetailApi = (id: number) =>
  request<CouponIssue>({ url: `/promo/coupons/${id}`, method: 'get' })

/** 核销优惠券（销售岗或主管级及以上） */
export const redeemCouponApi = (id: number, data: CouponRedeemParams) =>
  request<CouponRedeemResult>({ url: `/promo/coupons/${id}/redeem`, method: 'put', data })

/** 作废优惠券（主管级及以上） */
export const voidCouponApi = (id: number, data?: { reason?: string }) =>
  request<void>({ url: `/promo/coupons/${id}/void`, method: 'put', data: data || {} })
