import request from './request'
import type { PageResult } from './logistics'

/* ---------------- 大客户目录（目录维护 → 大客户目录维护） ---------------- */

/**
 * 大客户档案。
 * 生日相关字段都是后端算好的，前端只显示：
 * birthdayText（08-12）、generationText（年代称呼，如 90后）、age、daysToBirthday（0 = 今天）、
 * birthdaySoon（7 天内）。
 * 手机号 / 完整生日：列表接口（CUS-01）不下发明文手机号、完整生日与具体年龄，
 * 只有 phoneMasked / birthdayText / generationText；完整 phone、birthday、age 只在详情接口（CUS-05）返回。
 */
export interface KeyCustomer {
  id: number
  name: string
  /** 完整手机号：仅详情接口返回（列表接口不下发） */
  phone?: string | null
  /** 打码手机号，如 138****8001（列表与详情都会返回） */
  phoneMasked?: string | null
  /** 完整生日，yyyy-MM-dd（仅详情接口返回） */
  birthday?: string | null
  /** 显示用，形如 08-12 */
  birthdayText?: string | null
  /** 年代称呼，如 85后 / 90后 / 95后 / 00后；列表展示用，未填生日为 null */
  generationText?: string | null
  /** 按今天算的年龄（仅详情接口返回）；列表只显示 generationText，不显示具体岁数 */
  age?: number | null
  /** 距下一次生日的天数，0 = 今天 */
  daysToBirthday?: number | null
  /** 7 天内过生日，用于标红 */
  birthdaySoon?: boolean | null
  province?: string | null
  city?: string | null
  district?: string | null
  address?: string | null
  fullAddress?: string | null
  remark?: string | null
  /** 1 维护中 / 0 停止维护 */
  status: number
  statusText: string
  /** 有效成交笔数（不含已取消订单） */
  orderCount?: number
  /** 累计实付金额（元） */
  orderAmount?: number
  lastOrderTime?: string | null
  firstOrderTime?: string | null
  canEdit?: boolean
  canStop?: boolean
  createTime?: string
  updateTime?: string
}

export interface KeyCustomerQueryParams {
  page?: number
  size?: number
  /** 姓名 / 手机号 / 备注 */
  keyword?: string
  /** 1 维护中 / 0 停止维护 */
  status?: number
  /** 生日月份 1-12 */
  birthMonth?: number
  /** createDesc（默认）/ birthdayAsc（生日临近）/ nameAsc */
  sortBy?: string
}

export interface KeyCustomerSaveParams {
  name: string
  phone?: string
  /** yyyy-MM-dd */
  birthday?: string | null
  province?: string
  city?: string
  district?: string
  address?: string
  remark?: string
  /** 不传时新增默认维护中，编辑保持原值 */
  status?: number
}

export interface KeyCustomerSummary {
  total: number
  maintaining: number
  stopped: number
  birthdayThisMonth: number
  withOrders: number
}

export interface KeyCustomerOption {
  id: number
  name: string
  phone?: string | null
}

export const pageKeyCustomersApi = (params: KeyCustomerQueryParams) =>
  request<PageResult<KeyCustomer>>({ url: '/customer/page', method: 'get', params })

export const getKeyCustomerApi = (id: number) =>
  request<KeyCustomer>({ url: `/customer/${id}`, method: 'get' })

export const getKeyCustomerSummaryApi = () =>
  request<KeyCustomerSummary>({ url: '/customer/summary', method: 'get' })

export const getKeyCustomerDictsApi = () =>
  request<{ statuses: Record<string, string> }>({ url: '/customer/dicts', method: 'get' })

/** 录销售订单时的客户下拉：只返回维护中的客户 */
export const getKeyCustomerOptionsApi = (params?: { keyword?: string }) =>
  request<KeyCustomerOption[]>({ url: '/customer/options', method: 'get', params })

export const createKeyCustomerApi = (data: KeyCustomerSaveParams) =>
  request<number>({ url: '/customer', method: 'post', data })

export const updateKeyCustomerApi = (id: number, data: KeyCustomerSaveParams) =>
  request<void>({ url: `/customer/${id}`, method: 'put', data })

/** 停止 / 恢复维护：1 维护中，0 停止维护 */
export const updateKeyCustomerStatusApi = (id: number, status: number) =>
  request<void>({ url: `/customer/${id}/status`, method: 'put', params: { status } })
