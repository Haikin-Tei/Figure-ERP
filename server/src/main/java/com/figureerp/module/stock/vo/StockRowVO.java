package com.figureerp.module.stock.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 某一库位上的库存行（手办 + 仓库/货架 + 在库件数 + 成本）。
 * <p>
 * 与 {@link StockLocationVO} 的分工：
 * <ul>
 *   <li>StockLocationVO 是「已知手办，看它在哪些库位」，不带手办信息；</li>
 *   <li>StockRowVO 是「已知库位，看这里有哪些手办」，所以带手办名称与货号。</li>
 * </ul>
 * 出库与转储的表单都需要后者：用户先选库位，再从该库位现有的货里挑，
 * 这样下架商品（商品档案已删但货还在）也能正常出库清仓。
 */
@Data
@Schema(description = "库位库存行")
public class StockRowVO {

    @Schema(description = "库存行 ID，stock.id")
    private Long id;

    @Schema(description = "手办商品 ID")
    private Long productId;

    @Schema(description = "手办名称（商品下架后取库存快照）")
    private String productName;

    @Schema(description = "货号（商品下架后取库存快照）")
    private String productCode;

    @Schema(description = "品牌快照")
    private String brand;

    @Schema(description = "仓库 ID")
    private Long warehouseId;

    @Schema(description = "仓库名称")
    private String warehouseName;

    @Schema(description = "货架 ID，可空")
    private Long shelfId;

    @Schema(description = "货架编号，可空")
    private String shelfCode;

    @Schema(description = "在库件数")
    private Integer quantity;

    @Schema(description = "单位成本（加权均价），出库 / 转储按这个结转")
    private BigDecimal avgCost;

    @Schema(description = "库存金额")
    private BigDecimal amount;

    @Schema(description = "商品是否已下架（档案被删但库存还在）")
    private Boolean productOffline;
}
