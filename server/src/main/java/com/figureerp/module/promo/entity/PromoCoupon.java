package com.figureerp.module.promo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.figureerp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 优惠券规则（券模板，表 promo_coupon）。
 * <p>
 * 一次创建可同时向客户 / 客群发放；发出的每张券在 promo_coupon_issue 里保留规则快照，
 * 因此本表只记录创建时的规则，供追溯，不提供修改入口。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("promo_coupon")
public class PromoCoupon extends BaseEntity {

    /** 券名称 */
    private String name;

    /** 券类型：FULL_REDUCTION 满减券 / DISCOUNT 折扣券 */
    private String type;

    /** 使用门槛（元）：满该值可用；0 表示无门槛 */
    private BigDecimal thresholdAmount;

    /** 满减金额（元）；满减券有值 */
    private BigDecimal reduceAmount;

    /** 折扣率（0~1，如 0.9500 = 9.5 折）；折扣券有值 */
    private BigDecimal discountRate;

    /** 最高优惠金额（元）；折扣券封顶值 */
    private BigDecimal maxDiscount;

    /** 有效期类型：FIXED 固定时间 / DAYS 发放后 N 天有效 */
    private String validityType;

    /** 固定有效期开始（FIXED 时有值） */
    private LocalDateTime validStart;

    /** 固定有效期结束（FIXED 时有值） */
    private LocalDateTime validEnd;

    /** 发放后有效天数（DAYS 时有值） */
    private Integer validDays;

    /** 备注 / 使用说明 */
    private String remark;

    /** 创建人姓名 */
    private String operator;

    /** 累计已发放张数（冗余统计） */
    private Integer issuedCount;
}
