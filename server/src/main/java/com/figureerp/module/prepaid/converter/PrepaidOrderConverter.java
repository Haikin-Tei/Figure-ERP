package com.figureerp.module.prepaid.converter;

import com.figureerp.module.prepaid.constant.PrepaidCardStatus;
import com.figureerp.module.prepaid.constant.PrepaidRefundType;
import com.figureerp.module.prepaid.entity.PrepaidCardOrder;
import com.figureerp.module.prepaid.vo.PrepaidOrderVO;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 售卡订单实体 → 出参。
 * <p>
 * 展示状态（生效中 / 已过期 / 长期有效 / 已作废 / 已退卡）按「数据库状态 + 到期时间 + 当前时间」
 * 统一推导；消费 / 余额 / 折扣 / 应退金额与试算共用 {@link PrepaidRefundCalculator}；
 * 操作按钮标识（canExtend / canCancel / canDelete / canConsume / canRollback / canRefund）
 * 按权限与状态算好，与后端 Service 的校验规则同源。
 */
public final class PrepaidOrderConverter {

    private PrepaidOrderConverter() {
    }

    /**
     * @param o        售卡订单实体
     * @param canWrite 当前用户能否维护储值卡订单 / 售后（销售岗或主管级及以上）
     * @param now      统一取一次当前时间，避免同一页每条记录的时间基准漂移
     */
    public static PrepaidOrderVO toVO(PrepaidCardOrder o, boolean canWrite, LocalDateTime now) {
        PrepaidOrderVO vo = new PrepaidOrderVO();
        vo.setId(o.getId());
        vo.setOrderNo(o.getOrderNo());
        vo.setCardNo(o.getCardNo());
        vo.setTemplateId(o.getTemplateId());
        vo.setTemplateName(o.getTemplateName());
        BigDecimal pay = joinZero(o.getPayAmount());
        BigDecimal bonus = joinZero(o.getBonusAmount());
        vo.setPayAmount(pay);
        vo.setBonusAmount(bonus);
        vo.setTotalAmount(pay.add(bonus));
        vo.setValidityMonths(o.getValidityMonths());
        boolean longTerm = o.getExpireTime() == null;
        vo.setLongTerm(longTerm);
        vo.setValidityText(PrepaidTemplateConverter.validityText(o.getValidityMonths()));
        int extend = o.getExtendMonths() == null ? 0 : o.getExtendMonths();
        vo.setExtendMonths(extend);
        vo.setExtendable(!longTerm && extend > 0);
        boolean extended = Integer.valueOf(1).equals(o.getExtended());
        vo.setExtended(extended);
        vo.setExtendTime(o.getExtendTime());
        vo.setCustomerId(o.getCustomerId());
        vo.setCustomerName(o.getCustomerName());
        vo.setCustomerPhone(o.getCustomerPhone());
        vo.setBuyTime(o.getBuyTime());
        vo.setExpireTime(o.getExpireTime());
        vo.setStatus(o.getStatus());

        String display = PrepaidCardStatus.displayOf(o.getStatus(), o.getExpireTime(), now);
        vo.setDisplayStatus(display);
        vo.setStatusText(PrepaidCardStatus.labelOfDisplay(display));
        vo.setExpired(PrepaidCardStatus.DISPLAY_EXPIRED.equals(display));
        vo.setDaysLeft(o.getExpireTime() == null ? null : ChronoUnit.DAYS.between(now, o.getExpireTime()));

        // 消费 / 余额 / 折扣 / 退卡试算
        BigDecimal consumed = joinZero(o.getConsumedAmount());
        BigDecimal returned = joinZero(o.getReturnedAmount());
        BigDecimal netConsumed = PrepaidRefundCalculator.netConsumed(consumed, returned);
        BigDecimal balance = PrepaidRefundCalculator.balance(pay, bonus, consumed, returned);
        BigDecimal rate = PrepaidRefundCalculator.discountRate(pay, bonus);
        vo.setConsumedAmount(consumed.setScale(2, java.math.RoundingMode.HALF_UP));
        vo.setReturnedAmount(returned.setScale(2, java.math.RoundingMode.HALF_UP));
        vo.setNetConsumedAmount(netConsumed);
        vo.setBalanceAmount(balance);
        vo.setDiscountRate(rate);
        vo.setDiscountText(PrepaidRefundCalculator.discountText(rate));
        String mode = PrepaidRefundCalculator.refundMode(consumed, returned);
        vo.setRefundMode(mode);
        vo.setRefundModeText(PrepaidRefundType.labelOf(mode));
        vo.setRefundableAmount(PrepaidRefundCalculator.refundable(pay, bonus, consumed, returned));
        vo.setRefundRuleText(PrepaidRefundCalculator.ruleText(pay, bonus, consumed, returned));

        // 已记录的退卡信息（仅 status = R 时存在）
        vo.setRefundType(o.getRefundType());
        vo.setRefundTypeText(PrepaidRefundType.labelOf(o.getRefundType()));
        vo.setRefundAmount(o.getRefundAmount());
        vo.setRefundTime(o.getRefundTime());
        vo.setRefundReason(o.getRefundReason());
        vo.setRefundOperator(o.getRefundOperator());

        vo.setCancelReason(o.getCancelReason());
        vo.setCancelTime(o.getCancelTime());
        vo.setRemark(o.getRemark());
        vo.setOperator(o.getOperator());
        vo.setCreateTime(o.getCreateTime());
        vo.setUpdateTime(o.getUpdateTime());

        boolean active = PrepaidCardStatus.ACTIVE.equals(o.getStatus());
        boolean usable = PrepaidRefundCalculator.usable(o.getStatus(), o.getExpireTime(), now);
        vo.setCanExtend(canWrite && active && o.getExpireTime() != null && extend > 0 && !extended);
        vo.setCanCancel(canWrite && active);
        vo.setCanDelete(canWrite && PrepaidCardStatus.CANCELLED.equals(o.getStatus()));
        vo.setCanConsume(canWrite && usable && balance.signum() > 0);
        vo.setCanRollback(canWrite && usable && netConsumed.signum() > 0);
        String block = PrepaidRefundCalculator.refundBlockReason(o.getStatus(), o.getExpireTime(),
                pay, bonus, consumed, returned, now);
        vo.setRefundBlockReason(block);
        vo.setCanRefund(canWrite && block == null);
        return vo;
    }

    private static BigDecimal joinZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
