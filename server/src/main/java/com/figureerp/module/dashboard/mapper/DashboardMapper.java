package com.figureerp.module.dashboard.mapper;

import com.figureerp.module.dashboard.vo.DashboardOpsVO;
import com.figureerp.module.dashboard.vo.DashboardSummaryVO;
import com.figureerp.module.dashboard.vo.InboundTrendPointVO;
import com.figureerp.module.dashboard.vo.RecentInboundVO;
import com.figureerp.module.dashboard.vo.RecentOrderVO;
import com.figureerp.module.dashboard.vo.StockDistributionItemVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据概览聚合查询 Mapper。
 * <p>
 * 全部是只读统计 SQL，<b>直接读表并显式带 {@code deleted = 0}</b>（自定义 SQL 不会被
 * MyBatis-Plus 的逻辑删除改写）。口径统一在这里写清楚，Service 只做补零、拼文案与权限校验：
 * <ul>
 *   <li>库存：{@code stock} 未删除记录；库存成本 / 件数含全部行，SKU 款数只算有货的；</li>
 *   <li>入库：{@code inbound_order} 入库方向（IN）且已入库（C）；今日按 {@code inbound_time} 落在当天；</li>
 *   <li>出库 / 入库趋势：已完成（C）且排除调拨（{@code inbound_type = T}），按业务时间分天汇总；</li>
 *   <li>销售：{@code sales_order} 未删除，销售额 / 订单数排除已取消（X）；待发货只算状态 P；</li>
 *   <li>储值卡：有效 = 未作废、未退卡（status = A）且未过期（到期时间为空 = 长期有效）；</li>
 *   <li>回收：待处理 = 待收货（P）+ 待验货（R）。</li>
 * </ul>
 */
@Mapper
public interface DashboardMapper {

    /**
     * 核心指标：库存 / 今日入库 / 待发货 / 本月销售。
     *
     * @param todayStart     今天 00:00:00
     * @param tomorrowStart  明天 00:00:00（用半开区间避免漏掉当天 23:59 的单）
     * @param monthStart     本月 1 日 00:00:00
     * @param nextMonthStart 下月 1 日 00:00:00
     */
    @Select("""
            SELECT
                (SELECT COALESCE(SUM(quantity), 0) FROM stock WHERE deleted = 0) AS stockQuantity,
                (SELECT COUNT(DISTINCT product_id) FROM stock WHERE deleted = 0 AND quantity > 0) AS stockSkuCount,
                (SELECT COALESCE(SUM(total_cost), 0) FROM stock WHERE deleted = 0) AS stockCost,
                (SELECT COALESCE(SUM(total_quantity), 0) FROM inbound_order
                  WHERE deleted = 0 AND direction = 'IN' AND status = 'C'
                    AND inbound_time >= #{todayStart} AND inbound_time < #{tomorrowStart}) AS todayInboundQuantity,
                (SELECT COUNT(*) FROM inbound_order
                  WHERE deleted = 0 AND direction = 'IN' AND status = 'C'
                    AND inbound_time >= #{todayStart} AND inbound_time < #{tomorrowStart}) AS todayInboundCount,
                (SELECT COUNT(*) FROM sales_order
                  WHERE deleted = 0 AND status = 'P') AS pendingShipCount,
                (SELECT COALESCE(SUM(pay_amount), 0) FROM sales_order
                  WHERE deleted = 0 AND status = 'P') AS pendingShipAmount,
                (SELECT COUNT(*) FROM sales_order
                  WHERE deleted = 0 AND status IN ('P', 'S', 'D')
                    AND order_time >= #{monthStart} AND order_time < #{nextMonthStart}) AS monthSalesCount,
                (SELECT COALESCE(SUM(total_quantity), 0) FROM sales_order
                  WHERE deleted = 0 AND status IN ('P', 'S', 'D')
                    AND order_time >= #{monthStart} AND order_time < #{nextMonthStart}) AS monthSalesQuantity,
                (SELECT COALESCE(SUM(pay_amount), 0) FROM sales_order
                  WHERE deleted = 0 AND status IN ('P', 'S', 'D')
                    AND order_time >= #{monthStart} AND order_time < #{nextMonthStart}) AS monthSalesAmount
            """)
    DashboardSummaryVO summary(@Param("todayStart") LocalDateTime todayStart,
                               @Param("tomorrowStart") LocalDateTime tomorrowStart,
                               @Param("monthStart") LocalDateTime monthStart,
                               @Param("nextMonthStart") LocalDateTime nextMonthStart);

