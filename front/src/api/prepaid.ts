import request from './request'
import type { PageResult } from './logistics'

/* ---------------- 储值卡充值（储值卡模板 / 客户购买储值卡 / 售后退卡） ---------------- */

/**
 * 储值卡模板：一种充值档位规则（充多少送多少 + 有效期 + 一次延期可延长月数）。
 * totalAmount / validityText / longTerm / extendable 与操作标识都由后端算好，前端只显示。
 */
export interface PrepaidTemplate {
  id: number
  name: string
  /** 充值金额（客户实付，元） */
  payAmount: number
  /** 赠送金额（元），可为 0 */
  bonusAmount: number
  /** 到账金额 = 充值 + 赠送 */
  totalAmount: number
  /** 有效期（月）；null = 长期有效 */
  validityMonths?: number | null
  /** 有效期文案：如「24 个月」/「长期有效」 */
  validityText: string
  longTerm: boolean
  /** 一次延期可延长月数；0 = 不支持延期 */
  extendMonths: number
  extendable: boolean
  /** 1 启用 / 0 停用 */
  status: number
  statusText: string
  remark?: string | null
  operator?: string | null
  createTime?: string
  updateTime?: string
  /** 已售出的未删除售卡订单数 */
  usedCount: number
  canEdit?: boolean
  canToggle?: boolean
  canDelete?: boolean
}

export interface PrepaidTemplateQueryParams {
  page?: number
  size?: number
  /** 模板名称关键字 */
  keyword?: string
  /** 1 启用 / 0 停用 */
  status?: number
  /** createDesc（默认）/ createAsc / payAmountDesc */
  sortBy?: string
}

export interface PrepaidTemplateSaveParams {
  name: string
  payAmount: number
  bonusAmount: number
  /** 留空 / null = 长期有效 */
  validityMonths?: number | null
  /** 一次延期可延长月数；0 = 不支持延期 */
  extendMonths: number
  remark?: string
}

export interface PrepaidTemplateSummary {
  total: number
  enabled: number
  disabled: number
  longTerm: number
}

export interface PrepaidTemplateOption {
  id: number
  name: string
  payAmount: number
  bonusAmount: number
  totalAmount: number
  validityMonths?: number | null
  validityText: string
  longTerm: boolean
  extendMonths: number
  extendable: boolean
}

/**
 * 储值卡购买记录（售卡订单，订单与卡 1:1）。
 * 展示状态 displayStatus：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡（由后端按到期时间推导）。
 * 消费 / 余额 / 折扣 / 应退金额、操作标识（canConsume / canRollback / canRefund）都由后端算好。
 */
export interface PrepaidOrder {
  id: number
  /** 售卡订单号：PC + yyyyMMdd + 4 位 */
  orderNo: string
  /** 卡号：CD + yyyyMMdd + 4 位 */
  cardNo: string
  templateId: number
  templateName: string
  payAmount: number
  bonusAmount: number
  totalAmount: number
  validityMonths?: number | null
  validityText: string
  longTerm: boolean
  extendMonths: number
  extendable: boolean
  extended: boolean
  extendTime?: string | null
  customerId?: number | null
  customerName: string
  customerPhone?: string | null
  buyTime: string
  expireTime?: string | null
  /** 累计消费金额（储值扣款，含赠送部分） */
  consumedAmount: number
  /** 累计退货回退金额（退货把消费退回卡内） */
  returnedAmount: number
  /** 净消费 = 已消费 − 退货回退 */
  netConsumedAmount: number
  /** 剩余余额 = 到账 − 已消费 + 退货回退 */
  balanceAmount: number
  /** 折扣率 = 实付 ÷ 到账（4 位小数） */
  discountRate: number
  /** 折扣文案，如「8 折」 */
  discountText: string
  /** 按当前消费情况判定的退卡方式：FULL 全额退 / PROPORTIONAL 按比例退 */
  refundMode: string
  refundModeText: string
  /** 按规则当前应退金额（元） */
  refundableAmount: number
  /** 退卡计算过程文案 */
  refundRuleText: string
  /** 数据库原值：A 生效 / C 已作废 / R 已退卡 */
  status: string
  /** 显示状态：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡 */
  displayStatus: string
  statusText: string
  expired: boolean
  /** 距到期天数（负数 = 已过期天数）；长期有效为 null */
  daysLeft?: number | null
  cancelReason?: string | null
  cancelTime?: string | null
  remark?: string | null
  operator?: string | null
  createTime?: string
  updateTime?: string
  /** 已记录的退卡方式（退卡后才有） */
  refundType?: string | null
  refundTypeText?: string | null
  /** 已记录的退卡金额（元） */
  refundAmount?: number | null
  refundTime?: string | null
  refundReason?: string | null
  refundOperator?: string | null
  canExtend?: boolean
  canCancel?: boolean
  canDelete?: boolean
  /** 能否登记消费（有写权限、生效可用且余额大于 0） */
  canConsume?: boolean
  /** 能否登记退货回退（有写权限、生效可用且有已消费未回退金额） */
  canRollback?: boolean
  /** 能否办理退卡（有写权限且业务上可退） */
  canRefund?: boolean
  /** 不可退卡原因；可退时为 null */
  refundBlockReason?: string | null
}

