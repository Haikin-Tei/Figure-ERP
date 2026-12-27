import type { UserInfo } from '@/api/auth'

/**
 * 角色权限层级，与后端 UserRole.LEVEL_* 一一对应：
 *   3 管理级（管理员 / 总经理）→ 可维护员工账号 + 全部业务
 *   2 主管级（各部门主管）    → 可维护业务数据
 *   1 执行级（各部门专员）    → 只读业务数据
 */
export const ROLE_LEVEL_ADMIN = 3
export const ROLE_LEVEL_MANAGER = 2

/** 旧账号 / 老令牌没有 roleLevel 时的兜底映射 */
const FALLBACK_LEVEL: Record<string, number> = {
  ADMIN: ROLE_LEVEL_ADMIN,
  GM: ROLE_LEVEL_ADMIN,
  MANAGER: ROLE_LEVEL_MANAGER
}

/** 当前用户角色的权限层级；取不到用户信息时按最低权限处理 */
export function roleLevel(user?: UserInfo | null): number {
  if (!user) return 1
  if (typeof user.roleLevel === 'number') return user.roleLevel
  return FALLBACK_LEVEL[user.role ?? ''] ?? 1
}

/** 主管级及以上：可以新增 / 编辑 / 删除业务数据 */
export function canManageBusiness(user?: UserInfo | null): boolean {
  return roleLevel(user) >= ROLE_LEVEL_MANAGER
}

/** 管理级：可以维护员工账号 */
export function isAdminRole(user?: UserInfo | null): boolean {
  return roleLevel(user) >= ROLE_LEVEL_ADMIN
}

/* ---------------- 物流价格维护 ---------------- */

/**
 * 能进「物流价格维护」的角色：物流专员、物流主管、管理员、总经理。
 * <p>
 * 这里按**角色编码**精确匹配，不按层级：物流专员是执行级（level 1），
 * 但他正是价格变更的发起人；反过来，其他部门的主管同样是 level 2，
 * 却不该看到物流的价目表。用层级判断两头都不对。
 * <p>
 * 与后端 {@code LogisticsPriceChangeService#requireMaintainer} 保持一致。
 */
export const LOGISTICS_PRICE_ROLES = ['LOGISTICS_STAFF', 'LOGISTICS_MANAGER', 'ADMIN', 'GM']

/** 能否进入物流价格维护页 / 看到它的菜单 */
export function canMaintainLogisticsPrice(user?: UserInfo | null): boolean {
  return LOGISTICS_PRICE_ROLES.includes(user?.role ?? '')
}

/** 是否物流岗（专员 / 主管）—— 「我提交的变更」这类入口按它判断 */
export function isLogisticsRole(user?: UserInfo | null): boolean {
  return ['LOGISTICS_STAFF', 'LOGISTICS_MANAGER'].includes(user?.role ?? '')
}

/* ---------------- 物流单列表 ---------------- */

/**
 * 能维护物流单（新增 / 编辑 / 发货 / 到达 / 取消 / 删除）的角色。
 * <p>
 * 与价格维护同一组人：物流专员负责录单发货，物流主管复核，管理级兜底。
 * 查询对所有登录用户开放，所以菜单本身不设角色限制，只在页面内控制操作按钮。
 * <p>
 * 与后端 {@code LogisticsOrderService#requireOperator} 保持一致。
 */
export const LOGISTICS_ORDER_ROLES = ['LOGISTICS_STAFF', 'LOGISTICS_MANAGER', 'ADMIN', 'GM']

/** 能否维护物流单：决定页面上「新增 / 编辑 / 状态操作」按钮是否显示 */
export function canMaintainLogisticsOrder(user?: UserInfo | null): boolean {
  return LOGISTICS_ORDER_ROLES.includes(user?.role ?? '')
}

/**
 * 能否对「转储中」的转储单点击「完成转储」（真正搬库存并生成台账）。
 * <p>与后端 {@code TransferService#complete} 同源：物流岗（物流专员 / 物流主管）
 * 或管理级（管理员 / 总经理）。新建 / 审核 / 作废仍按主管级及以上判断。
 */
export function canCompleteTransfer(user?: UserInfo | null): boolean {
  return isLogisticsRole(user) || isAdminRole(user)
}

/* ---------------- 销售订单 ---------------- */

/**
 * 销售岗：销售专员 / 销售主管。
 * <p>销售专员是执行级（level 1），但录单、发货本来就是他的日常，
 * 所以按**角色编码**放行，不能用 {@link canManageBusiness} 一刀切挡在门外。
 */
export const SALES_ORDER_ROLES = ['SALES_STAFF', 'SALES_MANAGER']

/** 是否销售岗 */
export function isSalesRole(user?: UserInfo | null): boolean {
  return SALES_ORDER_ROLES.includes(user?.role ?? '')
}

/**
 * 能否维护销售订单（新增 / 编辑 / 状态流转 / 删除）。
 * <p>与后端 {@code SalesOrderService#requireWriter} 保持一致：销售岗 + 主管级及以上。
 * 查询对所有登录用户开放，所以菜单不设角色限制，只在页面内控制操作按钮。
 */
export function canMaintainSalesOrder(user?: UserInfo | null): boolean {
  return isSalesRole(user) || canManageBusiness(user)
}

/* ---------------- 回收系统（二手商品回收列表） ---------------- */

