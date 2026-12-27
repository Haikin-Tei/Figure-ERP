package com.figureerp.module.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 低价单审批入参。
 * <p>
 * 只对待审批（W）订单有效：通过 → 待发货（P），驳回 → 已驳回（R，终态）。
 * 驳回必须填写原因，方便录单人知道为什么没过。
 */
@Data
@Schema(description = "订单审批入参")
public class SalesOrderApprovalRequest {

    @Schema(description = "true 审批通过（转待发货）/ false 驳回（转已驳回）", example = "true")
    @NotNull(message = "请指定审批结果")
    private Boolean approved;

    @Schema(description = "审批意见 / 驳回原因；驳回时必填", example = "折扣超出权限，请按零售价重录")
    @Size(max = 500, message = "审批意见最多 500 个字符")
    private String remark;
}
