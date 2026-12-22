package com.figureerp.module.recycle.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 回收单列表查询条件。
 * <p>
 * keyword 在回收单号 / 客户姓名 / 客户电话 / 商品名称 / 快递单号里模糊匹配：
 * 客户打电话来问「我寄的那个初音收到没」，报名字、单号或快递单号都能搜到。
 * 日期区间按<b>建单时间</b>过滤（不是收货或收购时间），方便按录入日期对账。
 */
@Data
@Schema(description = "回收单查询条件")
public class RecycleOrderQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long size = 10;

    @Schema(description = "关键字：回收单号 / 客户姓名 / 客户电话 / 商品名称 / 快递单号")
    private String keyword;

    @Schema(description = "状态：P 待收货 / R 待验货 / D 已收购 / J 已退回 / X 已取消，留空查全部")
    @Pattern(regexp = "^$|^[PRDJX]$", message = "状态只能是 P、R、D、J、X")
    private String status;

    @Schema(description = "成色：MISB / OPENED / DISPLAYED / DAMAGED，留空查全部")
    @Pattern(regexp = "^$|^(MISB|OPENED|DISPLAYED|DAMAGED)$",
            message = "成色只能是 MISB、OPENED、DISPLAYED、DAMAGED")
    private String itemCondition;

    @Schema(description = "建单日期起（含当天）", example = "2026-12-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "建单日期止（含当天）", example = "2026-12-31")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @Schema(description = "排序：createDesc 最近建单（默认）/ createAsc 最早建单 / payAmountDesc 收购价从高到低",
            example = "createDesc")
    private String sortBy = "createDesc";
}
