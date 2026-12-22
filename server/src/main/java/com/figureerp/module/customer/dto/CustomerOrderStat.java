package com.figureerp.module.customer.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 客户成交汇总（列表页每行显示「买过几笔 / 累计多少钱」）。
 * <p>
 * 由 {@code KeyCustomerMapper#selectOrderStats} 一条 GROUP BY 查询批量取回，
 * 不按客户逐行查 —— 一页 10 行就是 10 次往返，纯粹浪费。
 * <p>
 * 口径：<b>剔除已取消订单（status = 'X'）和已逻辑删除的订单</b>。
 * 取消单没产生实际成交，算进去会让「客单价」和「累计消费」虚高。
 */
@Data
public class CustomerOrderStat {

    /** 客户 id，对应 key_customer.id */
    private Long customerId;

    /** 有效成交笔数 */
    private Integer orderCount;

    /** 累计实付金额（元） */
    private BigDecimal amount;

    /** 最近一次成交时间 */
    private LocalDateTime lastOrderTime;

    /** 第一次成交时间 */
    private LocalDateTime firstOrderTime;
}
