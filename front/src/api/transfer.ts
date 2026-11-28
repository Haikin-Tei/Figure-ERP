import request from './request'
import type { PageResult } from './warehouse'
import type { DictOption } from './inbound'

/* ---------------- 转储（库存管理 → 转储） ---------------- */

/**
 * 转储单：把某个库位上的货搬到另一个库位。
 * <p>
 * 典型用法是「上海库某款外箱破损 → 上海退货库」，或者「上海库 → 外地仓」。
 * 一步生效，没有草稿态：保存时就校验源库位库存并把两端库存改掉，
 * 填错了只能作废（作废会把两端反向回滚）。
 * <p>
 * 转储会在「出入库记录」里自动生成两条只读台账（-OUT / -IN），
 * 那两条不能单独删改，作废要从转储页作废整张单。
 */

export interface TransferItem {
  id?: number
  productId: number
  /** 手办名称（转储时的快照） */
  productName: string
  productCode?: string | null
  quantity: number
  /** 结转单位成本（源库位加权均价），后端计算 */
  unitCost?: number
  amount?: number
  remark?: string | null
  sortNo?: number
}

export interface TransferOrder {
  id: number
  transferNo: string
  fromWarehouseId: number
  fromWarehouseName?: string | null
  fromWarehouseCode?: string | null
  fromShelfId?: number | null
  fromShelfCode?: string | null
  toWarehouseId: number
  toWarehouseName?: string | null
  toWarehouseCode?: string | null
  toShelfId?: number | null
  toShelfCode?: string | null
  /** C 已转储 / X 已作废 */
  status: 'C' | 'X'
  statusText?: string
  totalQuantity: number
  /** 明细成本合计，按源库位均价结转 */
  totalCost: number
  itemCount?: number
  productSummary?: string
  transferTime?: string
  operator?: string | null
  remark?: string | null
  createTime?: string
  updateTime?: string
  /** 明细，仅详情接口返回 */
  items?: TransferItem[]
}

export interface TransferQueryParams {
  page?: number
  size?: number
  /** 关键字，匹配转储单号 / 经办人 / 备注 / 手办名称 */
  keyword?: string
  fromWarehouseId?: number
  toWarehouseId?: number
  status?: string
  /** yyyy-MM-dd */
  startDate?: string
  /** yyyy-MM-dd */
  endDate?: string
}

export interface TransferItemParams {
  productId: number
  quantity: number
  remark?: string
}

export interface TransferSaveParams {
  /** 留空自动生成，如 ZZ202611100001 */
  transferNo?: string
  fromWarehouseId: number
  fromShelfId?: number | null
  toWarehouseId: number
  toShelfId?: number | null
  /** yyyy-MM-dd HH:mm:ss */
  transferTime?: string
  operator?: string
  remark?: string
  items: TransferItemParams[]
}

export interface TransferSummary {
  /** 转储单总数（全量，含已作废） */
  totalCount: number
  /** 本月已转储单数 */
  monthCount: number
  /** 本月已转储件数 */
  monthQuantity: number
  /** 本月已转储成本 */
  monthCost: number
}

export interface TransferDicts {
  statuses: DictOption[]
}

export const pageTransfersApi = (params: TransferQueryParams) =>
  request<PageResult<TransferOrder>>({ url: '/transfer/page', method: 'get', params })

export const getTransferApi = (id: number) =>
  request<TransferOrder>({ url: `/transfer/${id}`, method: 'get' })

export const getTransferSummaryApi = () =>
  request<TransferSummary>({ url: '/transfer/summary', method: 'get' })

export const getTransferDictsApi = () =>
  request<TransferDicts>({ url: '/transfer/dicts', method: 'get' })

export const createTransferApi = (data: TransferSaveParams) =>
  request<number>({ url: '/transfer', method: 'post', data })

/** 作废：两端库存反向回滚，台账两条一并置为已作废 */
export const cancelTransferApi = (id: number) =>
  request<void>({ url: `/transfer/${id}/cancel`, method: 'put' })
