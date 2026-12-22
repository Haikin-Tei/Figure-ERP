package com.figureerp.module.prepaid.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 储值卡模板列表查询条件。
 * <p>
 * keyword 只模糊匹配模板名称；status 精确过滤启用 / 停用；
 * 排序在 Service 层按 sortBy 白名单分发，未知值按默认（最近创建）。
 */
@Data
@Schema(description = "储值卡模板查询条件")
public class PrepaidTemplateQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long size = 10;

    @Schema(description = "模板名称关键字", example = "送")
    private String keyword;

    @Schema(description = "状态：1 启用 / 0 停用，留空查全部", example = "1")
    @Min(value = 0, message = "状态只能是 1（启用）或 0（停用）")
    @Max(value = 1, message = "状态只能是 1（启用）或 0（停用）")
    private Integer status;

    @Schema(description = "排序：createDesc 最近创建（默认）/ createAsc 最早创建 / payAmountDesc 充值金额从高到低",
            example = "createDesc")
    private String sortBy = "createDesc";
}
