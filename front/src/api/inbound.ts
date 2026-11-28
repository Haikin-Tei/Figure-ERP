import request from './request'
import type { PageResult } from './warehouse'

/* ---------------- 出入库记录（库存管理 → 出入库记录） ---------------- */

/**
 * 方向：IN 入库 / OUT 出库。
 * 一张表两个方向，靠它区分；入库有两步（待入库 → 确认入库），出库保存即生效。
 */
export type StockDirectionCode = 'IN' | 'OUT'

/** 入库类型：P 采购 / R 退货 / T 调拨 / O 其他 */
export type InboundTypeCode = 'P' | 'R' | 'T' | 'O'

/** 出库类型：S 销售 / D 报损 / U 领用 / A 盘点盘亏（T 调拨出库仅转储自动生成，不可手工选） */
export type OutboundTypeCode = 'S' | 'D' | 'U' | 'A'

/** 状态：D 待入库 / C 已入库(出库) / X 已作废 */
export type InboundStatusCode = 'D' | 'C' | 'X'

export interface InboundItem {
  id?: number
  productId: number
  /** 手办名称（单据生成时的快照） */
  productName: string
  /** 货号（单据生成时的快照） */
  productCode?: string | null
  /** 本行货架 ID（一张单的货可以分布在多个货架） */
  shelfId?: number | null
  /** 本行货架编号，如 01-4 */
  shelfCode?: string | null
  quantity: number
  /** 入库单价；出库时是后端按库位均价结转的成本单价，前端不用传 */
  unitPrice?: number | null
  /** 小计金额，后端计算 */
  amount?: number
  remark?: string | null
  sortNo?: number
}

export interface InboundOrder {
  id: number
  inboundNo: string
  /** IN 入库 / OUT 出库 */
  direction: StockDirectionCode
  directionText?: string
  inboundType: string
  inboundTypeText?: string
  warehouseId: number
  warehouseCode?: string
  warehouseName?: string
  shelfId?: number | null
  /** 货架编号：单货架给编号，多货架给「01-3 等 2 个货架」 */
  shelfCode?: string | null
  /** 本单涉及的货架数量 */
  shelfCount?: number
  /** 供应商名称快照；出库恒为 null */
  supplier?: string | null
  /** 供应商目录 ID，为空表示历史自由文本或未关联 */
  supplierId?: number | null
  status: InboundStatusCode
  statusText?: string
  totalQuantity: number
  totalAmount: number
  /** 明细行数（几款手办） */
  itemCount?: number
  /** 手办摘要，如「初音未来 雪未来 等 3 款」 */
  productSummary?: string
  inboundTime?: string
  operator?: string | null
  remark?: string | null
  /** 来源转储单 ID：不为空说明这行是转储自动生成的台账，只能到转储页作废 */
  transferId?: number | null
  createTime?: string
  updateTime?: string
  /** 手办明细，仅详情接口返回 */
  items?: InboundItem[]
}

export interface InboundQueryParams {
  page?: number
  size?: number
  /** 关键字，匹配单号 / 供应商 / 经办人 / 手办名称 */
  keyword?: string
  /** IN 只看入库 / OUT 只看出库，不传看全部 */
  direction?: string
  warehouseId?: number
  status?: string
  inboundType?: string
  /** yyyy-MM-dd */
  startDate?: string
  /** yyyy-MM-dd */
  endDate?: string
}

export interface InboundItemParams {
  productId: number
  /** 本行货架 ID；同一款手办可以从不同货架各提一行 */
  shelfId?: number | null
  quantity: number
  /** 入库必填；出库不传，后端按库位均价结转成本 */
  unitPrice?: number | null
  remark?: string
}

export interface InboundSaveParams {
  /** 留空由后端按方向自动生成：入库 RK…、出库 CK… */
  inboundNo?: string
  direction: StockDirectionCode
  inboundType: string
  warehouseId: number
  /** 表头货架：整单同货架时的快捷写法，正常以明细行的 shelfId 为准 */
  shelfId?: number | null
  /** 供应商目录 ID；传了以后端目录里的名称为准，覆盖 supplier 文本 */
  supplierId?: number | null
  /** 供应商名称（不传 supplierId 时生效，兼容手工填写） */
  supplier?: string
  /** yyyy-MM-dd HH:mm:ss */
  inboundTime?: string
  operator?: string
  remark?: string
  items: InboundItemParams[]
}

export interface InboundSummary {
  /** 待入库单数（全量，仅入库方向的草稿） */
  pendingCount: number
  /** 本月已入库单数 */
  monthOrderCount: number
  /** 本月已入库件数 */
  monthQuantity: number
  /** 本月已入库金额 */
  monthAmount: number
  /** 本月已出库单数 */
  monthOutboundCount: number
  /** 本月已出库件数 */
  monthOutboundQuantity: number
  /** 本月已出库成本（按库位加权均价结转，不是售价） */
  monthOutboundAmount: number
}

export interface DictOption {
  code: string
  label: string
}

export interface InboundDicts {
  directions: DictOption[]
  /** 入库类型 P/R/T/O */
  types: DictOption[]
  /** 出库类型 S/D/U/A（不含转储自动生成的 T） */
  outboundTypes: DictOption[]
  statuses: DictOption[]
  outboundStatuses: DictOption[]
}

export const pageInboundsApi = (params: InboundQueryParams) =>
  request<PageResult<InboundOrder>>({ url: '/inbound/page', method: 'get', params })

export const getInboundApi = (id: number) =>
  request<InboundOrder>({ url: `/inbound/${id}`, method: 'get' })

export const getInboundSummaryApi = () =>
  request<InboundSummary>({ url: '/inbound/summary', method: 'get' })

export const getInboundDictsApi = () =>
  request<InboundDicts>({ url: '/inbound/dicts', method: 'get' })

export const createInboundApi = (data: InboundSaveParams) =>
  request<number>({ url: '/inbound', method: 'post', data })

export const updateInboundApi = (id: number, data: InboundSaveParams) =>
  request<void>({ url: `/inbound/${id}`, method: 'put', data })

export const deleteInboundApi = (id: number) =>
  request<void>({ url: `/inbound/${id}`, method: 'delete' })

export const confirmInboundApi = (id: number) =>
  request<void>({ url: `/inbound/${id}/confirm`, method: 'put' })

export const cancelInboundApi = (id: number) =>
  request<void>({ url: `/inbound/${id}/cancel`, method: 'put' })
