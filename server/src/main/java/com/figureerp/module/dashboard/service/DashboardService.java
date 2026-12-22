package com.figureerp.module.dashboard.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.exception.BusinessException;
import com.figureerp.common.result.ResultCode;
import com.figureerp.module.dashboard.dto.DashboardQuery;
import com.figureerp.module.dashboard.mapper.DashboardMapper;
import com.figureerp.module.dashboard.vo.DashboardOpsVO;
import com.figureerp.module.dashboard.vo.DashboardOverviewVO;
import com.figureerp.module.dashboard.vo.DashboardSummaryVO;
import com.figureerp.module.dashboard.vo.InboundTrendPointVO;
import com.figureerp.module.dashboard.vo.RecentInboundVO;
import com.figureerp.module.dashboard.vo.RecentOrderVO;
import com.figureerp.module.order.constant.SalesChannel;
import com.figureerp.module.order.constant.SalesOrderStatus;
import com.figureerp.module.stock.converter.InboundType;
import com.figureerp.module.stock.entity.InboundItem;
import com.figureerp.module.stock.mapper.InboundItemMapper;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据概览（经营数据看板）。
 * <p>
 * 数据全部来自各业务表的实时聚合（{@link DashboardMapper}），不做缓存、不落统计表：
 * 当前数据量小，每次进页面直接算最新值，避免出现「看板数字和列表对不上」。
 * <p>
 * 权限：看板含销售额、库存成本、储值余额等经营数据，只对<b>管理员、总经理、销售主管</b>开放
 * （与前端 {@code canViewDashboard} 同口径：菜单入口 + 路由守卫 + 后端 403 三层拦截）。
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    /** 趋势默认天数 */
    private static final int DEFAULT_DAYS = 30;
    /** 最新记录条数 */
    private static final int RECENT_LIMIT = 6;

    private static final DateTimeFormatter LABEL_FMT = DateTimeFormatter.ofPattern("MM-dd");

    private final DashboardMapper dashboardMapper;
    private final CurrentUserService currentUserService;
    /** 只用来给最新入库记录拼商品摘要（按单批量查一次，避免逐单查询） */
    private final InboundItemMapper inboundItemMapper;

    /** 数据概览总览：一次返回首屏所有区块 */
    public DashboardOverviewVO overview(DashboardQuery query) {
        requireViewer();

        int days = query == null || query.getDays() == null ? DEFAULT_DAYS : query.getDays();
        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime tomorrowStart = today.plusDays(1).atStartOfDay();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        LocalDateTime nextMonthStart = today.withDayOfMonth(1).plusMonths(1).atStartOfDay();

        DashboardOverviewVO vo = new DashboardOverviewVO();
        vo.setDays(days);
        vo.setUpdatedAt(now);
        vo.setSummary(normalizeSummary(dashboardMapper.summary(todayStart, tomorrowStart, monthStart, nextMonthStart)));
        vo.setOps(normalizeOps(dashboardMapper.ops(now)));
        vo.setInboundTrend(buildTrend(days, today, tomorrowStart));
        vo.setStockByBrand(dashboardMapper.stockByBrand());
        vo.setStockByWarehouse(dashboardMapper.stockByWarehouse());
        vo.setRecentInbound(loadRecentInbound(RECENT_LIMIT));
        vo.setRecentOrders(loadRecentOrders(RECENT_LIMIT));
        return vo;
    }

    /* ================= 权限 ================= */

    /** 只有管理员、总经理（管理级）与销售主管可以查看数据概览 */
    private SysUser requireViewer() {
        SysUser me = currentUserService.require();
        String role = me.getRole();
        if (!UserRole.isAdmin(role) && !UserRole.SALES_MANAGER.getCode().equals(role)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有管理员、总经理或销售主管可以查看数据概览");
        }
        return me;
    }

    /* ================= 趋势补零 ================= */

    /**
     * 把 SQL 返回的「有业务的天」铺成连续日期：从 {@code today - (days - 1)} 到今天，缺的天补 0。
     * 折线图横轴必须是等间隔的日期，否则中间空几天会被画成一条直线，看着像数据连续。
     */
    private List<InboundTrendPointVO> buildTrend(int days, LocalDate today, LocalDateTime tomorrowStart) {
        LocalDate startDate = today.minusDays(days - 1L);
        List<InboundTrendPointVO> rows = dashboardMapper.inboundTrend(startDate.atStartOfDay(), tomorrowStart);
        Map<String, InboundTrendPointVO> byDate = new HashMap<>();
        for (InboundTrendPointVO row : rows) {
            byDate.put(row.getDate(), row);
        }

        List<InboundTrendPointVO> trend = new ArrayList<>(days);
        for (LocalDate d = startDate; !d.isAfter(today); d = d.plusDays(1)) {
            String key = d.toString();
            InboundTrendPointVO point = byDate.get(key);
            if (point == null) {
                point = new InboundTrendPointVO();
                point.setDate(key);
                point.setInboundQuantity(0L);
                point.setOutboundQuantity(0L);
                point.setInboundCount(0L);
                point.setOutboundCount(0L);
            }
            point.setLabel(d.format(LABEL_FMT));
            trend.add(point);
        }
        return trend;
    }

    /* ================= 最新入库 ================= */

    /** 最新入库记录 + 商品摘要（与出入库记录列表同口径：第一款名称，多款追加「等 N 款」） */
    private List<RecentInboundVO> loadRecentInbound(int limit) {
        List<RecentInboundVO> list = dashboardMapper.recentInbound(limit);
        if (list == null || list.isEmpty()) {
            return List.of();
        }

        List<Long> ids = list.stream().map(RecentInboundVO::getId).toList();
        List<InboundItem> items = inboundItemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                .in(InboundItem::getInboundId, ids)
                .orderByAsc(InboundItem::getSortNo)
                .orderByAsc(InboundItem::getId));

        Map<Long, List<InboundItem>> itemsByOrder = new LinkedHashMap<>();
        for (InboundItem item : items) {
            itemsByOrder.computeIfAbsent(item.getInboundId(), k -> new ArrayList<>()).add(item);
        }

        for (RecentInboundVO row : list) {
            row.setInboundTypeText(InboundType.labelOf(row.getInboundType()));
            List<InboundItem> orderItems = itemsByOrder.getOrDefault(row.getId(), List.of());
            row.setItemCount(orderItems.size());
            if (!orderItems.isEmpty()) {
                String first = orderItems.get(0).getProductName();
                int count = orderItems.size();
                row.setProductSummary(count == 1 ? first : first + " 等 " + count + " 款");
            }
        }
        return list;
    }

    /* ================= 最新订单 ================= */

    /** 最新销售订单：渠道与状态文案在这里填好，前端直接展示 */
    private List<RecentOrderVO> loadRecentOrders(int limit) {
        List<RecentOrderVO> list = dashboardMapper.recentOrders(limit);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        for (RecentOrderVO row : list) {
            row.setChannelText(SalesChannel.labelOf(row.getChannel()));
            row.setStatusText(SalesOrderStatus.labelOf(row.getStatus()));
        }
        return list;
    }

    /* ================= 空值兜底 ================= */

    /** 聚合 SQL 正常总会返回一行；这里兜底，避免数据异常时前端拿到 null 报错 */
    private DashboardSummaryVO normalizeSummary(DashboardSummaryVO s) {
        if (s == null) {
            s = new DashboardSummaryVO();
        }
        s.setStockQuantity(zero(s.getStockQuantity()));
        s.setStockSkuCount(zero(s.getStockSkuCount()));
        s.setStockCost(money(s.getStockCost()));
        s.setTodayInboundQuantity(zero(s.getTodayInboundQuantity()));
        s.setTodayInboundCount(zero(s.getTodayInboundCount()));
        s.setPendingShipCount(zero(s.getPendingShipCount()));
        s.setPendingShipAmount(money(s.getPendingShipAmount()));
        s.setMonthSalesCount(zero(s.getMonthSalesCount()));
        s.setMonthSalesQuantity(zero(s.getMonthSalesQuantity()));
        s.setMonthSalesAmount(money(s.getMonthSalesAmount()));
        return s;
    }

    private DashboardOpsVO normalizeOps(DashboardOpsVO o) {
        if (o == null) {
            o = new DashboardOpsVO();
        }
        o.setPendingInboundCount(zero(o.getPendingInboundCount()));
        o.setPendingRecycleCount(zero(o.getPendingRecycleCount()));
        o.setActivePrepaidCount(zero(o.getActivePrepaidCount()));
        o.setPrepaidBalance(money(o.getPrepaidBalance()));
        o.setCustomerCount(zero(o.getCustomerCount()));
        o.setProductCount(zero(o.getProductCount()));
        return o;
    }

    private static long zero(Long value) {
        return value == null ? 0L : value;
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
