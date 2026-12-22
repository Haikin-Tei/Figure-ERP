package com.figureerp.module.prepaid.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 储值卡消费登记 / 退货回退入参。
 * <p>
 * amount 统一传正数（方向由接口决定：consume 扣减余额，rollback 把消费退回卡内）；
 * flowTime 为业务发生时间，选填，默认当前时间（不能晚于当前时间、不能早于购卡时间）。
 */
@Data
@Schema(description = "储值卡消费登记 / 退货回退参数")
public class PrepaidFlowRequest {

    @Schema(description = "金额（元，正数）", requiredMode = Schema.RequiredMode.REQUIRED, example = "200.00")
    @NotNull(message = "请填写金额")
    @DecimalMin(value = "0.01", message = "金额必须大于 0")
    @Digits(integer = 10, fraction = 2, message = "金额最多 10 位整数、2 位小数")
    private BigDecimal amount;

    @Schema(description = "业务发生时间，yyyy-MM-dd HH:mm:ss，选填（默认当前时间）", example = "2026-12-20 14:00:00")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime flowTime;

    @Schema(description = "备注（选填）", example = "到店消费：购买手办一批")
    @Size(max = 255, message = "备注最多 255 个字符")
    private String remark;
}
