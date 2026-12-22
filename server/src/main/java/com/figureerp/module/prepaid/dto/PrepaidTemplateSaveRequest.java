package com.figureerp.module.prepaid.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 新增 / 编辑储值卡模板入参。
 * <p>
 * 模板规则：充值多少送多少 + 有效期 + 一次延期可延长的月数。
 * <ul>
 *   <li>{@code validityMonths} 传 null = 长期有效（不受时间限制），否则为 1~600 个月；</li>
 *   <li>{@code extendMonths} 为每张卡可申请一次延期时顺延的月数，0 = 不支持延期；
 *       长期有效的模板固定 0（不能同时设延期）；</li>
 *   <li>状态不在这里传：启用 / 停用走独立接口，避免编辑顺手改状态。</li>
 * </ul>
 */
@Data
@Schema(description = "储值卡模板保存参数")
public class PrepaidTemplateSaveRequest {

    @Schema(description = "模板名称，如「充500送100」", requiredMode = Schema.RequiredMode.REQUIRED, example = "充500送100")
    @NotBlank(message = "模板名称不能为空")
    @Size(max = 80, message = "模板名称最多 80 个字符")
    private String name;

    @Schema(description = "充值金额（客户实付，元），必须大于 0", requiredMode = Schema.RequiredMode.REQUIRED, example = "500.00")
    @NotNull(message = "请填写充值金额")
    @DecimalMin(value = "0.01", message = "充值金额必须大于 0")
    @Digits(integer = 10, fraction = 2, message = "充值金额最多 10 位整数、2 位小数")
    private BigDecimal payAmount;

    @Schema(description = "赠送金额（元），不赠送填 0", requiredMode = Schema.RequiredMode.REQUIRED, example = "100.00")
    @NotNull(message = "请填写赠送金额（不赠送填 0）")
    @DecimalMin(value = "0.00", message = "赠送金额不能为负数")
    @Digits(integer = 10, fraction = 2, message = "赠送金额最多 10 位整数、2 位小数")
    private BigDecimal bonusAmount;

    @Schema(description = "有效期（月）；传 null 或留空 = 长期有效，不受时间限制", example = "24")
    @Min(value = 1, message = "有效期月数必须在 1~600 之间")
    @Max(value = 600, message = "有效期月数必须在 1~600 之间")
    private Integer validityMonths;

    @Schema(description = "每张卡一次延期可延长的月数；0 = 不支持延期；长期有效卡填 0", example = "3")
    @NotNull(message = "请填写可延期月数（不支持延期填 0）")
    @Min(value = 0, message = "可延期月数必须在 0~120 之间")
    @Max(value = 120, message = "可延期月数必须在 0~120 之间")
    private Integer extendMonths;

    @Schema(description = "备注 / 使用说明", example = "周年庆活动专享，不与其他优惠同享")
    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
