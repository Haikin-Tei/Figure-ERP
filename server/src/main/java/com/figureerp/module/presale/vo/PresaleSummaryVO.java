package com.figureerp.module.presale.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 预售订单顶部统计（预售列表页 KPI 卡）。
 * <ul>
 *   <li>{@code total}：预售单总数（含已取消）；</li>
 *   <li>{@code pendingDeposit}：待付定金单数（P）；</li>
 *   <li>{@code depositPaid}：已付定金、待到货单数（A）；</li>
 *   <li>{@code pendingBalance}：待付尾款单数（B，货已到）；</li>
 *   <li>{@code finishedCount} / {@code finishedAmount}：已完成单数 / 已完成订单成交总额（D）；</li>
 *   <li>{@code depositReceived}：已收定金合计（A / B / D）；</li>
 *   <li>{@code balancePending}：待收尾款合计（A / B）。</li>
 * </ul>
 */
@Data
@Schema(description = "预售订单统计")
public class PresaleSummaryVO {

    @Schema(description = "预售单总数")
    private Long total;

    @Schema(description = "待付定金单数（P）")
    private Long pendingDeposit;

    @Schema(description = "已付定金（待到货）单数（A）")
    private Long depositPaid;

    @Schema(description = "待付尾款（货已到）单数（B）")
    private Long pendingBalance;

    @Schema(description = "已完成单数（D）")
    private Long finishedCount;

    @Schema(description = "已收定金合计（元，A / B / D）")
    private BigDecimal depositReceived;

    @Schema(description = "待收尾款合计（元，A / B）")
    private BigDecimal balancePending;

    @Schema(description = "已完成订单成交总额（元，D）")
    private BigDecimal finishedAmount;
}
