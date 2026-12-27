package com.figureerp.module.promo.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 已发放优惠券出参。
 * <p>
 * 列表与详情共用：列表不下发明文客户手机号（只给 {@code customerPhoneMasked}），
 * 详情接口返回完整 {@code customerPhone}。状态 {@code status} 为展示状态（U/D/E/V），
 * 已过期由到期时间实时推导；{@code canRedeem} / {@code canVoid} 由后端按当前登录用户权限与券状态算好。
 */
@Data
@Schema(description = "已发放优惠券信息")
public class CouponIssueVO {

    private Long id;

    @Schema(description = "所属券规则 id")
    private Long couponId;

    @Schema(description = "券码：CP + yyyyMMdd + 至少 6 位流水")
    private String couponCode;

    @Schema(description = "券名称")
    private String couponName;

    @Schema(description = "券类型：FULL_REDUCTION 满减券 / DISCOUNT 折扣券")
    private String couponType;

    @Schema(description = "券类型中文名：满减券 / 折扣券")
    private String couponTypeText;

    @Schema(description = "规则文案快照，如「满100减20」「9.5折，最高优惠30元」")
    private String ruleText;

    @Schema(description = "使用门槛（元）：订单金额满该值可用；0 表示无门槛")
    private BigDecimal thresholdAmount;

    @Schema(description = "满减金额（元）；满减券有值")
    private BigDecimal reduceAmount;

    @Schema(description = "折扣率（0~1，如 0.9500 = 9.5 折）；折扣券有值")
    private BigDecimal discountRate;

    @Schema(description = "最高优惠金额（元）；折扣券有值")
    private BigDecimal maxDiscount;

    @Schema(description = "大客户 id")
    private Long customerId;

    @Schema(description = "客户姓名快照")
    private String customerName;

    @Schema(description = "客户手机号（仅详情接口返回）")
    private String customerPhone;

    @Schema(description = "客户手机号掩码（列表 / 详情都返回）")
    private String customerPhoneMasked;

    @Schema(description = "发放方式：USER 指定客户 / GROUP 客群")
    private String sourceType;

    @Schema(description = "发放方式中文名：指定客户 / 客群")
    private String sourceTypeText;

    @Schema(description = "客群编码（GROUP 时有值）")
    private String sourceCode;

    @Schema(description = "发放来源文案，如「指定客户」「客群：近30天成交客户」")
    private String sourceName;

    @Schema(description = "发放批次号")
    private String batchNo;

    @Schema(description = "有效期开始")
    private LocalDateTime validStart;

    @Schema(description = "有效期结束")
    private LocalDateTime validEnd;

    @Schema(description = "发放时间")
    private LocalDateTime issuedTime;

    @Schema(description = "发放人姓名")
    private String issuedBy;

    @Schema(description = "券备注 / 使用说明快照")
    private String remark;

    @Schema(description = "展示状态：U 未使用 / D 已核销 / E 已过期 / V 已作废")
    private String status;

    @Schema(description = "展示状态中文名：未使用 / 已核销 / 已过期 / 已作废")
    private String statusText;

    @Schema(description = "是否已过期")
    private Boolean expired;

    @Schema(description = "是否尚未到生效时间")
    private Boolean notStarted;

    @Schema(description = "是否可核销：未使用、在有效期内且当前用户为销售岗或主管级及以上")
    private Boolean canRedeem;

    @Schema(description = "是否可作废：未使用、未过期且当前用户为主管级及以上")
    private Boolean canVoid;

    @Schema(description = "核销时间")
    private LocalDateTime usedTime;

    @Schema(description = "核销人姓名")
    private String usedBy;

    @Schema(description = "核销关联订单号")
    private String usedOrderNo;

    @Schema(description = "核销时订单金额（元）")
    private BigDecimal usedOrderAmount;

    @Schema(description = "核销时实际优惠金额（元）")
    private BigDecimal usedDiscountAmount;

    @Schema(description = "核销备注")
    private String usedRemark;

    @Schema(description = "作废时间")
    private LocalDateTime voidTime;

    @Schema(description = "作废人姓名")
    private String voidBy;

    @Schema(description = "作废原因")
    private String voidReason;
}