export interface PrepaidOrderQueryParams {
  page?: number
  size?: number
  /** 订单号 / 卡号 / 客户姓名 / 客户电话 / 模板名称 */
  keyword?: string
  /** 显示状态：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡 */
  status?: string
  templateId?: number
  /** 购买日期起，yyyy-MM-dd */
  startDate?: string
  /** 购买日期止，yyyy-MM-dd */
  endDate?: string
  /** buyTimeDesc（默认）/ buyTimeAsc / payAmountDesc */
  sortBy?: string
}

export interface PrepaidOrderCreateParams {
  templateId: number
  customerId?: number | null
  customerName: string
  customerPhone?: string
  /** 购买时间，yyyy-MM-dd HH:mm:ss */
  buyTime: string
  remark?: string
}

export interface PrepaidOrderSummary {
  total: number
  activeCount: number
  expiredCount: number
  longTermCount: number
  cancelledCount: number
  totalPayAmount: number
  totalBonusAmount: number
  refundedCount: number
  refundedAmount: number
}

export interface PrepaidOrderDicts {
  /** 显示状态编码（A / E / L / C / R）→ 中文名 */
  statuses: Record<string, string>
}

/* ---------------- 储值卡售后（消费 / 退货回退 / 退卡） ---------------- */

export interface PrepaidAfterSaleQueryParams {
  page?: number
  size?: number
  /** 卡号 / 订单号 / 客户姓名 / 客户电话 / 模板名称 */
  keyword?: string
  /** 显示状态：A 生效中 / E 已过期 / L 长期有效 / R 已退卡 */
  status?: string
  /** UNUSED 未消费（可全额退）/ USED 已消费（按比例退） */
  consumeState?: string
  /** buyTimeDesc（默认）/ buyTimeAsc / consumedDesc */
  sortBy?: string
}

export interface PrepaidAfterSaleSummary {
  total: number
  /** 未消费待退（可全额退） */
  unusedPending: number
  /** 已消费待退（按比例退） */
  usedPending: number
  refundedCount: number
  refundedAmount: number
}

export interface PrepaidCardFlow {
  id: number
  cardId: number
  cardNo: string
  /** C 消费扣款 / T 退货回退 / F 退卡结算 */
  type: string
  typeText: string
  amount: number
  flowTime: string
  remark?: string | null
  operator?: string | null
  createTime?: string
}

export interface PrepaidFlowParams {
  /** 金额（元，正数） */
  amount: number
  /** 业务发生时间，yyyy-MM-dd HH:mm:ss；选填，默认当前 */
  flowTime?: string
  remark?: string
}

export interface PrepaidRefundPreview {
  cardId: number
  orderNo: string
  cardNo: string
  templateId?: number
  templateName?: string
  customerName: string
  customerPhone?: string | null
  status: string
  displayStatus: string
  statusText: string
  payAmount: number
  bonusAmount: number
  totalAmount: number
  consumedAmount: number
  returnedAmount: number
  netConsumedAmount: number
  balanceAmount: number
  discountRate: number
  discountText: string
  /** FULL 全额退 / PROPORTIONAL 按比例退 */
  refundMode: string
  refundModeText: string
  refundableAmount: number
  refundRuleText: string
  canRefund: boolean
  blockReason?: string | null
  refundType?: string | null
  refundTypeText?: string | null
  refundAmount?: number | null
  refundTime?: string | null
  refundReason?: string | null
  refundOperator?: string | null
}

/* ---------------- 模板接口 ---------------- */

export const pagePrepaidTemplatesApi = (params: PrepaidTemplateQueryParams) =>
  request<PageResult<PrepaidTemplate>>({ url: '/prepaid/template/page', method: 'get', params })

export const getPrepaidTemplateSummaryApi = () =>
  request<PrepaidTemplateSummary>({ url: '/prepaid/template/summary', method: 'get' })

