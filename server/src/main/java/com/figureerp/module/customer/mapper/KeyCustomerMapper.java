package com.figureerp.module.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.figureerp.module.customer.dto.CustomerOrderStat;
import com.figureerp.module.customer.entity.KeyCustomer;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 大客户档案 Mapper。
 * <p>
 * 除了本表的常规 CRUD，这里还挂了一条<b>只读</b>的统计查询，直接读 {@code sales_order}：
 * 列表页每一行要显示「买过几笔 / 累计多少钱」，一条 GROUP BY 就能按页批量取回。
 * 之所以不放在订单模块再回传，是为了让「客户列表」这一个接口自给自足，
 * 前端不必先拿客户再逐个查订单（N+1）。
 * <p>
 * 这里只是 SQL 层读订单表，没有 Java 层依赖；订单模块反过来会依赖本模块的
 * {@link KeyCustomer} 做 customer_id 校验，方向是单向的，不会出现循环依赖。
 */
@Mapper
public interface KeyCustomerMapper extends BaseMapper<KeyCustomer> {

    /**
     * 按客户 id 批量统计有效成交。
     * <p>
     * 口径与订单列表一致：已取消（X）与逻辑删除的订单不算成交，
     * 否则「累计消费」会把退掉 / 作废的单也算进去。
     *
     * @param ids 当前页的客户 id，调用方保证非空
     */
    @Select("""
            <script>
            SELECT o.customer_id     AS customerId,
                   COUNT(*)          AS orderCount,
                   SUM(o.pay_amount) AS amount,
                   MAX(o.order_time) AS lastOrderTime,
                   MIN(o.order_time) AS firstOrderTime
            FROM sales_order o
            WHERE o.deleted = 0
              AND o.status != 'X'
              AND o.customer_id IN
              <foreach item="id" collection="ids" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY o.customer_id
            </script>
            """)
    List<CustomerOrderStat> selectOrderStats(@Param("ids") List<Long> ids);

    /**
     * 有有效成交的客户数（统计卡用）。
     * <p>
     * 和 {@code key_customer} 总数一减，就是「只加了档案、还没下过单」的人数，
     * 这个差值对销售很有意义：说明档案建了但没跟进成单。
     * 口径同样剔除已取消与已删除订单。
     */
    @Select("""
            SELECT COUNT(DISTINCT o.customer_id)
            FROM sales_order o
            WHERE o.deleted = 0
              AND o.customer_id IS NOT NULL
              AND o.status != 'X'
            """)
    long countCustomersWithOrders();

    /**
     * 按手机号把「还没挂档案」的历史订单挂到某个客户上。
     * <p>
     * 仅用于初始化时的一次性回填（老库里的订单只有 customer_name / customer_phone 文本，
     * 没有 customer_id）。只挂 customer_id 为空的行，绝不覆盖已经关联过的订单；
     * 也不改订单上的 customer_name —— 那是下单时的昵称快照，改了等于篡改历史。
     *
     * @return 实际回填的订单数
     */
    @Update("""
            UPDATE sales_order
            SET customer_id = #{customerId}
            WHERE deleted = 0
              AND customer_id IS NULL
              AND customer_phone = #{phone}
            """)
    int linkOrdersByPhone(@Param("customerId") Long customerId, @Param("phone") String phone);
}
