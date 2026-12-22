package com.figureerp.module.auction.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 拍卖订单顶部统计（拍卖列表页 KPI 卡）。
 * <p>
 * 统计口径为全量未删除拍卖单：
 * <ul>
 *   <li>{@code total}：拍卖单总数；</li>
 *   <li>{@code pendingShip}：待发货单数（P）；</li>
 *   <li>{@code finishedCount}：已完成单数（D）；</li>
 *   <li>{@code totalAmount}：累计成交额（元），只算未取消（P / S / D）的订单。</li>
 * </ul>
 */
@Data
@Schema(description = "拍卖订单统计")
public class AuctionSummaryVO {

    @Schema(description = "拍卖单总数")
    private Long total;

    @Schema(description = "待发货单数")
    private Long pendingShip;

    @Schema(description = "已完成单数")
    private Long finishedCount;

    @Schema(description = "累计成交额（元，排除已取消）")
    private BigDecimal totalAmount;
}