    /**
     * 运营速览：待入库单 / 待处理回收单 / 有效储值卡与余额 / 维护中大客户 / 在售商品。
     *
     * @param now 当前时间，用于判断储值卡是否过期（长期卡 expire_time 为空，永不过期）
     */
    @Select("""
            SELECT
                (SELECT COUNT(*) FROM inbound_order
                  WHERE deleted = 0 AND direction = 'IN' AND status = 'D') AS pendingInboundCount,
                (SELECT COUNT(*) FROM recycle_order
                  WHERE deleted = 0 AND status IN ('P', 'R')) AS pendingRecycleCount,
                (SELECT COUNT(*) FROM prepaid_card_order
                  WHERE deleted = 0 AND status = 'A'
                    AND (expire_time IS NULL OR expire_time > #{now})) AS activePrepaidCount,
                (SELECT COALESCE(SUM(pay_amount + bonus_amount - consumed_amount + returned_amount), 0)
                   FROM prepaid_card_order
                  WHERE deleted = 0 AND status = 'A'
                    AND (expire_time IS NULL OR expire_time > #{now})) AS prepaidBalance,
                (SELECT COUNT(*) FROM key_customer
                  WHERE deleted = 0 AND status = 1) AS customerCount,
                (SELECT COUNT(*) FROM figure_product
                  WHERE deleted = 0 AND status = 1) AS productCount
            """)
    DashboardOpsVO ops(@Param("now") LocalDateTime now);

    /**
     * 出入库趋势：按业务时间（{@code inbound_time}）分天汇总已完成单，排除转储调拨（T）。
     * <p>
     * 只返回有业务发生的日期，没有数据的天由 Service 补 0（保证横轴连续）。
     */
    @Select("""
            SELECT DATE_FORMAT(inbound_time, '%Y-%m-%d') AS `date`,
                   COALESCE(SUM(CASE WHEN direction = 'IN' THEN total_quantity ELSE 0 END), 0) AS inboundQuantity,
                   COALESCE(SUM(CASE WHEN direction = 'OUT' THEN total_quantity ELSE 0 END), 0) AS outboundQuantity,
                   COALESCE(SUM(CASE WHEN direction = 'IN' THEN 1 ELSE 0 END), 0) AS inboundCount,
                   COALESCE(SUM(CASE WHEN direction = 'OUT' THEN 1 ELSE 0 END), 0) AS outboundCount
            FROM inbound_order
            WHERE deleted = 0
              AND status = 'C'
              AND inbound_type <> 'T'
              AND inbound_time >= #{start}
              AND inbound_time < #{end}
            GROUP BY DATE_FORMAT(inbound_time, '%Y-%m-%d')
            ORDER BY `date`
            """)
    List<InboundTrendPointVO> inboundTrend(@Param("start") LocalDateTime start,
                                           @Param("end") LocalDateTime end);

    /** 库存品牌分布：按件数降序；品牌为空的库存行归到「未填写品牌」 */
    @Select("""
            SELECT COALESCE(NULLIF(TRIM(brand), ''), '未填写品牌') AS name,
                   COALESCE(SUM(quantity), 0) AS quantity,
                   COALESCE(SUM(total_cost), 0) AS cost,
                   COUNT(DISTINCT product_id) AS skuCount
            FROM stock
            WHERE deleted = 0 AND quantity > 0
            GROUP BY COALESCE(NULLIF(TRIM(brand), ''), '未填写品牌')
            ORDER BY quantity DESC, cost DESC
            """)
    List<StockDistributionItemVO> stockByBrand();

    /** 库存仓库分布：按件数降序；仓库被删 / 未挂仓库的库存行归到「未分配仓库」 */
    @Select("""
            SELECT COALESCE(w.warehouse_name, '未分配仓库') AS name,
                   COALESCE(SUM(s.quantity), 0) AS quantity,
                   COALESCE(SUM(s.total_cost), 0) AS cost,
                   COUNT(DISTINCT s.product_id) AS skuCount
            FROM stock s
            LEFT JOIN warehouse w ON w.id = s.warehouse_id AND w.deleted = 0
            WHERE s.deleted = 0 AND s.quantity > 0
            GROUP BY COALESCE(w.warehouse_name, '未分配仓库')
            ORDER BY quantity DESC, cost DESC
            """)
    List<StockDistributionItemVO> stockByWarehouse();

    /** 最新入库记录：入库方向、已入库，按入库时间倒序；商品摘要由 Service 查明细后拼接 */
    @Select("""
            SELECT o.id,
                   o.inbound_no AS inboundNo,
                   o.inbound_type AS inboundType,
                   w.warehouse_name AS warehouseName,
                   o.total_quantity AS totalQuantity,
                   o.total_amount AS totalAmount,
                   o.inbound_time AS inboundTime,
                   o.operator
            FROM inbound_order o
            LEFT JOIN warehouse w ON w.id = o.warehouse_id AND w.deleted = 0
            WHERE o.deleted = 0 AND o.direction = 'IN' AND o.status = 'C'
            ORDER BY o.inbound_time DESC, o.id DESC
            LIMIT #{limit}
            """)
    List<RecentInboundVO> recentInbound(@Param("limit") int limit);

    /** 最新销售订单：按渠道成交时间倒序（含已取消单，状态列会标出）；渠道 / 状态文案由 Service 填 */
    @Select("""
            SELECT id,
                   order_no AS orderNo,
                   channel,
                   status,
                   customer_name AS customerName,
                   total_quantity AS totalQuantity,
                   pay_amount AS payAmount,
                   order_time AS orderTime
            FROM sales_order
            WHERE deleted = 0
            ORDER BY order_time DESC, id DESC
            LIMIT #{limit}
            """)
    List<RecentOrderVO> recentOrders(@Param("limit") int limit);
}