/**
 * 能否维护回收单（新增 / 编辑 / 确认收货 / 验货收购或退回 / 取消 / 删除）。
 * <p>与后端 {@code RecycleOrderService#requireWriter} 保持一致：销售岗 + 主管级及以上。
 * 回收单多由销售在微信里和客户谈下来再录单，所以不能只按层级判断 ——
 * 销售专员是执行级（level 1），但录回收单正是他的日常。
 * <p>查询对所有登录用户开放，所以「二手商品回收列表」菜单不设限制；
 * 只有「新增回收单」菜单项与路由按它拦。
 */
export function canMaintainRecycle(user?: UserInfo | null): boolean {
  return isSalesRole(user) || canManageBusiness(user)
}

/* ---------------- 储值卡充值 ---------------- */

/**
 * 能否维护储值卡模板（新建 / 编辑 / 启用停用 / 删除）。
 * <p>与后端 {@code PrepaidCardTemplateService#requireManager} 同源：只限主管级及以上 ——
 * 充值送多少、有效期多久属于营销规则，销售专员只读、售卡时只能选启用中的模板。
 * 查询对所有登录用户开放，所以「储值卡模板列表」菜单不设限制，只拦新建模板页。
 */
export function canMaintainPrepaidTemplate(user?: UserInfo | null): boolean {
  return canManageBusiness(user)
}

/**
 * 能否维护售卡订单与售后（客户购买储值卡 / 申请一次延期 / 作废 / 删除 / 消费登记 / 退货回退 / 退卡）。
 * <p>与后端 {@code PrepaidCardOrderService#requireWriter} 同源：销售岗 + 主管级及以上。
 * 售卡是销售岗的日常；查询（购买记录）对所有登录用户开放。
 */
export function canMaintainPrepaidOrder(user?: UserInfo | null): boolean {
  return isSalesRole(user) || canManageBusiness(user)
}

/* ---------------- 优惠管理（优惠券） ---------------- */

/**
 * 能否创建并发放 / 作废优惠券（「创建优惠券」菜单与页面）。
 * <p>与后端 {@code CouponService} 的 requireManager 同源：券面规则与批量发券属于营销规则，
 * 限主管级及以上；销售专员可以查看券列表并核销，但不能自建券规则。
 * 查询（优惠券列表）对所有登录用户开放。
 */
export function canMaintainCoupon(user?: UserInfo | null): boolean {
  return canManageBusiness(user)
}

/**
 * 能否核销优惠券（列表中「核销」按钮）。
 * <p>与后端 {@code CouponService#canRedeem} 同源：销售岗（销售专员 / 销售主管）或主管级及以上。
 */
export function canRedeemCoupon(user?: UserInfo | null): boolean {
  return isSalesRole(user) || canManageBusiness(user)
}

/* ---------------- 员工隐私信息 / 变更单 ---------------- */

/** 人事岗：人事主管 + 人事专员，可看员工隐私栏（身份证号掩码） */
export function isHrRole(user?: UserInfo | null): boolean {
  return ['HR_MANAGER', 'HR_STAFF'].includes(user?.role ?? '')
}

/** 人事主管：可直接编辑员工档案，并审批专员提交的变更单 */
export function isHrManagerRole(user?: UserInfo | null): boolean {
  return user?.role === 'HR_MANAGER'
}

/** 人事专员：不能直接改员工档案，只能提交变更单 */
export function isHrStaffRole(user?: UserInfo | null): boolean {
  return user?.role === 'HR_STAFF'
}

/** 能否查看隐私栏：管理级 + 人事岗（其他角色后端不下发这些字段） */
export function canViewUserPrivacy(user?: UserInfo | null): boolean {
  return isAdminRole(user) || isHrRole(user)
}

/** 能否直接编辑员工：管理级 + 人事主管 */
export function canEditUserDirect(user?: UserInfo | null): boolean {
  return isAdminRole(user) || isHrManagerRole(user)
}

/** 能否查看「员工信息变更单」入口 */
export function canViewUserChanges(user?: UserInfo | null): boolean {
  return isAdminRole(user) || isHrRole(user)
}

/* ---------------- 首页归属 ---------------- */

/**
 * 「数据概览」是经营数据看板（库存、入库、订单、销售额），
 * 只有看这些指标的角色才把它当首页：总经理、销售经理。
 * 其他人的首页是「工作台」（今日工作计划 + 待办事项）。
 */
export const DASHBOARD_HOME_ROLES = ['GM', 'SALES_MANAGER']

/**
 * 可以把「数据概览」当首页的角色。
 * <p>注意这里只认具体的角色编码，不按 level 判断：
 * 财务/物流/人事主管同样是主管级，但他们的首页应该是自己的待办，而不是销售看板。
 */
export function isDashboardHome(user?: UserInfo | null): boolean {
  return DASHBOARD_HOME_ROLES.includes(user?.role ?? '')
}

/**
 * 能看到「数据概览」这个页面（左侧菜单入口 + 直接访问 /dashboard）。
 * <p>比「当首页」宽一点：管理员也保留入口，方便核对数据、验收功能；
 * 想让管理员也看不到，把 ADMIN 从下面的判断里去掉即可。
 */
export function canViewDashboard(user?: UserInfo | null): boolean {
  return isDashboardHome(user) || user?.role === 'ADMIN'
}

/** 登录后应该落到哪个首页 */
export function homePathFor(user?: UserInfo | null): string {
  return isDashboardHome(user) ? '/dashboard' : '/home'
}
