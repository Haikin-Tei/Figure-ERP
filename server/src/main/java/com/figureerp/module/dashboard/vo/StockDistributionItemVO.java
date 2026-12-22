package com.figureerp.module.dashboard.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 库存分布的一项（环形图的一块）：按品牌或按仓库聚合。
 * <p>
 * 只统计有货的库存行（quantity &gt; 0）；品牌为空归到「未填写品牌」，仓库为空归到「未分配仓库」。
 */
@Data
@Schema(description = "库存分布项")
public class StockDistributionItemVO {

    @Schema(description = "维度名称：品牌名或仓库名", example = "上海库")
    private String name;

    @Schema(description = "在库件数")
    private Long quantity;

    @Schema(description = "库存成本（元）")
    private BigDecimal cost;

    @Schema(description = "涉及 SKU 款数")
    private Long skuCount;
}
