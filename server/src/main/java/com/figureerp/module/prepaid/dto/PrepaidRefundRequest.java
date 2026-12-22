package com.figureerp.module.prepaid.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 储值卡退卡结算入参：退卡原因选填。 */
@Data
@Schema(description = "储值卡退卡参数")
public class PrepaidRefundRequest {

    @Schema(description = "退卡原因（选填），如：客户不再购买", example = "客户不再购买")
    @Size(max = 255, message = "退卡原因最多 255 个字符")
    private String reason;
}
