import request from './request'
import type { PageResult } from './warehouse'
import type { DictOption } from './inbound'

/* ---------------- 转储（库存管理 → 转储） ---------------- */

/**
 * 转储单：把某个库位上的货搬到另一个库位。
 * <p>
 * 典型用法是「上海库某款外箱破损 → 上海退货库」，或者「上海库 → 外地仓」。
 * v2.38 起走审批流：新建只生成「待审核」申请，不动库存；主管级及以上审核通过后进入
 * 「转储中」，由物流人员或管理员点击「转储完成」才真正扣减源库位、增加目标库位并生成台账；
 * 审核驳回进入「已驳回」。作废：转储中直接作废（不动库存），已转储则反向回滚两端库存。
 * <p>
 * 转储完成时会在「出入库记录」里自动生成两条只读台账（-OUT / -IN），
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
  /** W 待审核 / A 转储中 / C 已转储 / R 已驳回 / X 已作废 */
  status: 'W' | 'A' | 'C' | 'R' | 'X'
  statusText?: string
  totalQuantity: number
  /** 明细成本合计，按源库位均价结转 */
  totalCost: number
  itemCount?: number
  productSummary?: string
  transferTime?: string
  operator?: string | null
  remark?: string | null
  /** 审核人 ID（通过 / 驳回都记录），未审核为空 */
  approveUserId?: number | null
  /** 审核人姓名 */
  approveUserName?: string | null
  /** 审核时间 */
  approveTime?: string | null
  /** 审核意见 / 驳回原因 */
  approveRemark?: string | null
  /** 转储完成操作人 ID */
  completeUserId?: number | null
  /** 转储完成操作人姓名 */
  completeUserName?: string | null
  /** 转储完成时间（此时才变动库存） */
  completeTime?: string | null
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

export interface TransferApproveParams {
  /** true 通过（进入转储中）/ false 驳回（进入已驳回，remark 必填） */
  approved: boolean
  remark?: string
}

export interface TransferSummary {
  /** 转储单总数（全量，含待审核 / 转储中 / 已驳回 / 已作废） */
  totalCount: number
  /** 待审核单数（状态 W） */
  pendingCount: number
  /** 转储中单数（状态 A） */
  inTransitCount: number
  /** 本月已完成转储的单数（按完成时间） */
  monthCount: number
  /** 本月已完成转储的件数 */
  monthQuantity: number
  /** 本月已完成转储的成本 */
  monthCost: number
}

export interface TransferDicts {
  /** W 待审核 / A 转储中 / C 已转储 / R 已驳回 / X 已作废 */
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

/** 新建转储申请：落待审核，不动库存 */
export const createTransferApi = (data: TransferSaveParams) =>
  request<number>({ url: '/transfer', method: 'post', data })

/** 审核（主管级及以上）：通过 → 转储中 / 驳回 → 已驳回（驳回必填原因） */
export const approveTransferApi = (id: number, data: TransferApproveParams) =>
  request<void>({ url: `/transfer/${id}/approve`, method: 'put', data })

/** 转储完成（物流岗或管理级）：扣减源库位、增加目标库位并生成两条台账 */
export const completeTransferApi = (id: number) =>
  request<void>({ url: `/transfer/${id}/complete`, method: 'put' })

/** 作废：转储中直接作废（不动库存）；已转储则两端库存反向回滚、台账两条置为已作废 */
export const cancelTransferApi = (id: number) =>
  request<void>({ url: `/transfer/${id}/cancel`, method: 'put' })
