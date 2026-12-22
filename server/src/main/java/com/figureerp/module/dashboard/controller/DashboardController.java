package com.figureerp.module.dashboard.controller;

import com.figureerp.common.result.Result;
import com.figureerp.module.dashboard.dto.DashboardQuery;
import com.figureerp.module.dashboard.service.DashboardService;
import com.figureerp.module.dashboard.vo.DashboardOverviewVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数据概览接口（首页 → 数据概览 {@code /dashboard}）。
 * <p>
 * 看板含销售额、库存成本、储值余额等经营数据，只对管理员、总经理、销售主管开放；
 * 其他角色调用返回 {@code 403}（前端菜单与路由守卫同口径）。
 */
@Tag(name = "数据概览", description = "经营数据看板：核心指标 / 运营速览 / 出入库趋势 / 库存分布 / 最新入库与订单")
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @Operation(summary = "数据概览总览",
            description = "一次返回看板全部数据；days 控制出入库趋势天数（默认 30，1~365）。仅管理员 / 总经理 / 销售主管可查看")
    @GetMapping("/overview")
    public Result<DashboardOverviewVO> overview(@Valid DashboardQuery query) {
        return Result.success(dashboardService.overview(query));
    }
}
