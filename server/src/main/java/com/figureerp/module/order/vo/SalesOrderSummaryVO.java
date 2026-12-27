package com.figureerp.module.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 订单页顶部指标。
 * <p>
 * monthAmount 只统计**未取消**订单的实付金额：
 * 取消 / 退款的单不应该算进销售额，否则运营看到的数字比实际回款虚高。
 */
@Data
@Schema(description = "订单统计")
public class SalesOrderSummaryVO {

    @Schema(description = "订单总数（未删除）")
    private long total;

    @Schema(description = "待发货单数")
    private long pending;

    @Schema(description = "待审批单数（低于建议零售价、等待主管审批）")
    private long pendingApproval;

    @Schema(description = "本月下单数（按 order_time 所在自然月）")
    private long monthOrders;

    @Schema(description = "本月销售额（元，排除已取消）")
    private BigDecimal monthAmount;
}
