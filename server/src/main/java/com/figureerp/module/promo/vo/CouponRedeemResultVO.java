package com.figureerp.module.promo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 核销优惠券结果。
 */
@Data
@Schema(description = "核销优惠券结果")
public class CouponRedeemResultVO {

    @Schema(description = "券码")
    private String couponCode;

    @Schema(description = "券名称")
    private String couponName;

    @Schema(description = "规则文案")
    private String ruleText;

    @Schema(description = "关联订单号")
    private String orderNo;

    @Schema(description = "订单金额（元）")
    private BigDecimal orderAmount;

    @Schema(description = "本次实际优惠金额（元），后端按券规则计算")
    private BigDecimal discountAmount;

    @Schema(description = "核销时间")
    private LocalDateTime usedTime;
}
