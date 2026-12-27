package com.figureerp.module.logistics.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.figureerp.common.constant.UserRole;
import com.figureerp.common.result.PageResult;
import com.figureerp.common.util.PrivacyUtil;
import com.figureerp.module.logistics.constant.LogisticsOrderStatus;
import com.figureerp.module.logistics.converter.LogisticsOrderConverter;
import com.figureerp.module.logistics.dto.LogisticsTaskQuery;
import com.figureerp.module.logistics.entity.LogisticsOrder;
import com.figureerp.module.logistics.entity.LogisticsOrderItem;
import com.figureerp.module.logistics.mapper.LogisticsOrderItemMapper;
import com.figureerp.module.logistics.mapper.LogisticsOrderMapper;
import com.figureerp.module.logistics.mapper.LogisticsTaskMapper;
import com.figureerp.module.logistics.mapper.LogisticsTaskRow;
import com.figureerp.module.logistics.vo.LogisticsTaskSummaryVO;
import com.figureerp.module.logistics.vo.LogisticsTaskVO;
import com.figureerp.module.order.constant.SalesOrderStatus;
import com.figureerp.module.order.entity.SalesOrder;
import com.figureerp.module.order.entity.SalesOrderItem;
import com.figureerp.module.order.mapper.SalesOrderItemMapper;
import com.figureerp.module.order.mapper.SalesOrderMapper;
import com.figureerp.module.product.entity.FigureProduct;
import com.figureerp.module.product.mapper.FigureProductMapper;
import com.figureerp.module.recycle.constant.RecycleStatus;
import com.figureerp.module.recycle.entity.RecycleOrder;
import com.figureerp.module.recycle.mapper.RecycleOrderMapper;
import com.figureerp.module.system.entity.SysUser;
import com.figureerp.module.system.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 物流单列表（混合任务）查询 + 统计。
 * <p>
 * 列表把上游两块业务的「待物流处理」单据和已生成的物流单拼在一起：
 * <ul>
 *   <li>销售订单待发货（P）：点「发货物流」后生成物流单并自动把销售单置为已发货；</li>
 *   <li>物流单（含销售来源与历史手工单）：确认到达 / 发货 / 编辑 / 取消；</li>
 *   <li>回收单（退货）待收货（P）/ 待验货（R）：待收货点「确认接收」进入待验货。</li>
 * </ul>
 * 分页由 SQL UNION ALL 在数据库侧完成（见 {@link LogisticsTaskMapper}），
 * 当前页再批量补齐明细摘要与销售行重量，避免 N+1 查询。
 * <p>
 * 权限：查询对所有登录用户开放（客服、销售也要查件）；
 * 「发货物流」与物流单写操作只给物流岗与管理级，「确认接收」额外允许销售岗与主管级
 * （与回收单自身写权限同口径），返回给前端的 canShip / canConfirmReceive 已按当前用户算好。
 */
@Service
@RequiredArgsConstructor
public class LogisticsTaskService {

    private final LogisticsTaskMapper taskMapper;
    private final LogisticsOrderMapper logisticsOrderMapper;
    private final LogisticsOrderItemMapper logisticsOrderItemMapper;
    private final SalesOrderMapper salesOrderMapper;
    private final SalesOrderItemMapper salesOrderItemMapper;
    private final RecycleOrderMapper recycleOrderMapper;
    private final FigureProductMapper productMapper;
    private final CurrentUserService currentUserService;

    /** 混合任务分页列表 */
    public PageResult<LogisticsTaskVO> pageTasks(LogisticsTaskQuery query) {
        SysUser me = currentUserService.require();
        boolean canOperateLogistics = canMaintainLogistics(me);
        boolean canReceiveReturn = canConfirmReturn(me);

        String keyword = trimToNull(query.getKeyword());
        String status = trimToNull(query.getStatus());
        String sourceType = trimToNull(query.getSourceType());
        LocalDateTime start = query.getStartDate() == null ? null : query.getStartDate().atStartOfDay();
        // 用「次日零点前」而不是 <= 当天零点，否则最后一天的记录会被漏掉
        LocalDateTime end = query.getEndDate() == null ? null : query.getEndDate().plusDays(1).atStartOfDay();

        long size = Math.max(1, query.getSize());
        long page = Math.max(1, query.getPage());
        long total = taskMapper.countTasks(keyword, status, sourceType, start, end);
        if (total == 0) {
            return PageResult.empty(page, size);
        }

        long offset = (page - 1) * size;
        List<LogisticsTaskRow> rows = taskMapper.pageTasks(keyword, status, sourceType, start, end, offset, size);
        List<LogisticsTaskVO> vos = rows.stream()
                .map(row -> toVO(row, canOperateLogistics, canReceiveReturn))
                .collect(Collectors.toList());
        enrich(vos);

        long pages = (total + size - 1) / size;
        return new PageResult<>(vos, total, page, size, pages);
    }

