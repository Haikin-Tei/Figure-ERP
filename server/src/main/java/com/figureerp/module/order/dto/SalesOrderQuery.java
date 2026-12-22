package com.figureerp.module.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 订单列表查询条件。
 * <p>
 * keyword 在订单号、客户名、客户电话、商品名里模糊匹配：
 * 客服拿着买家报的单号或「那款初音」来问，都能直接搜到。
 * 日期区间按**下单时间**过滤（不是创建时间）——
 * 运营做月度对账时，口径是买家下单那一天。
 */
@Data
@Schema(description = "订单查询条件")
public class SalesOrderQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 500, message = "每页条数不能超过 500")
    private long size = 10;

    @Schema(description = "关键字：订单号 / 客户名 / 客户电话 / 商品名")
    private String keyword;

    @Schema(description = "销售渠道编码：PDD / DOUYIN / MINIAPP / TAOBAO / JD / XHS / WECHAT / OFFLINE / OTHER，留空查全部")
    private String channel;

    @Schema(description = "状态：P 待发货 / S 已发货 / D 已完成 / X 已取消，留空查全部")
    @Pattern(regexp = "^$|^[PSDX]$", message = "状态只能是 P、S、D、X")
    private String status;

    @Schema(description = "下单日期起（含当天）", example = "2026-12-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "下单日期止（含当天）", example = "2026-12-31")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @Schema(description = "大客户 id：只看某个客户的订单，留空查全部", example = "1")
    private Long customerId;
}
