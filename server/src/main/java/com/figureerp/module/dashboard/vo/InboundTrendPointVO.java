package com.figureerp.module.dashboard.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 出入库趋势的一天（折线图的一个点）。
 * <p>
 * 只统计<b>已完成</b>的出入库单（status = C），且<b>不含转储调拨</b>（inbound_type = T）：
 * 调拨只是货在库位之间挪动，记进来会让入库 / 出库同时虚高。
 * 没有业务发生的那天补 0，保证横轴日期连续。
 */
@Data
@Schema(description = "出入库趋势点")
public class InboundTrendPointVO {

    @Schema(description = "日期 yyyy-MM-dd", example = "2026-12-20")
    private String date;

    @Schema(description = "横轴短标签 MM-dd", example = "12-20")
    private String label;

    @Schema(description = "入库件数（direction = IN）")
    private Long inboundQuantity;

    @Schema(description = "出库件数（direction = OUT）")
    private Long outboundQuantity;

    @Schema(description = "入库单数")
    private Long inboundCount;

    @Schema(description = "出库单数")
    private Long outboundCount;
}
