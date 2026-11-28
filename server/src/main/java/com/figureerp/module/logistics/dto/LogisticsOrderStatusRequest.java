package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 物流单状态流转参数。
 * <p>
 * 目标状态只允许 T（发货）、A（到达）、X（取消），不能直接改成 C：
 * 「已创建」是录单时的初始态，没有从别的状态回到它的合法路径。
 * 流转是否成立由 {@code LogisticsOrderStatus.canTransit} 判断，非法组合直接报错。
 */
@Data
@Schema(description = "物流单状态流转参数")
public class LogisticsOrderStatusRequest {

    @Schema(description = "目标状态：T 发货 / A 到达 / X 取消", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "T", allowableValues = {"T", "A", "X"})
    @NotBlank(message = "请选择目标状态")
    @Pattern(regexp = "^[TAX]$", message = "目标状态只能是 T（发货）、A（到达）、X（取消）")
    private String status;

    @Schema(description = "操作备注，如取消原因；会追加到单据备注里留痕")
    @Size(max = 200, message = "操作备注不能超过 200 个字符")
    private String remark;
}
