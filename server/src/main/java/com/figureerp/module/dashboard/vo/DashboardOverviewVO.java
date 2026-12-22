package com.figureerp.module.dashboard.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据概览首屏全部数据（{@code GET /api/dashboard/overview} 出参）。
 * <p>
 * 一个请求返回看板所有区块：核心指标、运营速览、出入库趋势、库存分布（品牌 / 仓库两套）、
 * 最新入库记录、最新销售订单。数据量很小（最多 365 个趋势点 + 各 6 条最新记录），
 * 切换趋势天数时整包重取即可，前端不用维护多接口的加载状态。
 */
@Data
@Schema(description = "数据概览总览")
public class DashboardOverviewVO {

    @Schema(description = "出入库趋势天数（本次返回的天数）", example = "30")
    private Integer days;

    @Schema(description = "数据生成时间（服务器当前时间）")
    private LocalDateTime updatedAt;

    @Schema(description = "核心指标（4 张 KPI 卡）")
    private DashboardSummaryVO summary;

    @Schema(description = "运营速览（跨模块待办 / 存量）")
    private DashboardOpsVO ops;

    @Schema(description = "近 N 天出入库趋势（按日期升序，无业务的天补 0）")
    private List<InboundTrendPointVO> inboundTrend;

    @Schema(description = "库存品牌分布（按件数降序）")
    private List<StockDistributionItemVO> stockByBrand;

    @Schema(description = "库存仓库分布（按件数降序）")
    private List<StockDistributionItemVO> stockByWarehouse;

    @Schema(description = "最新入库记录（最多 6 条）")
    private List<RecentInboundVO> recentInbound;

    @Schema(description = "最新销售订单（最多 6 条）")
    private List<RecentOrderVO> recentOrders;
}
