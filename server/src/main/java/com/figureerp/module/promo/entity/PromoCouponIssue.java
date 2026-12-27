package com.figureerp.module.promo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 已发放到客户的优惠券（表 promo_coupon_issue）。
 * <p>
 * 一个客户每领到一张券就是一行；券码唯一。券名称 / 规则 / 客户信息都是发放时的快照，
 * 之后商品改价、客户改名或停用维护都不影响已发出的券。
 * <p>
 * 状态：{@code status} 只存 U 未使用 / D 已核销 / V 已作废；已过期由
 * {@code valid_end < now} 推导，不在库里写 E。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("promo_coupon_issue")
public class PromoCouponIssue extends BaseEntity {

    /** 所属规则 promo_coupon.id */
    private Long couponId;

    /** 券码（唯一）：CP + yyyyMMdd + 至少 6 位流水 */
    private String couponCode;

    /** 券名称快照 */
    private String couponName;

    /** 券类型快照：FULL_REDUCTION / DISCOUNT */
    private String couponType;

    /** 规则文案快照，如「满100减20」「9.5折，最高优惠30元」 */
    private String ruleText;

    /** 使用门槛快照（元） */
    private BigDecimal thresholdAmount;

    /** 满减金额快照（元） */
    private BigDecimal reduceAmount;

    /** 折扣率快照 */
    private BigDecimal discountRate;

    /** 最高优惠快照（元） */
    private BigDecimal maxDiscount;

    /** 大客户 key_customer.id */
    private Long customerId;

    /** 客户姓名快照 */
    private String customerName;

    /** 客户手机号快照 */
    private String customerPhone;

    /** 发放方式：USER 指定客户 / GROUP 客群 */
    private String sourceType;

    /** 客群编码（GROUP 时有值） */
    private String sourceCode;

    /** 发放来源文案，如「指定客户」「客群：近30天成交客户」 */
    private String sourceName;

    /** 发放批次号：GB + yyyyMMddHHmmss + 4 位随机 */
    private String batchNo;

    /** 有效期开始 */
    private LocalDateTime validStart;

    /** 有效期结束 */
    private LocalDateTime validEnd;

    /** 状态：U 未使用 / D 已核销 / V 已作废 */
    private String status;

    /** 发放时间 */
    private LocalDateTime issuedTime;

    /** 发放人姓名 */
    private String issuedBy;

    /** 券备注 / 使用说明快照 */
    private String remark;

    /** 核销时间 */
    private LocalDateTime usedTime;

    /** 核销人姓名 */
    private String usedBy;

    /** 核销关联订单号（选填） */
    private String usedOrderNo;

    /** 核销时订单金额（元） */
    private BigDecimal usedOrderAmount;

    /** 核销时实际优惠金额（元），后端按规则计算 */
    private BigDecimal usedDiscountAmount;

    /** 核销备注 */
    private String usedRemark;

    /** 作废时间 */
    private LocalDateTime voidTime;

    /** 作废人姓名 */
    private String voidBy;

    /** 作废原因 */
    private String voidReason;
}
