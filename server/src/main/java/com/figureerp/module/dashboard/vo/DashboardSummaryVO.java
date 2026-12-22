package com.figureerp.module.dashboard.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 数据概览 → 顶部 4 张核心指标卡。
 * <p>
 * 口径说明：
 * <ul>
 *   <li>库存：{@code stock} 表未删除记录，件数 / 成本为合计值，SKU 款数为有货（quantity &gt; 0）的去重商品数；</li>
 *   <li>今日入库：{@code inbound_order} 入库方向（IN）、已入库（C），业务时间 {@code inbound_time} 落在今天；</li>
 *   <li>待发货订单：{@code sales_order} 状态 P，金额为这些订单的实付合计；</li>
 *   <li>本月销售额：{@code sales_order} 下单时间落在当前自然月、已排除已取消（X），金额为实付合计。</li>
 * </ul>
 * 用普通类而非 record，是为了让 MyBatis 的 {@code SELECT ... AS stockQuantity} 自动映射。
 */
@Data
@Schema(description = "数据概览核心指标")
public class DashboardSummaryVO {

    @Schema(description = "在库件数（stock.quantity 合计）")
    private Long stockQuantity;

    @Schema(description = "在库 SKU 款数（有货的去重商品数）")
    private Long stockSkuCount;

    @Schema(description = "库存成本总额（元）")
    private BigDecimal stockCost;

    @Schema(description = "今日已入库件数")
    private Long todayInboundQuantity;

    @Schema(description = "今日已入库单数")
    private Long todayInboundCount;

    @Schema(description = "待发货订单数（sales_order.status = P）")
    private Long pendingShipCount;

    @Schema(description = "待发货订单实付金额合计（元）")
    private BigDecimal pendingShipAmount;

    @Schema(description = "本月订单数（已排除取消单）")
    private Long monthSalesCount;

    @Schema(description = "本月销售件数（已排除取消单）")
    private Long monthSalesQuantity;

    @Schema(description = "本月销售额（实付金额，已排除取消单，元）")
    private BigDecimal monthSalesAmount;
}
