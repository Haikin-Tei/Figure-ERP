package com.figureerp.module.presale.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 预售订单状态流转入参。
 * <p>
 * 合法目标状态由 {@code PresaleStatus#canTransit} 判定：
 * <ul>
 *   <li>P → A：确认收定金（写 depositTime）；</li>
 *   <li>A → B：确认到货（写 arrivalTime，进入待付尾款）；</li>
 *   <li>B → D：确认收尾款并完成（写 balanceTime / finishTime）；</li>
 *   <li>P / A / B → X：取消（写 cancelTime；{@code remark} 同时记为取消原因）。</li>
 * </ul>
 */
@Data
@Schema(description = "预售订单状态流转入参")
public class PresaleOrderStatusRequest {

    @Schema(description = "目标状态：A 已付定金 / B 待付尾款（到货）/ D 已完成 / X 已取消",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "A")
    @NotBlank(message = "请选择目标状态")
    @Pattern(regexp = "^[ABDX]$", message = "目标状态只能是 A、B、D、X")
    private String status;

    @Schema(description = "备注，会追加到订单备注留痕；取消时同时作为取消原因", example = "已收微信转账定金 300")
    @Size(max = 255, message = "备注最多 255 个字符")
    private String remark;
}
