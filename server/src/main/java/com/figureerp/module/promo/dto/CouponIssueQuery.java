package com.figureerp.module.promo.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 优惠券列表查询条件。
 * <p>
 * keyword 模糊匹配券码 / 券名称 / 客户姓名 / 客户手机号 / 核销订单号；
 * status 用展示状态过滤：U 未使用 / D 已核销 / E 已过期 / V 已作废（不传查全部）。
 */
@Data
@Schema(description = "优惠券列表查询条件")
public class CouponIssueQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long size = 10;

    @Schema(description = "关键字：券码 / 券名称 / 客户姓名 / 手机号 / 核销订单号", example = "周年庆")
    private String keyword;

    @Schema(description = "券类型：FULL_REDUCTION 满减券 / DISCOUNT 折扣券，留空查全部", example = "FULL_REDUCTION")
    private String type;

    @Schema(description = "展示状态：U 未使用 / D 已核销 / E 已过期 / V 已作废，留空查全部", example = "U")
    private String status;

    @Schema(description = "发放方式：USER 指定客户 / GROUP 客群，留空查全部", example = "GROUP")
    private String sourceType;

    @Schema(description = "按券规则 id 过滤（创建成功后跳转列表查看本批）", example = "12")
    private Long couponId;
}
