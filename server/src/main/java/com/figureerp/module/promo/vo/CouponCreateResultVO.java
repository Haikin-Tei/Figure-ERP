package com.figureerp.module.promo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 创建优惠券并发放结果。
 */
@Data
@Schema(description = "创建优惠券并发放结果")
public class CouponCreateResultVO {

    @Schema(description = "券规则 id（promo_coupon.id）")
    private Long couponId;

    @Schema(description = "券名称")
    private String couponName;

    @Schema(description = "券类型中文名")
    private String typeText;

    @Schema(description = "规则文案")
    private String ruleText;

    @Schema(description = "发放批次号")
    private String batchNo;

    @Schema(description = "本次覆盖客户数")
    private Integer customerCount;

    @Schema(description = "本次发放张数（客户数 × 每人张数）")
    private Integer issuedCount;

    @Schema(description = "本批券有效期开始")
    private LocalDateTime validStart;

    @Schema(description = "本批券有效期结束")
    private LocalDateTime validEnd;
}
