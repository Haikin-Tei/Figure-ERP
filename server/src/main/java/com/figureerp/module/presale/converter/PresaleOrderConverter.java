package com.figureerp.module.presale.converter;

import com.figureerp.common.util.PrivacyUtil;
import com.figureerp.module.presale.constant.PresaleStatus;
import com.figureerp.module.presale.entity.PresaleOrder;
import com.figureerp.module.presale.vo.PresaleOrderVO;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 预售订单实体 → 出参。
 * <p>
 * 状态文案、金额与操作按钮标识都集中在这里：前端只负责显示，
 * 不重复写状态机，避免前后端口径漂移。
 */
public final class PresaleOrderConverter {

    private PresaleOrderConverter() {
    }

    /**
     * @param order       实体
     * @param canWrite    当前用户能否维护预售订单（销售岗或主管级及以上）
     * @param exposePhone 是否下发完整客户电话：列表（PRS-01）传 false 只给掩码，详情（PRS-04）传 true
     */
    public static PresaleOrderVO toVO(PresaleOrder order, boolean canWrite, boolean exposePhone) {
        PresaleOrderVO vo = new PresaleOrderVO();
        vo.setId(order.getId());
        vo.setPresaleNo(order.getPresaleNo());
        vo.setPresaleTime(order.getPresaleTime());
        vo.setProductId(order.getProductId());
        vo.setProductName(order.getProductName());
        vo.setProductCode(order.getProductCode());
        vo.setQuantity(order.getQuantity());
        vo.setUnitPrice(money(order.getUnitPrice()));
        vo.setTotalAmount(money(order.getTotalAmount()));
        vo.setDepositAmount(money(order.getDepositAmount()));
        vo.setBalanceAmount(money(order.getBalanceAmount()));
        vo.setArrivalNote(order.getArrivalNote());
        vo.setCustomerId(order.getCustomerId());
        vo.setCustomerName(order.getCustomerName());
        vo.setCustomerPhone(exposePhone ? order.getCustomerPhone() : null);
        vo.setCustomerPhoneMasked(PrivacyUtil.maskPhone(order.getCustomerPhone()));
        vo.setWarehouseId(order.getWarehouseId());
        vo.setProvince(order.getProvince());
        vo.setCity(order.getCity());
        vo.setDistrict(order.getDistrict());
        vo.setAddressDetail(order.getAddressDetail());
        vo.setReceiverAddress(order.getReceiverAddress());
        vo.setStatus(order.getStatus());
        vo.setStatusText(PresaleStatus.labelOf(order.getStatus()));
        vo.setDepositTime(order.getDepositTime());
        vo.setArrivalTime(order.getArrivalTime());
        vo.setBalanceTime(order.getBalanceTime());
        vo.setFinishTime(order.getFinishTime());
        vo.setCancelTime(order.getCancelTime());
        vo.setCancelReason(order.getCancelReason());
        vo.setOperator(order.getOperator());
        vo.setRemark(order.getRemark());
        vo.setCreateTime(order.getCreateTime());
        vo.setUpdateTime(order.getUpdateTime());

        String status = order.getStatus();
        vo.setCanEdit(canWrite && PresaleStatus.isEditable(status));
        vo.setCanCancel(canWrite && PresaleStatus.isCancelable(status));
        vo.setCanDelete(canWrite && PresaleStatus.isDeletable(status));
        vo.setNextStatus(PresaleStatus.nextOf(status));
        vo.setNextStatusText(PresaleStatus.nextActionLabelOf(status));
        return vo;
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : value.setScale(2, RoundingMode.HALF_UP);
    }
}
