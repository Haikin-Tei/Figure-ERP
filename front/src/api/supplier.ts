import request from './request'
import type { PageResult } from './warehouse'

/* ---------------- 供应商目录（目录维护 → 供应商目录维护） ---------------- */

/** 渠道类型：C 企业合作 / I 个人商户 / P 电商平台 / S 线下门店 */
export type SupplierTypeCode = 'C' | 'I' | 'P' | 'S'

/** 电商平台编码 */
export type SupplyPlatformCode = 'PDD' | 'DY' | 'TB' | 'TM' | 'XY' | 'OTHER'

/**
 * 供应商信息。
 * 注意：姓名 / 联系人 / 电话 / 详细地址 / 税号可能是后端脱敏后的值，
 * 用 masked 判断，不要在页面上再遮一次（接口里本来就是打码值）。
 */
export interface Supplier {
  id: number
  /** 名称，无权限时形如「深圳****」 */
  name: string
  type: SupplierTypeCode
  typeText: string
  platform?: string | null
  platformText?: string | null
  shopName?: string | null
  purchasePlace?: string | null
  /** 渠道摘要：如「拼多多 · 星辰模玩店」「南京东路步行街」 */
  channelText?: string | null
  buyerId?: number | null
  buyerName?: string | null
  contactName?: string | null
  contactPhone?: string | null
  province?: string | null
  city?: string | null
  district?: string | null
  address?: string | null
  fullAddress?: string | null
  taxNo?: string | null
  remark?: string | null
  status: number
  statusText: string
  /** true 表示本次返回的数据已被后端打码 */
  masked: boolean
  canEdit: boolean
  canDelete: boolean
  createTime?: string
  updateTime?: string
}

export interface SupplierQueryParams {
  page?: number
  size?: number
  /** 名称 / 联系人 / 电话 / 店铺 / 购买地点（后端按权限收窄匹配范围） */
  keyword?: string
  type?: SupplierTypeCode | ''
  platform?: SupplyPlatformCode | ''
  status?: number
  /** 责任人 */
  buyerId?: number
  /** createDesc（默认）/ nameAsc / typeAsc */
  sortBy?: string
}

export interface SupplierSaveParams {
  name: string
  type: SupplierTypeCode
  platform?: string
  shopName?: string
  purchasePlace?: string
  /** 不传取当前登录用户；执行级只能填自己 */
  buyerId?: number | null
  contactName?: string
  contactPhone?: string
  province?: string
  city?: string
  district?: string
  address?: string
  taxNo?: string
  remark?: string
  /** 编辑时不传保持原状态 */
  status?: number
}

export interface SupplierSummary {
  total: number
  enabled: number
  companyCount: number
  individualCount: number
  platformCount: number
  storeCount: number
}

export interface SupplierOption {
  id: number
  name: string
  type: SupplierTypeCode
  typeText: string
  masked: boolean
}

export interface SupplierDicts {
  types: Record<string, string>
  platforms: Record<string, string>
  statuses: { code: number; label: string }[]
}

export const pageSuppliersApi = (params: SupplierQueryParams) =>
  request<PageResult<Supplier>>({ url: '/supplier/page', method: 'get', params })

export const getSupplierApi = (id: number) =>
  request<Supplier>({ url: `/supplier/${id}`, method: 'get' })

export const getSupplierSummaryApi = () =>
  request<SupplierSummary>({ url: '/supplier/summary', method: 'get' })

export const getSupplierDictsApi = () =>
  request<SupplierDicts>({ url: '/supplier/dicts', method: 'get' })

/** 下拉选项：默认只返回启用，名称按权限脱敏 */
export const getSupplierOptionsApi = (params?: { keyword?: string; includeDisabled?: boolean }) =>
  request<SupplierOption[]>({ url: '/supplier/options', method: 'get', params })

export const createSupplierApi = (data: SupplierSaveParams) =>
  request<number>({ url: '/supplier', method: 'post', data })

export const updateSupplierApi = (id: number, data: SupplierSaveParams) =>
  request<void>({ url: `/supplier/${id}`, method: 'put', data })

export const deleteSupplierApi = (id: number) =>
  request<void>({ url: `/supplier/${id}`, method: 'delete' })

export const updateSupplierStatusApi = (id: number, status: number) =>
  request<void>({ url: `/supplier/${id}/status`, method: 'put', params: { status } })
