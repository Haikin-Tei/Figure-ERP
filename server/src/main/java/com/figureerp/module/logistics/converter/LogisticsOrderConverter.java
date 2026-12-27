package com.figureerp.module.logistics.converter;

import com.figureerp.common.constant.LogisticsSupplier;
import com.figureerp.module.logistics.constant.LogisticsOrderStatus;
import com.figureerp.module.logistics.entity.LogisticsOrder;
import com.figureerp.module.logistics.entity.LogisticsOrderItem;
import com.figureerp.module.logistics.vo.LogisticsOrderItemVO;
import com.figureerp.module.logistics.vo.LogisticsOrderVO;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 物流单实体 → 出参，以及地址、重量等展示文案的拼装。
 * <p>
 * 文案逻辑集中在这里，列表页与详情抽屉共用一套，避免同一个地址在两个地方显示成两种样子。
 */
public final class LogisticsOrderConverter {

    private LogisticsOrderConverter() {
    }

    public static LogisticsOrderVO toVO(LogisticsOrder order) {
        LogisticsOrderVO vo = new LogisticsOrderVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setSupplierCode(order.getSupplierCode());
        vo.setSupplierName(supplierName(order.getSupplierCode()));
        vo.setWaybillNo(order.getWaybillNo());
        vo.setSourceType(order.getSourceType());
        vo.setSourceTypeText(sourceTypeText(order.getSourceType()));
        vo.setSourceId(order.getSourceId());
        vo.setSourceNo(order.getSourceNo());
        vo.setStatus(order.getStatus());
        vo.setStatusText(LogisticsOrderStatus.labelOf(order.getStatus()));

        vo.setOriginProvince(order.getOriginProvince());
        vo.setOriginCity(order.getOriginCity());
        vo.setOriginDistrict(order.getOriginDistrict());
        vo.setOriginLabel(regionLabel(order.getOriginProvince(), order.getOriginCity(), order.getOriginDistrict()));

        vo.setDestProvince(order.getDestProvince());
        vo.setDestCity(order.getDestCity());
        vo.setDestDistrict(order.getDestDistrict());
        vo.setDestAddress(order.getDestAddress());
        vo.setDestLabel(regionLabel(order.getDestProvince(), order.getDestCity(), order.getDestDistrict()));

        vo.setReceiverName(order.getReceiverName());
        vo.setReceiverPhone(order.getReceiverPhone());

        vo.setTotalQuantity(order.getTotalQuantity());
        vo.setTotalWeight(order.getTotalWeight());
        vo.setWeightLabel(weightLabel(order.getTotalWeight()));
        vo.setFreightAmount(order.getFreightAmount());

        vo.setShipTime(order.getShipTime());
        vo.setArriveTime(order.getArriveTime());
        vo.setOperator(order.getOperator());
        vo.setRemark(order.getRemark());
        vo.setCreateTime(order.getCreateTime());
        vo.setUpdateTime(order.getUpdateTime());

        // 按钮开关与 Service 的写操作判定同源：这里能点的，接口那边一定放行
        String status = order.getStatus();
        vo.setCanEdit(LogisticsOrderStatus.isEditable(status));
        vo.setCanDelete(LogisticsOrderStatus.isEditable(status));
        vo.setCanCancel(LogisticsOrderStatus.isCancelable(status));
        String next = LogisticsOrderStatus.nextOf(status);
        vo.setNextStatus(next);
        vo.setNextStatusText(next == null ? null : actionTextOf(next));
        return vo;
    }

    public static LogisticsOrderItemVO toItemVO(LogisticsOrderItem item) {
        LogisticsOrderItemVO vo = new LogisticsOrderItemVO();
        vo.setId(item.getId());
        vo.setProductId(item.getProductId());
        vo.setProductName(item.getProductName());
        vo.setProductCode(item.getProductCode());
        vo.setQuantity(item.getQuantity());
        vo.setUnitWeight(item.getUnitWeight());
        int qty = item.getQuantity() == null ? 0 : item.getQuantity();
        int unit = item.getUnitWeight() == null ? 0 : item.getUnitWeight();
        int total = qty * unit;
        vo.setTotalWeight(total);
        vo.setWeightLabel(weightLabel(total));
        vo.setRemark(item.getRemark());
        return vo;
    }

    /** 供应商名称；未填供应商时给一句可读的兜底，而不是空白 */
    public static String supplierName(String supplierCode) {
        if (!StringUtils.hasText(supplierCode)) {
            return "未指定";
        }
        return LogisticsSupplier.labelOf(supplierCode);
    }

    /** 来源类型文案：空 / 未知按「手工单」兜底，避免迁移前的老单选不出标签 */
    public static String sourceTypeText(String sourceType) {
        if ("S".equals(sourceType)) {
            return "销售订单";
        }
        if ("T".equals(sourceType)) {
            return "转储单";
        }
        if ("R".equals(sourceType)) {
            return "回收单";
        }
        return "手工单";
    }

    /**
     * 行政区文案：直辖市省市同名时只显示一次。
     * 例如上海市/上海市/浦东新区 → 「上海市 浦东新区」，而不是「上海市 上海市 浦东新区」。
     */
    public static String regionLabel(String province, String city, String district) {
        String p = trimToNull(province);
        String c = trimToNull(city);
        String d = trimToNull(district);

        List<String> parts = new ArrayList<>(3);
        if (p != null) {
            parts.add(p);
        }
        if (c != null && !c.equals(p)) {
            parts.add(c);
        }
        if (d != null && !d.equals(c) && !d.equals(p)) {
            parts.add(d);
        }
        return parts.isEmpty() ? "—" : String.join(" ", parts);
    }

    /**
     * 重量文案：不足 1kg 用克（850 g），超过用千克（1.25 kg）。
     * 少于 1kg 的包裹显示「0.85 kg」不够直观，仓库称重时看的是克。
     */
    public static String weightLabel(Integer grams) {
        if (grams == null || grams <= 0) {
            return "—";
        }
        if (grams < 1000) {
            return grams + " g";
        }
        BigDecimal kg = BigDecimal.valueOf(grams)
                .divide(BigDecimal.valueOf(1000), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros();
        return kg.toPlainString() + " kg";
    }

    /** 目标状态对应的操作按钮文案 */
    public static String actionTextOf(String targetStatus) {
        if (LogisticsOrderStatus.IN_TRANSIT.equals(targetStatus)) {
            return "发货";
        }
        if (LogisticsOrderStatus.ARRIVED.equals(targetStatus)) {
            return "确认到达";
        }
        if (LogisticsOrderStatus.CANCELLED.equals(targetStatus)) {
            return "取消";
        }
        return "更新状态";
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
