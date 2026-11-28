package com.figureerp.module.logistics.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 物流单明细出参。
 */
@Data
@Schema(description = "物流单明细")
public class LogisticsOrderItemVO {

    private Long id;

    @Schema(description = "手办商品 ID")
    private Long productId;

    @Schema(description = "手办名称（下单时的快照）")
    private String productName;

    @Schema(description = "货号（下单时的快照）")
    private String productCode;

    @Schema(description = "件数")
    private Integer quantity;

    @Schema(description = "单件带盒重量（g）")
    private Integer unitWeight;

    @Schema(description = "该行重量合计（g）= 件数 × 单件重量")
    private Integer totalWeight;

    @Schema(description = "该行重量文案，如「1.25 kg」")
    private String weightLabel;

    @Schema(description = "备注")
    private String remark;
}
