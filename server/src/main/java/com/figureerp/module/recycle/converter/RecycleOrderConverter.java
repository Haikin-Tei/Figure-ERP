package com.figureerp.module.recycle.converter;

import com.figureerp.common.util.PrivacyUtil;
import com.figureerp.module.recycle.constant.RecycleItemCondition;
import com.figureerp.module.recycle.constant.RecycleStatus;
import com.figureerp.module.recycle.entity.RecycleOrder;
import com.figureerp.module.recycle.vo.RecycleOrderVO;

/**
 * 回收单实体 → 出参。
 * <p>
 * 操作按钮标识都在这里按「状态 + 当前用户能不能写」算好：
 * 前端只负责显示，不重复写状态机，避免前后端口径漂移。
 * <p>
 * 客户电话按出口脱敏：列表（{@code exposePhone = false}）不下发完整号码、只给
 * {@code customerPhoneMasked}；详情（{@code exposePhone = true}）返回完整号码，
 * 供列表「小眼睛」按需查看与编辑回填。
 */
public final class RecycleOrderConverter {

    private RecycleOrderConverter() {
    }

    /**
     * @param order       实体
     * @param canWrite    当前用户能否维护回收单（销售岗或主管级及以上）
     * @param exposePhone 是否下发完整客户电话（列表 false / 详情 true）
     */
    public static RecycleOrderVO toVO(RecycleOrder order, boolean canWrite, boolean exposePhone) {
        RecycleOrderVO vo = new RecycleOrderVO();
        vo.setId(order.getId());
        vo.setRecycleNo(order.getRecycleNo());
        vo.setImageUrl(order.getImageUrl());
        vo.setCustomerId(order.getCustomerId());
        vo.setCustomerName(order.getCustomerName());
        vo.setCustomerPhone(exposePhone ? order.getCustomerPhone() : null);
        vo.setCustomerPhoneMasked(PrivacyUtil.maskPhone(order.getCustomerPhone()));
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
