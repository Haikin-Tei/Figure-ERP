package com.figureerp.module.recycle.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 回收单状态流转入参。
 * <p>
 * 合法目标状态由 {@code RecycleStatus#canTransit} 判定：
 * <ul>
 *   <li>P → R：确认收货（工作室已收到客户寄来的包裹）</li>
 *   <li>P → X：取消（客户反悔 / 录错）</li>
 *   <li>R → D：验货收购 —— 必须填写 {@code payAmount}（最终收购价，即打款金额）</li>
 *   <li>R → J：验货退回 —— 必须填写 {@code rejectReason}（退回原因）</li>
 * </ul>
 */
@Data
@Schema(description = "回收单状态流转入参")
public class RecycleOrderStatusRequest {

    @Schema(description = "目标状态：R 已收货待验货 / D 验货收购 / J 验货退回 / X 取消",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "R")
    @NotBlank(message = "请选择目标状态")
    @Pattern(regexp = "^[RDJX]$", message = "目标状态只能是 R、D、J、X")
    private String status;

    @Schema(description = "最终收购价 / 打款金额（元）；目标状态为 D 时必填", example = "620.00")
    @DecimalMin(value = "0.00", message = "收购价不能为负数")
    @Digits(integer = 10, fraction = 2, message = "收购价最多 10 位整数、2 位小数")
    private BigDecimal payAmount;

    @Schema(description = "验货未通过 / 退回原因；目标状态为 J 时必填", example = "盒体严重压损、配件缺失")
    @Size(max = 255, message = "退回原因最多 255 个字符")
    private String rejectReason;
}
