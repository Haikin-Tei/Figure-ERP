package com.figureerp.module.dashboard.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 最新销售订单（数据概览底部列表的一行）。
 * <p>
 * 按渠道成交时间（order_time）倒序，含已取消的单（状态列会标出来），
 * 渠道文案与订单状态文案由 Service 按 {@code SalesChannel} / {@code SalesOrderStatus} 填好。
 */
@Data
@Schema(description = "最新销售订单")
public class RecentOrderVO {

    @Schema(description = "订单 ID")
    private Long id;

    @Schema(description = "订单号")
    private String orderNo;

    @Schema(description = "销售渠道编码")
    private String channel;

    @Schema(description = "销售渠道中文名")
    private String channelText;

    @Schema(description = "客户姓名 / 昵称")
    private String customerName;

    @Schema(description = "件数合计")
    private Integer totalQuantity;

    @Schema(description = "实付金额（元）")
    private BigDecimal payAmount;

    @Schema(description = "状态：P 待发货 / S 已发货 / D 已完成 / X 已取消")
    private String status;

    @Schema(description = "状态中文名")
    private String statusText;

    @Schema(description = "下单时间")
    private LocalDateTime orderTime;
}
