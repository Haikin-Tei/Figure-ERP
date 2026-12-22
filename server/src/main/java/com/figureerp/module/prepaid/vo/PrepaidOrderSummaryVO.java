package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 储值卡购买记录顶部统计（未删除售卡订单口径）。
 * <p>
 * 生效中 / 已过期 / 长期有效按展示状态口径统计（与列表筛选一致）；
 * 累计实收 / 累计赠送只统计未作废（status = A）的卡 —— 已作废的卡已退款作废，不算收入。
 */
@Data
@Schema(description = "储值卡购买记录统计")
public class PrepaidOrderSummaryVO {

    @Schema(description = "售卡订单总数（含已作废）")
    private Long total;

    @Schema(description = "生效中卡数（有到期时间且未到期）")
    private Long activeCount;

    @Schema(description = "已过期卡数")
    private Long expiredCount;

    @Schema(description = "长期有效卡数")
    private Long longTermCount;

    @Schema(description = "已作废卡数")
    private Long cancelledCount;

    @Schema(description = "累计实收金额（元，仅未作废卡）")
    private BigDecimal totalPayAmount;

    @Schema(description = "累计赠送金额（元，仅未作废卡）")
    private BigDecimal totalBonusAmount;

    @Schema(description = "已退卡张数（售后退卡结算，status = R）")
    private Long refundedCount;

    @Schema(description = "累计退卡金额（元，status = R 的 refund_amount 之和）")
    private BigDecimal refundedAmount;
}
