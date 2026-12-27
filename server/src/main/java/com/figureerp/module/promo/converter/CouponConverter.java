package com.figureerp.module.promo.converter;

import com.figureerp.common.util.PrivacyUtil;
import com.figureerp.module.promo.constant.CouponIssueStatus;
import com.figureerp.module.promo.constant.CouponSourceType;
import com.figureerp.module.promo.constant.CouponType;
import com.figureerp.module.promo.entity.PromoCouponIssue;
import com.figureerp.module.promo.vo.CouponIssueVO;

import java.time.LocalDateTime;

/**
 * 已发放优惠券的实体 → VO 转换。
 * <p>
 * 状态统一在这里按当前时间推导（未使用 + 过期 = 已过期），
 * 操作标识（canRedeem / canVoid）也在这里算好，前端不再重复判断。
 */
public final class CouponConverter {

    private CouponConverter() {
    }

    /**
     * @param issue        券实例
     * @param exposePhone  true 仅详情接口使用：返回完整客户手机号；false 时只给掩码
     * @param canRedeemRole 当前用户是否具备核销的角色权限（销售岗或主管级及以上）
     * @param canManage    当前用户是否主管级及以上（决定 canVoid）
     * @param now          当前时间
     */
    public static CouponIssueVO toVO(PromoCouponIssue issue, boolean exposePhone,
                                     boolean canRedeemRole, boolean canManage, LocalDateTime now) {
        CouponIssueVO vo = new CouponIssueVO();
        vo.setId(issue.getId());
        vo.setCouponId(issue.getCouponId());
        vo.setCouponCode(issue.getCouponCode());
        vo.setCouponName(issue.getCouponName());
        vo.setCouponType(issue.getCouponType());
        vo.setCouponTypeText(CouponType.labelOf(issue.getCouponType()));
        vo.setRuleText(issue.getRuleText());
        vo.setThresholdAmount(issue.getThresholdAmount());
        vo.setReduceAmount(issue.getReduceAmount());
        vo.setDiscountRate(issue.getDiscountRate());
        vo.setMaxDiscount(issue.getMaxDiscount());
        vo.setCustomerId(issue.getCustomerId());
        vo.setCustomerName(issue.getCustomerName());
        vo.setCustomerPhoneMasked(PrivacyUtil.maskPhone(issue.getCustomerPhone()));
        if (exposePhone) {
            vo.setCustomerPhone(issue.getCustomerPhone());
        }
        vo.setSourceType(issue.getSourceType());
        vo.setSourceTypeText(CouponSourceType.labelOf(issue.getSourceType()));
        vo.setSourceCode(issue.getSourceCode());
        vo.setSourceName(issue.getSourceName());
        vo.setBatchNo(issue.getBatchNo());
        vo.setValidStart(issue.getValidStart());
        vo.setValidEnd(issue.getValidEnd());
        vo.setIssuedTime(issue.getIssuedTime());
        vo.setIssuedBy(issue.getIssuedBy());
        vo.setRemark(issue.getRemark());

        CouponIssueStatus effective = CouponIssueStatus.effective(issue.getStatus(), issue.getValidEnd(), now);
        vo.setStatus(effective.getCode());
        vo.setStatusText(effective.getLabel());
        boolean expired = effective == CouponIssueStatus.EXPIRED;
        boolean notStarted = CouponIssueStatus.UNUSED.getCode().equals(issue.getStatus())
                && effective == CouponIssueStatus.UNUSED
                && issue.getValidStart() != null
                && now.isBefore(issue.getValidStart());
        vo.setExpired(expired);
        vo.setNotStarted(notStarted);
        boolean inRange = issue.getValidStart() != null && issue.getValidEnd() != null
                && !now.isBefore(issue.getValidStart()) && !now.isAfter(issue.getValidEnd());
        vo.setCanRedeem(canRedeemRole && effective == CouponIssueStatus.UNUSED && inRange);
        vo.setCanVoid(canManage && effective == CouponIssueStatus.UNUSED && !expired);

        vo.setUsedTime(issue.getUsedTime());
        vo.setUsedBy(issue.getUsedBy());
        vo.setUsedOrderNo(issue.getUsedOrderNo());
        vo.setUsedOrderAmount(issue.getUsedOrderAmount());
        vo.setUsedDiscountAmount(issue.getUsedDiscountAmount());
        vo.setUsedRemark(issue.getUsedRemark());
        vo.setVoidTime(issue.getVoidTime());
        vo.setVoidBy(issue.getVoidBy());
        vo.setVoidReason(issue.getVoidReason());
        return vo;
    }
}
