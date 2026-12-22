package com.figureerp.module.dashboard.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 数据概览查询条件（{@code GET /api/dashboard/overview}）。
 * <p>
 * 目前只有一个参数：出入库趋势看最近多少天（含今天，默认 30 天）。
 * 其他模块（KPI、运营速览、库存分布、最新记录）与天数无关，一次返回。
 */
@Data
@Schema(description = "数据概览查询条件")
public class DashboardQuery {

    @Schema(description = "出入库趋势天数（含今天），默认 30，可选 7 / 30 / 90", example = "30")
    @Min(value = 1, message = "天数不能小于 1")
    @Max(value = 365, message = "天数不能超过 365")
    private Integer days = 30;
}
