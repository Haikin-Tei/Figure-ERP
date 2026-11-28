package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 物流单明细保存参数。
 * <p>
 * 只收 productId 与件数：名称、货号、单件重量都由后端按商品档案回填快照，
 * 前端传什么都不认 —— 否则改一下请求就能把重量和品名写歪，后面的运费核算全跟着错。
 */
@Data
@Schema(description = "物流单明细保存参数")
public class LogisticsOrderItemRequest {

    @Schema(description = "手办商品 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long productId;

    @Schema(description = "件数，必须大于 0", requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
    private Integer quantity;

    @Schema(description = "备注")
    @Size(max = 255, message = "明细备注不能超过 255 个字符")
    private String remark;
}
