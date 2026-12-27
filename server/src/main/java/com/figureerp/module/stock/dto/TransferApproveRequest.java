package com.figureerp.module.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 转储单审核参数（待审核 → 转储中 / 已驳回）。
 * <p>
 * 通过前会再次校验源库位库存是否足够；驳回必须填写原因（前端也要拦）。
 */
@Data
@Schema(description = "转储单审核参数")
public class TransferApproveRequest {

    @Schema(description = "是否审核通过：true 通过（进入「转储中」）/ false 驳回（「已驳回」，需填原因）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请选择审核结果")
    private Boolean approved;

    @Schema(description = "审核意见；驳回时必填，通过时选填")
    @Size(max = 255, message = "审核意见不能超过 255 个字符")
    private String remark;
}
