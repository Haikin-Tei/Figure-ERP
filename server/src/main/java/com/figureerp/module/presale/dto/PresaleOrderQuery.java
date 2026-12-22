package com.figureerp.module.presale.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 预售订单列表查询条件。
 * <p>
 * keyword 在预售单号 / 商品名称 / 客户姓名 / 客户电话里模糊匹配；
 * 日期区间按<b>预售下单时间</b>（presale_time）过滤。
 */
@Data
@Schema(description = "预售订单查询条件")
public class PresaleOrderQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long size = 10;

    @Schema(description = "关键字：预售单号 / 商品名称 / 客户姓名 / 客户电话")
    private String keyword;

    @Schema(description = "状态：P 待付定金 / A 已付定金 / B 待付尾款 / D 已完成 / X 已取消，留空查全部")
    @Pattern(regexp = "^$|^[PABDX]$", message = "状态只能是 P、A、B、D、X")
    private String status;

    @Schema(description = "预售日期起（含当天）", example = "2026-12-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "预售日期止（含当天）", example = "2026-12-31")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
}
