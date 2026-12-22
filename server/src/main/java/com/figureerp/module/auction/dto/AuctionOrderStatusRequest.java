package com.figureerp.module.auction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 拍卖订单状态流转入参。
 * <p>
 * 允许的目标状态由 {@code SalesOrderStatus#canTransit} 判定：
 * P→S（发货）、S→D（完成）、P/S→X（取消）。回退与原地不动都会被拒。
 */
@Data
@Schema(description = "拍卖订单状态流转入参")
public class AuctionOrderStatusRequest {

    @Schema(description = "目标状态：S 已发货 / D 已完成 / X 已取消", requiredMode = Schema.RequiredMode.REQUIRED, example = "S")
    @NotBlank(message = "请选择目标状态")
    @Pattern(regexp = "^[SDX]$", message = "目标状态只能是 S、D、X")
    private String status;

    @Schema(description = "备注，会追加到订单备注里留痕", example = "顺丰已揽收")
    @Size(max = 255, message = "备注最多 255 个字符")
    private String remark;
}
