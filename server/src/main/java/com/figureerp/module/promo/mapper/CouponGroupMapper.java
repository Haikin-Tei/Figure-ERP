package com.figureerp.module.promo.mapper;

import com.figureerp.module.customer.entity.KeyCustomer;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 优惠券客群圈人查询（只读）。
 * <p>
 * 客群按大客户档案 key_customer（status = 1 维护中）与有效销售订单 sales_order 实时圈定；
 * 有效成交口径：订单未删除且状态不是已取消 X / 已驳回 R。
 * 只取发券需要的 id / name / phone 三列，避免把整行客户资料带进发券上下文。
 */
public interface CouponGroupMapper {

    /** 全部维护中客户 */
    @Select("""
            SELECT k.id, k.name, k.phone
            FROM key_customer k
            WHERE k.deleted = 0 AND k.status = 1
            ORDER BY k.id
            """)
    List<KeyCustomer> selectAllMaintaining();

    /** 有有效成交的客户 */
    @Select("""
            SELECT k.id, k.name, k.phone
            FROM key_customer k
            WHERE k.deleted = 0 AND k.status = 1
              AND EXISTS (SELECT 1 FROM sales_order o
                          WHERE o.deleted = 0 AND o.customer_id = k.id
                            AND o.status NOT IN ('X', 'R'))
            ORDER BY k.id
            """)
    List<KeyCustomer> selectWithOrder();

    /** 未成交客户：已建档但没有任何有效成交 */
    @Select("""
            SELECT k.id, k.name, k.phone
            FROM key_customer k
            WHERE k.deleted = 0 AND k.status = 1
              AND NOT EXISTS (SELECT 1 FROM sales_order o
                              WHERE o.deleted = 0 AND o.customer_id = k.id
                                AND o.status NOT IN ('X', 'R'))
            ORDER BY k.id
            """)
    List<KeyCustomer> selectNoOrder();

    /** 近 N 天内有有效成交的客户 */
    @Select("""
            SELECT k.id, k.name, k.phone
            FROM key_customer k
            WHERE k.deleted = 0 AND k.status = 1
              AND EXISTS (SELECT 1 FROM sales_order o
                          WHERE o.deleted = 0 AND o.customer_id = k.id
                            AND o.status NOT IN ('X', 'R')
                            AND o.order_time >= DATE_SUB(NOW(), INTERVAL #{days} DAY))
            ORDER BY k.id
            """)
    List<KeyCustomer> selectRecentOrder(@Param("days") int days);

    /** 沉睡客户：有过有效成交，但近 N 天没有新成交 */
    @Select("""
            SELECT k.id, k.name, k.phone
            FROM key_customer k
            WHERE k.deleted = 0 AND k.status = 1
              AND EXISTS (SELECT 1 FROM sales_order o
                          WHERE o.deleted = 0 AND o.customer_id = k.id
                            AND o.status NOT IN ('X', 'R'))
              AND NOT EXISTS (SELECT 1 FROM sales_order o
                              WHERE o.deleted = 0 AND o.customer_id = k.id
                                AND o.status NOT IN ('X', 'R')
                                AND o.order_time >= DATE_SUB(NOW(), INTERVAL #{days} DAY))
            ORDER BY k.id
            """)
    List<KeyCustomer> selectDormant(@Param("days") int days);

    /** 本月生日的维护中客户 */
    @Select("""
            SELECT k.id, k.name, k.phone
            FROM key_customer k
            WHERE k.deleted = 0 AND k.status = 1
              AND k.birthday IS NOT NULL
              AND MONTH(k.birthday) = #{month}
            ORDER BY DAY(k.birthday), k.id
            """)
    List<KeyCustomer> selectBirthdayMonth(@Param("month") int month);
}
