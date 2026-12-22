package com.figureerp.module.auction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 拍卖订单列表查询条件。
 * <p>
 * keyword 在拍卖单号 / 拍品名称 / 买家姓名 / 买家电话 / 直播场次里模糊匹配；
 * 日期区间按<b>拍卖成交时间</b>（auction_time）过滤。
 */
@Data
@Schema(description = "拍卖订单查询条件")
public class AuctionOrderQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long size = 10;

    @Schema(description = "关键字：拍卖单号 / 拍品名称 / 买家姓名 / 买家电话 / 直播场次")
    private String keyword;

    @Schema(description = "状态：P 待发货 / S 已发货 / D 已完成 / X 已取消，留空查全部")
    @Pattern(regexp = "^$|^[PSDX]$", message = "状态只能是 P、S、D、X")
    private String status;

    @Schema(description = "是否二手：true 只看二手 / false 只看全新 / 不传查全部", example = "true")
    private Boolean secondHand;

    @Schema(description = "拍卖日期起（含当天）", example = "2026-12-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "拍卖日期止（含当天）", example = "2026-12-31")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
}
