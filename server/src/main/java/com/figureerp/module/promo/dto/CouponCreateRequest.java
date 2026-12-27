package com.figureerp.module.promo.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 创建优惠券并发放入参。
 * <p>
 * 一次请求完成「建券规则 + 发放到指定客户 / 客群」：
 * <ul>
 *   <li>满减券（FULL_REDUCTION）：填 {@code thresholdAmount}（0 = 无门槛）与 {@code reduceAmount}；</li>
 *   <li>折扣券（DISCOUNT）：填 {@code discountRate}（0.9500 = 9.5 折）与 {@code maxDiscount}（优惠封顶）；</li>
 *   <li>有效期：FIXED 传 {@code validStart} / {@code validEnd}，DAYS 传 {@code validDays}（1~3650）；</li>
 *   <li>发放对象：{@code targetType = USER} 时传 {@code customerIds}；{@code GROUP} 时传 {@code groupCode}；
 *       {@code perUserCount} 为每位客户发放张数（1~99）。</li>
 * </ul>
 * 类型相关的必填项与上限逻辑在 Service 层按券类型校验。
 */
@Data
@Schema(description = "创建优惠券并发放参数")
public class CouponCreateRequest {

    @Schema(description = "券名称", requiredMode = Schema.RequiredMode.REQUIRED, example = "周年庆满100减20")
    @NotBlank(message = "请填写券名称")
    @Size(max = 80, message = "券名称最多 80 个字符")
    private String name;

    @Schema(description = "券类型：FULL_REDUCTION 满减券 / DISCOUNT 折扣券",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "FULL_REDUCTION")
    @NotBlank(message = "请选择券类型")
    private String type;

    @Schema(description = "使用门槛（元）：订单金额满该值可用；0 表示无门槛",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "100.00")
    @NotNull(message = "请填写使用门槛（无门槛填 0）")
    @DecimalMin(value = "0.00", message = "使用门槛不能为负数")
    @Digits(integer = 8, fraction = 2, message = "使用门槛最多 8 位整数、2 位小数")
    private BigDecimal thresholdAmount;

    @Schema(description = "满减金额（元）；满减券必填，必须大于 0", example = "20.00")
    @DecimalMin(value = "0.01", message = "满减金额必须大于 0")
    @Digits(integer = 8, fraction = 2, message = "满减金额最多 8 位整数、2 位小数")
    private BigDecimal reduceAmount;

    @Schema(description = "折扣率（0~1，如 9.5 折传 0.95）；折扣券必填", example = "0.9500")
    @DecimalMin(value = "0.01", message = "折扣率必须大于 0")
    @DecimalMax(value = "0.99", message = "折扣率必须小于 1（如 9.5 折传 0.95）")
    @Digits(integer = 1, fraction = 4, message = "折扣率最多 4 位小数")
    private BigDecimal discountRate;

    @Schema(description = "最高优惠金额（元）；折扣券必填，优惠金额封顶", example = "30.00")
    @DecimalMin(value = "0.01", message = "最高优惠金额必须大于 0")
    @Digits(integer = 8, fraction = 2, message = "最高优惠金额最多 8 位整数、2 位小数")
    private BigDecimal maxDiscount;

    @Schema(description = "有效期类型：FIXED 固定时间 / DAYS 发放后 N 天有效",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "FIXED")
    @NotBlank(message = "请选择有效期类型")
    private String validityType;

    @Schema(description = "固定有效期开始时间（FIXED 必填）", example = "2026-12-26T00:00:00")
    private LocalDateTime validStart;

    @Schema(description = "固定有效期结束时间（FIXED 必填，必须晚于开始时间与当前时间）", example = "2027-01-31T23:59:59")
    private LocalDateTime validEnd;

    @Schema(description = "发放后有效天数（DAYS 必填，1~3650）", example = "30")
    @Min(value = 1, message = "有效天数必须在 1~3650 之间")
    @Max(value = 3650, message = "有效天数必须在 1~3650 之间")
    private Integer validDays;

    @Schema(description = "备注 / 使用说明", example = "周年庆专享，不与其他优惠同享")
    @Size(max = 255, message = "备注最多 255 个字符")
    private String remark;

    @Schema(description = "发放对象方式：USER 指定客户 / GROUP 客群",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "USER")
    @NotBlank(message = "请选择发放对象方式")
    private String targetType;

    @Schema(description = "指定客户发放时传大客户 id 列表（targetType = USER）", example = "[1, 3]")
    private List<Long> customerIds;

    @Schema(description = "按客群发放时传客群编码（targetType = GROUP），如 ALL / HAS_ORDER / RECENT_30 / DORMANT / BIRTHDAY / NO_ORDER",
            example = "BIRTHDAY")
    @Size(max = 30, message = "客群编码最多 30 个字符")
    private String groupCode;

    @Schema(description = "每位客户发放张数（1~99）", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "请填写每人发放张数")
    @Min(value = 1, message = "每人发放张数必须在 1~99 之间")
    @Max(value = 99, message = "每人发放张数必须在 1~99 之间")
    private Integer perUserCount;
}
