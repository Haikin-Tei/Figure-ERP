package com.figureerp.module.promo.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 作废优惠券入参（请求体可省略）。
 */
@Data
@Schema(description = "作废优惠券参数")
public class CouponVoidRequest {

    @Schema(description = "作废原因（选填，最多 255 字符）", example = "发错客户")
    @Size(max = 255, message = "作废原因最多 255 个字符")
    private String reason;
}
