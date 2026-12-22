package com.figureerp.module.auction.converter;

import com.figureerp.module.auction.constant.AuctionItemCondition;
import com.figureerp.module.auction.entity.AuctionOrder;
import com.figureerp.module.auction.vo.AuctionOrderVO;
import com.figureerp.module.order.constant.SalesOrderStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 拍卖订单实体 → 出参。
 * <p>
 * 状态文案沿用销售订单状态机（{@link SalesOrderStatus}），操作按钮标识按
 * 「状态 + 当前用户能不能写」算好：前端只负责显示，不重复写状态机。
 */
public final class AuctionOrderConverter {

    private AuctionOrderConverter() {
    }

    /**
     * @param order    实体
     * @param canWrite 当前用户能否维护拍卖订单（销售岗或主管级及以上）
     */
    public static AuctionOrderVO toVO(AuctionOrder order, boolean canWrite) {
        AuctionOrderVO vo = new AuctionOrderVO();
        vo.setId(order.getId());
        vo.setAuctionNo(order.getAuctionNo());
        vo.setAuctionSession(order.getAuctionSession());
        vo.setAuctionTime(order.getAuctionTime());
        vo.setProductId(order.getProductId());
        vo.setProductName(order.getProductName());
        vo.setProductCode(order.getProductCode());
        Boolean secondHand = order.getSecondHand() == null ? Boolean.TRUE : Boolean.TRUE.equals(order.getSecondHand());
        vo.setSecondHand(secondHand);
        vo.setSecondHandText(secondHand ? "二手" : "全新");
        vo.setItemCondition(order.getItemCondition());
        vo.setItemConditionText(AuctionItemCondition.labelOf(order.getItemCondition()));
        vo.setPrice(money(order.getPrice()));
        vo.setQuantity(order.getQuantity());
        vo.setTotalAmount(money(order.getTotalAmount()));
        vo.setCustomerId(order.getCustomerId());
        vo.setCustomerName(order.getCustomerName());
        vo.setCustomerPhone(order.getCustomerPhone());
        vo.setWarehouseId(order.getWarehouseId());
        vo.setProvince(order.getProvince());
        vo.setCity(order.getCity());
        vo.setDistrict(order.getDistrict());
        vo.setAddressDetail(order.getAddressDetail());
        vo.setReceiverAddress(order.getReceiverAddress());
        vo.setStatus(order.getStatus());
        vo.setStatusText(SalesOrderStatus.labelOf(order.getStatus()));
        vo.setShipTime(order.getShipTime());
        vo.setFinishTime(order.getFinishTime());
        vo.setOperator(order.getOperator());
        vo.setRemark(order.getRemark());
        vo.setCreateTime(order.getCreateTime());
        vo.setUpdateTime(order.getUpdateTime());

        String status = order.getStatus();
        vo.setCanEdit(canWrite && SalesOrderStatus.isEditable(status));
        vo.setCanCancel(canWrite && SalesOrderStatus.isCancelable(status));
        vo.setCanDelete(canWrite && SalesOrderStatus.isDeletable(status));
        String next = SalesOrderStatus.nextOf(status);
        vo.setNextStatus(next);
        vo.setNextStatusText(next == null ? null : actionTextOf(next));
        return vo;
    }

    private static String actionTextOf(String nextStatus) {
        if (SalesOrderStatus.SHIPPED.equals(nextStatus)) {
            return "发货";
        }
        if (SalesOrderStatus.FINISHED.equals(nextStatus)) {
            return "完成";
        }
        return null;
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : value.setScale(2, RoundingMode.HALF_UP);
    }
}
