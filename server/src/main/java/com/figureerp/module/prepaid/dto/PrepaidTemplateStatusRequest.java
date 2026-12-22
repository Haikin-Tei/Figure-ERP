package com.figureerp.module.prepaid.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 储值卡模板启用 / 停用入参。 */
@Data
@Schema(description = "储值卡模板状态变更参数")
public class PrepaidTemplateStatusRequest {

    @Schema(description = "目标状态：1 启用 / 0 停用", requiredMode = Schema.RequiredMode.REQUIRED, example = "0")
    @NotNull(message = "请选择目标状态")
    @Min(value = 0, message = "状态只能是 1（启用）或 0（停用）")
    @Max(value = 1, message = "状态只能是 1（启用）或 0（停用）")
    private Integer status;
}