/** 模板下拉：默认只返回启用中的（售卡用）；includeDisabled=true 含停用（购买记录筛选用） */
export const getPrepaidTemplateOptionsApi = (includeDisabled = false) =>
  request<PrepaidTemplateOption[]>({
    url: '/prepaid/template/options',
    method: 'get',
    params: includeDisabled ? { includeDisabled: true } : undefined
  })

export const getPrepaidTemplateApi = (id: number) =>
  request<PrepaidTemplate>({ url: `/prepaid/template/${id}`, method: 'get' })

export const createPrepaidTemplateApi = (data: PrepaidTemplateSaveParams) =>
  request<number>({ url: '/prepaid/template', method: 'post', data })

export const updatePrepaidTemplateApi = (id: number, data: PrepaidTemplateSaveParams) =>
  request<void>({ url: `/prepaid/template/${id}`, method: 'put', data })

/** 启用 / 停用模板：1 启用，0 停用 */
export const changePrepaidTemplateStatusApi = (id: number, status: number) =>
  request<void>({ url: `/prepaid/template/${id}/status`, method: 'put', data: { status } })

export const deletePrepaidTemplateApi = (id: number) =>
  request<void>({ url: `/prepaid/template/${id}`, method: 'delete' })

/* ---------------- 购买记录（售卡订单）接口 ---------------- */

export const pagePrepaidOrdersApi = (params: PrepaidOrderQueryParams) =>
  request<PageResult<PrepaidOrder>>({ url: '/prepaid/order/page', method: 'get', params })

export const getPrepaidOrderSummaryApi = () =>
  request<PrepaidOrderSummary>({ url: '/prepaid/order/summary', method: 'get' })

export const getPrepaidOrderDictsApi = () =>
  request<PrepaidOrderDicts>({ url: '/prepaid/order/dicts', method: 'get' })

export const getPrepaidOrderApi = (id: number) =>
  request<PrepaidOrder>({ url: `/prepaid/order/${id}`, method: 'get' })

export const createPrepaidOrderApi = (data: PrepaidOrderCreateParams) =>
  request<number>({ url: '/prepaid/order', method: 'post', data })

/** 申请一次延期（每张卡只能办一次，按模板快照的可延期月数顺延到期时间） */
export const extendPrepaidOrderApi = (id: number) =>
  request<void>({ url: `/prepaid/order/${id}/extend`, method: 'put' })

/** 作废储值卡（可选填原因） */
export const cancelPrepaidOrderApi = (id: number, reason?: string) =>
  request<void>({
    url: `/prepaid/order/${id}/cancel`,
    method: 'put',
    data: { reason: reason?.trim() || undefined }
  })

export const deletePrepaidOrderApi = (id: number) =>
  request<void>({ url: `/prepaid/order/${id}`, method: 'delete' })

/* ---------------- 储值卡售后接口 ---------------- */

export const pagePrepaidAfterSaleApi = (params: PrepaidAfterSaleQueryParams) =>
  request<PageResult<PrepaidOrder>>({ url: '/prepaid/aftersale/page', method: 'get', params })

export const getPrepaidAfterSaleSummaryApi = () =>
  request<PrepaidAfterSaleSummary>({ url: '/prepaid/aftersale/summary', method: 'get' })

/** 退卡试算：按当前消费 / 退货回退数据算出退卡方式与应退金额（不落库） */
export const getPrepaidRefundPreviewApi = (id: number) =>
  request<PrepaidRefundPreview>({ url: `/prepaid/aftersale/${id}/refund-preview`, method: 'get' })

export const getPrepaidCardFlowsApi = (id: number) =>
  request<PrepaidCardFlow[]>({ url: `/prepaid/aftersale/${id}/flows`, method: 'get' })

/** 登记消费（按面额从余额扣减，不能超过余额） */
export const consumePrepaidCardApi = (id: number, data: PrepaidFlowParams) =>
  request<void>({ url: `/prepaid/aftersale/${id}/consume`, method: 'post', data })

/** 登记退货回退（消费的订单退货，把消费金额退回卡内） */
export const rollbackPrepaidCardApi = (id: number, data: PrepaidFlowParams) =>
  request<void>({ url: `/prepaid/aftersale/${id}/rollback`, method: 'post', data })

/** 办理退卡（未消费全额退 / 已消费按折扣比例退；退卡后不可撤销） */
export const refundPrepaidCardApi = (id: number, reason?: string) =>
  request<void>({
    url: `/prepaid/aftersale/${id}/refund`,
    method: 'post',
    data: { reason: reason?.trim() || undefined }
  })
