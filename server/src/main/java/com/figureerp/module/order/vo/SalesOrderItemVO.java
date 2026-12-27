package com.figureerp.module.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 订单明细出参。
 * <p>
 * amount 是后端按「单价 × 件数」算好的，前端直接显示，
 * 不要在前端再算一遍 —— 折扣、四舍五入规则只在后端一处，避免两边差一分钱。
 */
@Data
@Schema(description = "订单明细")
public class SalesOrderItemVO {

    private Long id;

    @Schema(description = "手办商品 ID，可能为空（渠道独有款未建档）")
    private Long productId;

    @Schema(description = "商品名称快照")
    private String productName;

    @Schema(description = "SKU / 货号快照")
    private String productCode;

    @Schema(description = "成交单价（元）")
    private BigDecimal unitPrice;

    @Schema(description = "下单时商品建议零售价快照（元）；未关联商品或商品未设零售价为空")
    private BigDecimal retailPrice;

    @Schema(description = "是否低于建议零售价：retailPrice 有值且 unitPrice < retailPrice")
    private Boolean belowRetail;

    @Schema(description = "件数")
    private Integer quantity;

    @Schema(description = "小计（元）")
    private BigDecimal amount;

    @Schema(description = "备注")
    private String remark;
}
