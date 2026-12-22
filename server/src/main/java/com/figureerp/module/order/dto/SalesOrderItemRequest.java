package com.figureerp.module.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 订单明细入参（一行 = 一款手办）。
 * <p>
 * productId 可以空着：渠道订单里常有档案里还没建的新品，
 * 名称和单价照样能录，只是以后统计「这款出了多少件」时会归到「未关联商品」。
 */
@Data
@Schema(description = "订单明细")
public class SalesOrderItemRequest {

    @Schema(description = "手办商品 ID，可空（未建档的渠道独有款）")
    private Long productId;

    @Schema(description = "商品名称快照", example = "初音未来 雪未来 1/7")
    @NotBlank(message = "请填写商品名称")
    @Size(max = 200, message = "商品名称最多 200 个字符")
    private String productName;

    @Schema(description = "SKU / 货号快照", example = "FP000001")
    @Size(max = 50, message = "SKU 最多 50 个字符")
    private String productCode;

    @Schema(description = "成交单价（元）", example = "699.00")
    @NotNull(message = "请填写成交单价")
    @DecimalMin(value = "0.00", message = "成交单价不能为负数")
    @Digits(integer = 10, fraction = 2, message = "成交单价最多 10 位整数、2 位小数")
    private BigDecimal unitPrice;

    @Schema(description = "件数", example = "1")
    @NotNull(message = "请填写件数")
    @Min(value = 1, message = "件数至少为 1")
    private Integer quantity;

    @Schema(description = "备注")
    @Size(max = 255, message = "备注最多 255 个字符")
    private String remark;
}
