package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 物流单列表查询条件。
 * <p>
 * keyword 会在单号、运单号、收件人、电话、商品名称里模糊匹配：
 * 客服拿着客户报的运单号或商品名来问「到哪了」，都能直接搜到。
 */
@Data
@Schema(description = "物流单查询条件")
public class LogisticsOrderQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 500, message = "每页条数不能超过 500")
    private long size = 10;

    @Schema(description = "关键字：单号 / 运单号 / 收件人 / 电话 / 商品名")
    private String keyword;

    @Schema(description = "状态：C 已创建 / T 运输中 / A 已到达 / X 已取消，留空查全部")
    @Pattern(regexp = "^$|^[CTAX]$", message = "状态只能是 C、T、A、X")
    private String status;

    @Schema(description = "物流供应商编码：SF / JD / ZTO / YTO / YUNDA / STO / JTSD / EMS")
    private String supplierCode;

    @Schema(description = "创建日期起（含当天）", example = "2026-11-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "创建日期止（含当天）", example = "2026-11-30")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
}
