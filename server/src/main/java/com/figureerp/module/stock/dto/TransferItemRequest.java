package com.figureerp.module.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 转储单明细的提交参数。
 * <p>
 * 只传「哪款手办、多少件」：单价与金额由后端按源库位当时的加权均价算，
 * 前端传了也不认 —— 转储是内部搬迁，不是买卖，不存在议价空间。
 */
@Data
@Schema(description = "转储单明细保存参数")
public class TransferItemRequest {

    @Schema(description = "手办商品 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请选择转储手办")
    private Long productId;

    @Schema(description = "转储数量，必须大于 0", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "请填写转储数量")
    @Min(value = 1, message = "转储数量必须大于 0")
    private Integer quantity;

    @Schema(description = "备注")
    @Size(max = 255, message = "明细备注不能超过 255 个字符")
    private String remark;

    /** 预留：若以后允许在明细上覆盖成本，可从这里取；目前后端不读取 */
    @Schema(hidden = true)
    @DecimalMin(value = "0", message = "单位成本不能小于 0")
    private BigDecimal unitCost;
}
