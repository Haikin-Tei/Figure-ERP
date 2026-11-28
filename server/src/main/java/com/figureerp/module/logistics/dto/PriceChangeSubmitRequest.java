package com.figureerp.module.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 提交物流价格变更。
 * <p>
 * 五个写操作（新增 / 修改 / 删除 / 启停 / 批量设置全国价）共用这一个入参：
 * 差别只在 {@code changeType} 与明细里的 {@code action}，后端只有一条处理路径。
 * <p>
 * <b>一张单只能针对同一供应商 + 同一出发地</b>：跨供应商混在一张单里，
 * 审批人很难判断这批改动是不是一次调整，标题也概括不出来。跨供应商请分多张单提交。
 * <p>
 * {@code supplierCode} / 出发地写在明细上而不是单头：改价时供应商与出发地也可能被调整，
 * 单头那三个字段只是「取第一条明细生成摘要」，不作为权威数据。
 */
@Data
@Schema(description = "物流价格变更提交参数")
public class PriceChangeSubmitRequest {

    @Schema(description = "变更类型：S 单条新增 / U 单条修改 / D 单条删除 / T 启停 / B 批量设置全国价",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "B")
    @NotBlank(message = "请选择变更类型")
    @Pattern(regexp = "^[SUDTB]$", message = "变更类型只能是 S / U / D / T / B")
    private String changeType;

    @Schema(description = "提交说明 / 变更原因，建议填写，审批人据此判断是否合理")
    @Size(max = 255, message = "提交说明不能超过 255 个字符")
    private String reason;

    @Schema(description = "变更明细，至少一条", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "请至少提交一条价格变更")
    @Valid
    private List<Item> items;

    /** 一条明细 = 一条价格的改动 */
    @Data
    @Schema(description = "变更明细")
    public static class Item {

        @Schema(description = "动作：CREATE 新增 / UPDATE 修改 / DELETE 删除 / STATUS 启停",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "UPDATE")
        @NotBlank(message = "请指定变更动作")
        @Pattern(regexp = "^(CREATE|UPDATE|DELETE|STATUS)$",
                message = "变更动作只能是 CREATE / UPDATE / DELETE / STATUS")
        private String action;

        @Schema(description = "目标价格 id；CREATE 时为空，其余动作必填")
        private Long priceId;

        @Schema(description = "物流供应商编码", requiredMode = Schema.RequiredMode.REQUIRED, example = "SF")
        @NotBlank(message = "请选择物流供应商")
        @Size(max = 20, message = "物流供应商编码过长")
        private String supplierCode;

        @Schema(description = "出发地-省", requiredMode = Schema.RequiredMode.REQUIRED, example = "上海市")
        @NotBlank(message = "请选择出发地省份")
        private String originProvince;

        @Schema(description = "出发地-市", requiredMode = Schema.RequiredMode.REQUIRED, example = "上海市")
        @NotBlank(message = "请选择出发地城市")
        private String originCity;

        @Schema(description = "出发地-区/县")
        @Size(max = 30, message = "出发地区县过长")
        private String originDistrict;

        @Schema(description = "目的地-省", requiredMode = Schema.RequiredMode.REQUIRED, example = "广东省")
        @NotBlank(message = "请选择目的地省份")
        private String destProvince;

        @Schema(description = "目的地-市，留空表示全省统一价")
        private String destCity;

        @Schema(description = "首重重量 kg，不传按 1")
        private BigDecimal firstWeight;

        @Schema(description = "首重价格", example = "12.00")
        private BigDecimal firstPrice;

        @Schema(description = "续重单位 kg，不传按 1")
        private BigDecimal additionalWeight;

        @Schema(description = "续重单价", example = "2.00")
        private BigDecimal additionalPrice;

        @Schema(description = "预计时效（天）")
        private Integer estimatedDays;

        @Schema(description = "状态 1 启用 / 0 停用；不传按启用")
        private Integer status;

        @Schema(description = "备注")
        @Size(max = 255, message = "备注不能超过 255 个字符")
        private String remark;
    }
}
