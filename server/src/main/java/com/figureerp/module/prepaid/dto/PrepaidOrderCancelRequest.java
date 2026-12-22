package com.figureerp.module.prepaid.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 储值卡作废入参：作废原因选填。 */
@Data
@Schema(description = "储值卡作废参数")
public class PrepaidOrderCancelRequest {

    @Schema(description = "作废原因（选填），如：客户未使用，协商退款", example = "客户未使用，协商退款")
    @Size(max = 255, message = "作废原因最多 255 个字符")
    private String reason;
}
