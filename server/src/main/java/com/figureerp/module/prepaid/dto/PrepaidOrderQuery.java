package com.figureerp.module.prepaid.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 储值卡购买记录查询条件。
 * <p>
 * keyword 在订单号 / 卡号 / 客户姓名 / 客户电话 / 模板名称里模糊匹配；
 * status 是显示状态：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡（由到期时间与当前时间推导）；
 * 日期区间按<b>购买时间</b>过滤（不是建单时间），方便按售卡日期对账。
 */
@Data
@Schema(description = "储值卡购买记录查询条件")
public class PrepaidOrderQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long size = 10;

    @Schema(description = "关键字：订单号 / 卡号 / 客户姓名 / 客户电话 / 模板名称")
    private String keyword;

    @Schema(description = "显示状态：A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡，留空查全部", example = "A")
    @Pattern(regexp = "^$|^[AELCR]$", message = "状态只能是 A（生效中）、E（已过期）、L（长期有效）、C（已作废）、R（已退卡）")
    private String status;

    @Schema(description = "按储值卡模板过滤", example = "1")
    private Long templateId;

    @Schema(description = "购买日期起（含当天）", example = "2026-12-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "购买日期止（含当天）", example = "2026-12-31")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @Schema(description = "排序：buyTimeDesc 购买时间倒序（默认）/ buyTimeAsc 购买时间正序 / payAmountDesc 实付金额从高到低",
            example = "buyTimeDesc")
    private String sortBy = "buyTimeDesc";
}
