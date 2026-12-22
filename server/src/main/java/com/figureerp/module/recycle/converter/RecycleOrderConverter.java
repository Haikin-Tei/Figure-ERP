package com.figureerp.module.recycle.converter;

import com.figureerp.module.recycle.constant.RecycleItemCondition;
import com.figureerp.module.recycle.constant.RecycleStatus;
import com.figureerp.module.recycle.entity.RecycleOrder;
import com.figureerp.module.recycle.vo.RecycleOrderVO;

/**
 * 回收单实体 → 出参。
 * <p>
 * 操作按钮标识都在这里按「状态 + 当前用户能不能写」算好：
 * 前端只负责显示，不重复写状态机，避免前后端口径漂移。
 */
public final class RecycleOrderConverter {

    private RecycleOrderConverter() {
    }

    /**
     * @param order    实体
     * @param canWrite 当前用户能否维护回收单（销售岗或主管级及以上）
     */
    public static RecycleOrderVO toVO(RecycleOrder order, boolean canWrite) {
        RecycleOrderVO vo = new RecycleOrderVO();
        vo.setId(order.getId());
        vo.setRecycleNo(order.getRecycleNo());
        vo.setCustomerId(order.getCustomerId());
        vo.setCustomerName(order.getCustomerName());
        vo.setCustomerPhone(order.getCustomerPhone());
        vo.setItemName(order.getItemName());
        vo.setItemCondition(order.getItemCondition());
        vo.setItemConditionText(RecycleItemCondition.labelOf(order.getItemCondition()));
        vo.setQuantity(order.getQuantity());
        vo.setExpectedAmount(order.getExpectedAmount());
        vo.setOfferAmount(order.getOfferAmount());
        vo.setPayAmount(order.getPayAmount());
        vo.setExpressCompany(order.getExpressCompany());
        vo.setTrackingNo(order.getTrackingNo());
        vo.setStatus(order.getStatus());
        vo.setStatusText(RecycleStatus.labelOf(order.getStatus()));
        vo.setReceivedTime(order.getReceivedTime());
        vo.setPurchasedTime(order.getPurchasedTime());
        vo.setPayTime(order.getPayTime());
        vo.setRejectReason(order.getRejectReason());
        vo.setRemark(order.getRemark());
        vo.setOperator(order.getOperator());
        vo.setCreateTime(order.getCreateTime());
        vo.setUpdateTime(order.getUpdateTime());

        String status = order.getStatus();
        vo.setCanEdit(canWrite && RecycleStatus.isEditable(status));
        vo.setCanReceive(canWrite && RecycleStatus.PENDING.equals(status));
        vo.setCanInspect(canWrite && RecycleStatus.RECEIVED.equals(status));
        vo.setCanCancel(canWrite && RecycleStatus.isCancelable(status));
        vo.setCanDelete(canWrite && RecycleStatus.isDeletable(status));
        return vo;
    }
}