    /** 统计卡：与列表默认口径一致（销售待发货 + 物流单 C/T/A/X + 回收 P/R） */
    public LogisticsTaskSummaryVO taskSummary() {
        currentUserService.require();

        long pendingShip = salesOrderMapper.selectCount(Wrappers.<SalesOrder>lambdaQuery()
                .eq(SalesOrder::getStatus, SalesOrderStatus.PENDING));
        long pendingReceive = recycleOrderMapper.selectCount(Wrappers.<RecycleOrder>lambdaQuery()
                .eq(RecycleOrder::getStatus, RecycleStatus.PENDING));
        long receivedReturn = recycleOrderMapper.selectCount(Wrappers.<RecycleOrder>lambdaQuery()
                .eq(RecycleOrder::getStatus, RecycleStatus.RECEIVED));
        long created = countLogisticsByStatus(LogisticsOrderStatus.CREATED);
        long inTransit = countLogisticsByStatus(LogisticsOrderStatus.IN_TRANSIT);
        long arrived = countLogisticsByStatus(LogisticsOrderStatus.ARRIVED);
        long cancelled = countLogisticsByStatus(LogisticsOrderStatus.CANCELLED);

        LogisticsTaskSummaryVO vo = new LogisticsTaskSummaryVO();
        vo.setPendingShip(pendingShip);
        vo.setPendingReceive(pendingReceive);
        vo.setReceivedReturn(receivedReturn);
        vo.setCreated(created);
        vo.setInTransit(inTransit);
        vo.setArrived(arrived);
        vo.setCancelled(cancelled);
        vo.setTotal(pendingShip + pendingReceive + receivedReturn + created + inTransit + arrived + cancelled);

        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        vo.setMonthCreated(logisticsOrderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                .ge(LogisticsOrder::getCreateTime, monthStart)));
        vo.setMonthArrived(logisticsOrderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                .eq(LogisticsOrder::getStatus, LogisticsOrderStatus.ARRIVED)
                .ge(LogisticsOrder::getArriveTime, monthStart)));
        return vo;
    }

    /* ================= 行 → VO ================= */

    private LogisticsTaskVO toVO(LogisticsTaskRow row, boolean canOperateLogistics, boolean canReceiveReturn) {
        LogisticsTaskVO vo = new LogisticsTaskVO();
        String kind = row.getKind();
        vo.setKind(kind);
        vo.setKey(kind + "-" + (row.getLogisticsId() != null ? row.getLogisticsId() : row.getSourceId()));
        vo.setSourceType(row.getSourceType());
        vo.setSourceTypeText(LogisticsOrderConverter.sourceTypeText(row.getSourceType()));
        vo.setSourceId(row.getSourceId());
        vo.setSourceNo(row.getSourceNo());
        vo.setLogisticsId(row.getLogisticsId());
        vo.setOrderNo(row.getOrderNo());
        vo.setStatus(row.getStatus());
        vo.setStatusText(statusText(kind, row.getStatus()));

        // 电话：物流单库内是录入的完整号码（原页面即展示完整号码）；销售 / 回收虚拟行列表只给掩码
        vo.setReceiverPhoneMasked(PrivacyUtil.maskPhone(row.getReceiverPhone()));
        if ("LOGISTICS".equals(kind)) {
            vo.setReceiverPhone(row.getReceiverPhone());
            vo.setSupplierCode(row.getSupplierCode());
            vo.setSupplierName(LogisticsOrderConverter.supplierName(row.getSupplierCode()));
            vo.setWaybillNo(row.getWaybillNo());
        } else if ("RETURN".equals(kind)) {
            vo.setExpressCompany(row.getExpressCompany());
            vo.setTrackingNo(row.getTrackingNo());
        }

        vo.setOriginProvince(row.getOriginProvince());
        vo.setOriginCity(row.getOriginCity());
        vo.setOriginDistrict(row.getOriginDistrict());
        vo.setOriginWarehouseName(row.getOriginWarehouseName());
        vo.setOriginWarehouseAddress(row.getOriginWarehouseAddress());
        vo.setDestProvince(row.getDestProvince());
        vo.setDestCity(row.getDestCity());
        vo.setDestDistrict(row.getDestDistrict());
        vo.setDestAddress(row.getDestAddress());
        vo.setReceiverName(row.getReceiverName());
        vo.setTotalQuantity(row.getTotalQuantity());
        vo.setTotalWeight(row.getTotalWeight());
        vo.setWeightLabel(LogisticsOrderConverter.weightLabel(row.getTotalWeight()));
        vo.setFreightAmount(row.getFreightAmount());
        vo.setOperator(row.getOperatorName());
        vo.setRemark(row.getRemark());
        vo.setOrderTime(row.getOrderTime());
        vo.setShipTime(row.getShipTime());
        vo.setArriveTime(row.getArriveTime());
        vo.setReceivedTime(row.getReceivedTime());
        vo.setCreateTime(row.getCreateTime());

        if ("LOGISTICS".equals(kind)) {
            vo.setOriginLabel(looseRegionLabel(row.getOriginProvince(), row.getOriginCity(), row.getOriginDistrict()));
            vo.setDestLabel(looseRegionLabel(row.getDestProvince(), row.getDestCity(), row.getDestDistrict()));
            vo.setCanEdit(LogisticsOrderStatus.isEditable(row.getStatus()));
            vo.setCanDelete(LogisticsOrderStatus.isEditable(row.getStatus()));
            vo.setCanCancel(LogisticsOrderStatus.isCancelable(row.getStatus()));
            String next = LogisticsOrderStatus.nextOf(row.getStatus());
            vo.setNextStatus(next);
            vo.setNextStatusText(next == null ? null : LogisticsOrderConverter.actionTextOf(next));
            vo.setCanShip(false);
            vo.setCanConfirmReceive(false);
        } else if ("SALE".equals(kind)) {
            // 发货地取发货仓（销售单上只有 warehouse_id，不拆省市区）；收货地按省市区拼，空则退回完整地址
            vo.setOriginLabel(StringUtils.hasText(row.getOriginWarehouseName())
                    ? row.getOriginWarehouseName() : "发货仓");
            String destLabel = looseRegionLabel(row.getDestProvince(), row.getDestCity(), row.getDestDistrict());
            if ("—".equals(destLabel) && StringUtils.hasText(row.getReceiverAddress())) {
                // 销售单缺结构化省市区时退回完整地址，详情行不再重复一遍
                destLabel = row.getReceiverAddress();
                vo.setDestAddress(null);
            } else if (destLabel.equals(vo.getDestAddress())) {
                // 没有门牌号（address_detail 为空，退回的整串就是省市区）时也别在详情行重复
                vo.setDestAddress(null);
            }
            vo.setDestLabel(destLabel);
            vo.setCanShip("PENDING_SHIP".equals(row.getStatus()) && canOperateLogistics);
            vo.setCanConfirmReceive(false);
            vo.setCanEdit(false);
            vo.setCanCancel(false);
            vo.setCanDelete(false);
        } else {
            // RETURN：客户寄回工作室，收货方固定是工作室；退货信息本身来自回收单
            vo.setOriginLabel("客户寄回");
            vo.setDestLabel("工作室");
            vo.setCanShip(false);
            vo.setCanConfirmReceive("PENDING_RECEIVE".equals(row.getStatus()) && canReceiveReturn);
            vo.setCanEdit(false);
            vo.setCanCancel(false);
            vo.setCanDelete(false);
            vo.setItemCount(1);
            vo.setProductSummary(StringUtils.hasText(row.getItemName()) ? row.getItemName() : "—");
        }
        return vo;
    }

    /** 统一状态文案：物流单走 LogisticsOrderStatus；销售待发货固定；回收区分待接收 / 已接收 */
    private String statusText(String kind, String status) {
        if ("LOGISTICS".equals(kind)) {
            return LogisticsOrderStatus.labelOf(status);
        }
        if ("SALE".equals(kind)) {
            return "待发货";
        }
        return "PENDING_RECEIVE".equals(status) ? "待接收" : "已接收";
    }

    /**
     * 给当前页补明细摘要（几款 / 前两款名称）与销售行的重量估算。
     * <p>
     * 销售行还没有物流单，重量按销售明细 × 商品档案带盒重量现算（商品已删或未建档按 0），
     * 这样列表里「件数 · 重量」不会出现整列空着。
     */
    private void enrich(List<LogisticsTaskVO> vos) {
        if (vos == null || vos.isEmpty()) {
            return;
        }
        List<Long> saleIds = vos.stream()
                .filter(v -> "SALE".equals(v.getKind()) && v.getSourceId() != null)
                .map(LogisticsTaskVO::getSourceId).toList();
        List<Long> logisticsIds = vos.stream()
                .filter(v -> "LOGISTICS".equals(v.getKind()) && v.getLogisticsId() != null)
                .map(LogisticsTaskVO::getLogisticsId).toList();

        Map<Long, List<SalesOrderItem>> salesItems = new HashMap<>();
        Map<Long, Integer> salesWeight = new HashMap<>();
        if (!saleIds.isEmpty()) {
            List<SalesOrderItem> all = salesOrderItemMapper.selectList(Wrappers.<SalesOrderItem>lambdaQuery()
                    .in(SalesOrderItem::getOrderId, saleIds)
                    .orderByAsc(SalesOrderItem::getSortNo)
                    .orderByAsc(SalesOrderItem::getId));
            salesItems = all.stream().collect(Collectors.groupingBy(SalesOrderItem::getOrderId));
            Set<Long> productIds = all.stream().map(SalesOrderItem::getProductId)
                    .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
            if (!productIds.isEmpty()) {
                Map<Long, Integer> weightByProduct = productMapper.selectBatchIds(productIds).stream()
                        .collect(Collectors.toMap(FigureProduct::getId,
                                p -> p.getWeightWithBox() == null ? 0 : p.getWeightWithBox()));
                for (SalesOrderItem item : all) {
                    int unit = weightByProduct.getOrDefault(item.getProductId(), 0);
                    int qty = item.getQuantity() == null ? 0 : item.getQuantity();
                    salesWeight.merge(item.getOrderId(), unit * qty, Integer::sum);
                }
            }
        }

        Map<Long, List<LogisticsOrderItem>> logisticsItems = new HashMap<>();
        if (!logisticsIds.isEmpty()) {
            logisticsItems = logisticsOrderItemMapper.selectList(Wrappers.<LogisticsOrderItem>lambdaQuery()
                            .in(LogisticsOrderItem::getLogisticsId, logisticsIds)
                            .orderByAsc(LogisticsOrderItem::getSortNo)
                            .orderByAsc(LogisticsOrderItem::getId))
                    .stream().collect(Collectors.groupingBy(LogisticsOrderItem::getLogisticsId));
        }

        for (LogisticsTaskVO vo : vos) {
            if ("SALE".equals(vo.getKind())) {
                List<SalesOrderItem> items = salesItems.getOrDefault(vo.getSourceId(), List.of());
                vo.setItemCount(items.size());
                vo.setProductSummary(summaryOf(items.stream().map(SalesOrderItem::getProductName).toList()));
                int weight = salesWeight.getOrDefault(vo.getSourceId(), 0);
                vo.setTotalWeight(weight);
                vo.setWeightLabel(LogisticsOrderConverter.weightLabel(weight));
            } else if ("LOGISTICS".equals(vo.getKind())) {
                List<LogisticsOrderItem> items = logisticsItems.getOrDefault(vo.getLogisticsId(), List.of());
                vo.setItemCount(items.size());
                vo.setProductSummary(summaryOf(items.stream().map(LogisticsOrderItem::getProductName).toList()));
            }
        }
    }

    /** 摘要：同一款多行只显示一次；最多前两款名称，超出用「等 N 款」概括；空明细给「—」 */
    private String summaryOf(List<String> names) {
        if (names == null || names.isEmpty()) {
            return "—";
        }
        List<String> distinct = names.stream().filter(StringUtils::hasText).distinct().toList();
        if (distinct.isEmpty()) {
            return "—";
        }
        String joined = distinct.stream().limit(2).collect(Collectors.joining("、"));
        return distinct.size() > 2 ? joined + " 等 " + distinct.size() + " 款" : joined;
    }

    /**
     * 行政区文案（混合列表口径）：跳过空值与「市辖区 / 县」这类占位层，
     * 避免销售单上的「北京市 市辖区 西城区」原样显示出来。
     */
    private static String looseRegionLabel(String province, String city, String district) {
        String p = trimToNull(province);
        String c = trimToNull(city);
        String d = trimToNull(district);
        List<String> parts = new ArrayList<>(3);
        if (p != null) {
            parts.add(p);
        }
        if (c != null && !c.equals(p) && !c.equals("市辖区") && !c.equals("县")
                && !c.equals("省直辖县级行政区划") && !c.equals("自治区直辖县级行政区划")) {
            parts.add(c);
        }
        if (d != null && !d.equals(p) && !d.equals(c)) {
            parts.add(d);
        }
        return parts.isEmpty() ? "—" : String.join(" ", parts);
    }

    private long countLogisticsByStatus(String status) {
        return logisticsOrderMapper.selectCount(Wrappers.<LogisticsOrder>lambdaQuery()
                .eq(LogisticsOrder::getStatus, status));
    }

    private boolean canMaintainLogistics(SysUser user) {
        String role = user.getRole();
        return UserRole.isLogistics(role) || UserRole.isAdmin(role);
    }

    private boolean canConfirmReturn(SysUser user) {
        String role = user.getRole();
        return canMaintainLogistics(user) || UserRole.isSales(role) || UserRole.canManage(role);
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
