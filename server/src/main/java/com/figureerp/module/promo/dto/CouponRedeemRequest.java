package com.figureerp.module.promo.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 核销优惠券入参。
 * <p>
 * 订单金额用于校验是否达到使用门槛，并作为折扣券计算优惠金额的基数；
 * 实际优惠金额一律由后端按券规则快照计算，前端不传、也不信任前端算出的金额。
 */
@Data
@Schema(description = "核销优惠券参数")
public class CouponRedeemRequest {

    @Schema(description = "关联订单号（选填，最多 64 字符）", example = "SO202612260001")
    @Size(max = 64, message = "订单号最多 64 个字符")
    private String orderNo;

    @Schema(description = "订单金额（元），必须大于 0；用于校验门槛并计算折扣券优惠",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "168.00")
    @NotNull(message = "请填写订单金额")
    @DecimalMin(value = "0.01", message = "订单金额必须大于 0")
    @Digits(integer = 8, fraction = 2, message = "订单金额最多 8 位整数、2 位小数")
    private BigDecimal orderAmount;

    @Schema(description = "核销备注（选填，最多 255 字符）", example = "客户到店消费")
    @Size(max = 255, message = "核销备注最多 255 个字符")
    private String remark;
}
