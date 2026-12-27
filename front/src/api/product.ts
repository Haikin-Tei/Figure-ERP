import request from './request'

/** 分页返回结构，与后端 PageResult 对应 */
export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
  pages: number
}

/* ---------------- 手办商品 ---------------- */

export interface FigureProduct {
  id: number
  name: string
  /** SKU 唯一编码，系统自动生成（FP000001 起），手填不可重复 */
  code?: string | null
  /** 品类条形码（EAN/UPC），可空 */
  barcode?: string | null
  /** 厂商 ID（厂商目录），为空表示未关联 */
  manufacturerId?: number | null
  /** 品牌 / 厂商名称，已关联时取厂商目录当前名称 */
  brand?: string | null
  /** 厂商 Logo，已关联时返回 */
  manufacturerLogo?: string | null
  series?: string | null
  characterName?: string | null
  /** ACG 作品 ID（来自「作品目录及维护」），为空表示未关联 */
  workId?: number | null
  /** 作品名称，已关联时取作品目录当前名称；作品被删除后为空 */
  workName?: string | null
  /** 作品类型文案，如「动漫」「游戏」 */
  workTypeText?: string | null
  material?: string | null
  lengthCm?: number | null
  widthCm?: number | null
  heightCm?: number | null
  /** 带盒重量（g），含包装盒 */
  weightWithBox: number
  /** 商品图片 URL 列表，3~4 张 */
  images: string[]
  /** 规格文案：长×宽×高 cm / 带盒 xxx g */
  specLabel?: string
  remark?: string | null
  status: number
  /** 建议零售价（元），可空；录单选择商品时带出为单价，成交单价低于它需审批 */
  retailPrice?: number | null
  createTime?: string
  updateTime?: string
}

export interface FigureProductQueryParams {
  page?: number
  size?: number
  name?: string
  code?: string
  /** 条形码模糊搜索 */
  barcode?: string
  /** 厂商 ID，精确过滤 */
  manufacturerId?: number
  /** 品牌名称模糊，兼容未关联厂商的老数据 */
  brand?: string
  series?: string
  characterName?: string
  status?: number
}

export interface FigureProductSaveParams {
  name: string
  /** 留空时后端自动生成 FP000001 起的流水号 */
  code?: string
  /** 品类条形码，可空；传空字符串表示清空 */
  barcode?: string
  /** 厂商 ID；传了则品牌以厂商目录为准 */
  manufacturerId?: number | null
  /** 未选厂商时作为自由文本品牌保存 */
  brand?: string
  series?: string
  characterName?: string
  /** ACG 作品 ID（「作品目录及维护」下拉）；传 null 表示清空关联 */
  workId?: number | null
  material?: string
  lengthCm?: number
  widthCm?: number
  heightCm?: number
  /** 带盒重量（g） */
  weightWithBox: number
  /** 商品图片 URL 列表，3~4 张 */
  images: string[]
  status: number
  remark?: string
  /** 建议零售价（元），可空；用于录单带出单价与低价审批判定 */
  retailPrice?: number
}

export const pageProductsApi = (params: FigureProductQueryParams) =>
  request<PageResult<FigureProduct>>({ url: '/product/page', method: 'get', params })

export const getProductApi = (id: number) =>
  request<FigureProduct>({ url: `/product/${id}`, method: 'get' })

export const createProductApi = (data: FigureProductSaveParams) =>
  request<number>({ url: '/product', method: 'post', data })

export const updateProductApi = (id: number, data: FigureProductSaveParams) =>
  request<void>({ url: `/product/${id}`, method: 'put', data })

export const deleteProductApi = (id: number) =>
  request<void>({ url: `/product/${id}`, method: 'delete' })

export const updateProductStatusApi = (id: number, status: number) =>
  request<void>({ url: `/product/${id}/status`, method: 'put', params: { status } })
