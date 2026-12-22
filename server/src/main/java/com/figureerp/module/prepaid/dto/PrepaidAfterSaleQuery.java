package com.figureerp.module.prepaid.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 储值卡售后列表查询条件。
 * <p>
 * 只列「未作废」的卡（生效中 / 已过期 / 长期有效 / 已退卡）；已作废的卡走购买记录。
 * consumeState 按净消费（已消费 − 退货回退）筛选：UNUSED 未消费（可全额退）/ USED 已消费（按比例退）。
 */
@Data
@Schema(description = "储值卡售后列表查询条件")
public class PrepaidAfterSaleQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long size = 10;

    @Schema(description = "关键字：卡号 / 订单号 / 客户姓名 / 客户电话 / 模板名称")
    private String keyword;

    @Schema(description = "显示状态：A 生效中 / E 已过期 / L 长期有效 / R 已退卡，留空查全部", example = "A")
    @Pattern(regexp = "^$|^[AELR]$", message = "状态只能是 A（生效中）、E（已过期）、L（长期有效）、R（已退卡）")
    private String status;

    @Schema(description = "消费情况：UNUSED 未消费（可全额退）/ USED 已消费（按比例退），留空查全部", example = "USED")
    @Pattern(regexp = "^$|^(UNUSED|USED)$", message = "消费情况只能是 UNUSED（未消费）或 USED（已消费）")
    private String consumeState;

    @Schema(description = "排序：buyTimeDesc 购买时间倒序（默认）/ buyTimeAsc 购买时间正序 / consumedDesc 已消费金额从高到低",
            example = "buyTimeDesc")
    private String sortBy = "buyTimeDesc";
}
