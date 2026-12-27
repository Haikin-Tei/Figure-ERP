package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 物流任务（混合列表）查询条件。
 * <p>
 * 混合列表由三类行组成：销售订单「待发货」、物流单（销售来源 / 手工历史单）、
 * 回收单「待收货 / 待验货」。筛选按统一的 status 与 sourceType 走：
 * <ul>
 *   <li>status：PENDING_SHIP 待发货 / PENDING_RECEIVE 待接收 / RECEIVED 已接收 /
 *       C 已创建 / T 运输中 / A 已到达 / X 已取消；</li>
 *   <li>sourceType：S 销售订单（含待发货销售行与销售来源物流单）/ R 回收退货 / M 手工单。</li>
 * </ul>
 */
@Data
@Schema(description = "物流任务查询条件")
public class LogisticsTaskQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 500, message = "每页条数不能超过 500")
    private long size = 10;

    @Schema(description = "关键字：单号 / 来源单号 / 运单号 / 收件人 / 电话 / 商品名 / 回收商品 / 快递单号")
    private String keyword;

    @Schema(description = "统一状态：PENDING_SHIP / PENDING_RECEIVE / RECEIVED / C / T / A / X，留空查全部")
    @Pattern(regexp = "^$|^(PENDING_SHIP|PENDING_RECEIVE|RECEIVED|C|T|A|X)$",
            message = "状态只能是 PENDING_SHIP、PENDING_RECEIVE、RECEIVED、C、T、A、X")
    private String status;

    @Schema(description = "来源类型：S 销售订单 / R 回收退货 / M 手工单，留空查全部")
    @Pattern(regexp = "^$|^[SRM]$", message = "来源只能是 S、R、M")
    private String sourceType;

    @Schema(description = "创建日期起（含当天）", example = "2026-12-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "创建日期止（含当天）", example = "2026-12-31")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
}
