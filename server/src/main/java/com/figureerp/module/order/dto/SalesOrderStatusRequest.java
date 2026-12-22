package com.figureerp.module.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 订单状态流转入参。
 * <p>
 * 允许的目标状态由 {@code SalesOrderStatus#canTransit} 判定：
 * P→S（发货）、S→D（完成）、P/S→X（取消/退款）。回退与原地不动都会被拒。
 */
@Data
@Schema(description = "订单状态流转入参")
public class SalesOrderStatusRequest {

    @Schema(description = "目标状态：S 已发货 / D 已完成 / X 已取消", example = "S")
    @NotBlank(message = "请选择目标状态")
    @Pattern(regexp = "^[PSDX]$", message = "状态只能是 P、S、D、X")
    private String status;

    @Schema(description = "备注，会追加到订单备注里留痕", example = "顺丰已揽收")
    private String remark;
}
