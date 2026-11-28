package com.figureerp.module.stock.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 转储单明细出参。
 */
@Data
@Schema(description = "转储单明细")
public class TransferItemVO {

    private Long id;

    @Schema(description = "手办商品 ID")
    private Long productId;

    @Schema(description = "手办名称（转储时的快照）")
    private String productName;

    @Schema(description = "货号（转储时的快照）")
    private String productCode;

    @Schema(description = "转储数量")
    private Integer quantity;

    @Schema(description = "结转单位成本（源库位加权均价）")
    private BigDecimal unitCost;

    @Schema(description = "小计成本")
    private BigDecimal amount;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "排序号")
    private Integer sortNo;
}
