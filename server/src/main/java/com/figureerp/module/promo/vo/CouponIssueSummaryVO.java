package com.figureerp.module.promo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 优惠券顶部统计：发放总数 / 未使用 / 已核销 / 已过期 / 已作废 / 累计核销优惠金额。
 */
@Data
@Schema(description = "优惠券统计")
public class CouponIssueSummaryVO {

    @Schema(description = "发放总张数")
    private Long total;

    @Schema(description = "未使用张数（未过期）")
    private Long unused;

    @Schema(description = "已核销张数")
    private Long used;

    @Schema(description = "已过期张数（未核销且超过有效期）")
    private Long expired;

    @Schema(description = "已作废张数")
    private Long voidCount;

    @Schema(description = "累计核销优惠金额（元）")
    private BigDecimal usedDiscountAmount;
}
