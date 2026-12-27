import request from './request'
import type { PageResult } from './warehouse'

/* ---------------- 库存（库存管理 → 手办库存列表） ---------------- */

/** 库存列表行：一款手办的库存汇总，可能散布在多个库位 */
export interface StockItem {
  productId: number
  productName: string
  productCode?: string | null
  brand?: string | null
  /** 首图 URL，商品已下架时为空 */
  imageUrl?: string | null
  /** 商品是否已逻辑删除（下架） */
  productDeleted?: boolean
  /** 1 在售 / 0 停用，已下架时为 null */
  productStatus?: number | null
  /** 在售 / 已停用 / 已下架 */
  productStatusText?: string
  /** 在库件数合计 */
  totalQuantity: number
  /** 库存金额合计 */
  totalAmount: number
  /** 加权平均成本单价 */
  avgCost: number
  /** 分布在几个库位 */
  locationCount: number
  lastInboundTime?: string | null
  /** 在库时间（天）= 今天 − 最近入库时间；入库时间为空时为 null */
  inStockDays?: number | null
}

/** 库位明细：某款手办在某个仓库 / 货架上具体有多少件 */
export interface StockLocation {
  id: number
  warehouseId: number
  warehouseCode?: string | null
  warehouseName?: string | null
  shelfId?: number | null
  shelfCode?: string | null
  shelfLocation?: string | null
  quantity: number
  avgCost: number
  amount: number
  lastInboundTime?: string | null
  /** 该库位在库时间（天）；入库时间为空时为 null */
  inStockDays?: number | null
}

/**
 * 某一库位上的库存行（手办 + 仓库/货架 + 在库件数 + 成本）。
 *
 * 与 StockLocation 的分工：StockLocation 是「已知手办，看它在哪些库位」，
 * StockRow 是「已知库位，看这里有哪些手办」。出库、转储的表单都用后者 ——
 * 先选库位，再从该库位实际有货的清单里挑，这样商品档案已下架（但货还在）
 * 的款式也能正常出库清仓。
 */
export interface StockRow {
  /** stock.id */
  id: number
  productId: number
  productName: string
  productCode?: string | null
  brand?: string | null
  warehouseId: number
  warehouseName?: string | null
  shelfId?: number | null
  shelfCode?: string | null
  /** 在库件数（可出库上限） */
  quantity: number
  /** 加权平均成本，出库 / 转储按这个结转 */
  avgCost: number
  amount: number
  /** 商品档案已下架，但库存还在 */
  productOffline?: boolean
}

export interface StockQueryParams {
  page?: number
  size?: number
  /** 关键字，匹配手办名称 / 货号 / 品牌 */
  keyword?: string
  warehouseId?: number
  /** QUANTITY 件数降序（默认）/ AMOUNT 金额降序 / RECENT 最近入库 / OLDEST 在库最久优先 / NAME 名称升序 */
  sortBy?: string
}

export interface StockSummary {
  /** 在库款式数 */
  skuCount: number
  /** 在库总件数 */
  totalQuantity: number
  /** 库存总金额 */
  totalAmount: number
  /** 涉及仓库数 */
  warehouseCount: number
  /** 占用库位数 */
  locationCount: number
}

export const pageStocksApi = (params: StockQueryParams) =>
  request<PageResult<StockItem>>({ url: '/stock/page', method: 'get', params })

export const getStockSummaryApi = () =>
  request<StockSummary>({ url: '/stock/summary', method: 'get' })

export const getStockLocationsApi = (productId: number) =>
  request<StockLocation[]>({ url: `/stock/${productId}/locations`, method: 'get' })

/**
 * 某库位上的库存行，出库 / 转储表单的明细下拉用。
 * 不传 shelfId 时返回该仓库下**全部货架**的库存（一行一个库位），
 * 不是只取「未指定货架」那一层——后端 StockService.rows 的注释为准。
 */
export const getStockRowsApi = (params: { warehouseId: number; shelfId?: number | null; keyword?: string }) =>
  request<StockRow[]>({ url: '/stock/rows', method: 'get', params })
