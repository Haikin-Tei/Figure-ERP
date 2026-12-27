import {
  ShoppingBag,
  Document,
  Setting,
  UserFilled,
  Van,
  Goods,
  Reading,
  RefreshLeft,
  CreditCard,
  Ticket
} from '@element-plus/icons-vue'
import type { UserInfo } from '@/api/auth'
import {
  canMaintainCoupon,
  canMaintainPrepaidOrder,
  canMaintainPrepaidTemplate,
  canMaintainRecycle,
  canMaintainSalesOrder
} from '@/utils/role'

// 定义菜单项的通用类型接口
export interface MenuItem {
  title: string
  index: string
  icon?: any // 图标组件
  children?: MenuItem[] // 子菜单（支持无限嵌套）
  /**
   * 只有这些角色能看到这一项（角色编码，与后端 UserRole 一致）。
   * 不填 = 所有登录用户可见。父级菜单在子项全被过滤掉时会自动隐藏。
   */
  roles?: string[]
  /**
   * 自定义可见性判断（与 roles 同时存在时两者都要满足）。
   * <p>用于「销售岗或主管级」这类无法只靠角色名单表达的情况，与后端权限判定同源。
   */
  when?: (user?: UserInfo | null) => boolean
}

/**
 * 侧边栏菜单配置
 * 这里的 index 必须和 router/index.ts 中的 path 完全一致
 */
export const menuData: MenuItem[] = [
  {
    title: '库存管理',
    icon: ShoppingBag,
    index: '1',
    children: [
      { title: '手办库存列表', index: '/stock/figure' },
      { title: '出入库记录', index: '/stock/record' },
      { title: '转储', index: '/stock/transfer' },
      {
        title: '仓库设置',
        index: '1-3',
        children: [
          { title: '库位管理', index: '/stock/location'},
          { title: '货架管理', index: '/stock/shelves' }
        ]
      }
    ]
  },
  {
    title: '物流管理',
    icon: Van,
    index: '2',
    children: [
      // 物流单查询对所有登录用户开放：客服、销售都要能查包裹到哪了
      { title: '物流单列表', index: '/logistics/orders' },
      // 价格维护改成审批制：只有物流专员 / 物流主管 / 管理员 / 总经理能进
      {
        title: '物流价格维护',
        index: '/logistics/price',
        roles: ['LOGISTICS_STAFF', 'LOGISTICS_MANAGER', 'ADMIN', 'GM']
      },
      // 价格查询是销售报价、客服核对的日常入口，保持对所有登录用户开放
      { title: '物流价格查询', index: '/logistics/query' }
    ]
  },
  {
    title: '订单管理',
    icon: Document,
    index: '3',
    children: [
      { title: '所有订单', index: '/order/list' },
      // 独立录单页：只有销售岗 + 主管级可见；只读角色看菜单里不应出现
      { title: '创建常规销售订单', index: '/order/create', when: canMaintainSalesOrder },
      // 拍卖订单：直播间一口价拍卖（多为二手拍品）；查询全员可见，录单页与销售订单同一写权限口径
      { title: '拍卖订单', index: '/order/auction/list' },
      { title: '新增拍卖订单', index: '/order/auction/create', when: canMaintainSalesOrder },
      // 预售订单：新货预售（定金 + 尾款，交期不定）；口径同上
      { title: '预售订单', index: '/order/presale/list' },
      { title: '新增预售订单', index: '/order/presale/create', when: canMaintainSalesOrder }
    ]
  },
  {
    title: '回收系统',
    icon: RefreshLeft,
    index: '8',
    children: [
      // 回收单查询对所有登录用户开放（客服也要能从列表里看客户寄的货到没到）
      { title: '二手商品回收列表', index: '/recycle/list' },
      // 独立建单页：只有销售岗 + 主管级可见，与后端 requireWriter 同源
      { title: '新增回收单', index: '/recycle/create', when: canMaintainRecycle }
    ]
  },
  {
    title: '储值卡充值',
    icon: CreditCard,
    index: '9',
    children: [
      // 模板查询 / 购买记录对所有登录用户开放（客服也要能核对客户卡状态）
      { title: '储值卡模板列表', index: '/prepaid/template/list' },
      // 模板属于营销规则：新建 / 编辑限主管级及以上，与后端 requireManager 同源
      { title: '新增储值卡模板', index: '/prepaid/template/create', when: canMaintainPrepaidTemplate },
      { title: '储值卡购买记录', index: '/prepaid/order/list' },
      // 售卡：销售岗 + 主管级及以上，与后端 requireWriter 同源
      { title: '客户购买储值卡', index: '/prepaid/order/create', when: canMaintainPrepaidOrder },
      // 售后（消费登记 / 退货回退 / 退卡结算）：与售卡同一写权限口径
      { title: '储值卡售后', index: '/prepaid/aftersale', when: canMaintainPrepaidOrder }
    ]
  },
  {
    title: '优惠管理',
    icon: Ticket,
    index: '10',
    children: [
      // 创建优惠券并配置发放对象：券规则 + 批量发券，限主管级及以上（与后端 CouponService 同源）
      { title: '创建优惠券', index: '/promo/coupon/create', when: canMaintainCoupon },
      // 优惠券列表：查看历史发券与核销情况；查询全员开放，核销 / 作废按角色在页面内控制
      { title: '优惠券列表', index: '/promo/coupon/list' }
    ]
  },
  {
    title: '员工权限管理',
    icon: UserFilled,
    index: '4',
    children: [
      { title: '员工列表', index: '/staff/list' },
      { title: '员工维护', index: '/staff/maintain' },
      { title: '员工考勤记录', index: '/staff/attendance' },
      { title: '员工请假申请', index: '/staff/leave' },
      { title: '员工加班申请', index: '/staff/overtime' }
    ]
  },
  {
    title: '系统设置',
    icon: Setting,
    index: '5',
    children: [{ title: '操作日志', index: '/system/logs' }]
  },
  {
    title: '商品维护',
    icon: Goods,
    index: '6',
    children: [
      { title: '商品列表', index: '/product/list' }
    ]
  },
  {
    title: '目录维护',
    icon: Reading,
    index: '7',
    children: [
      { title: '作品目录及维护', index: '/acg/catalog' },
      { title: '供应商目录维护', index: '/acg/supplier' },
      { title: '大客户目录维护', index: '/acg/key-customer' },
      { title: '厂商目录维护', index: '/acg/manufacturer' }
    ]
  }
]
