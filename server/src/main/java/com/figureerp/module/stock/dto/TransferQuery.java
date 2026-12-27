package com.figureerp.module.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 转储记录列表查询条件。
 * <p>
 * keyword 匹配「转储单号 / 经办人 / 备注 / 明细里的手办名称」，
 * 手办名称需要先查明细再回捞主表，逻辑在 TransferService 里。
 * 源 / 目标仓库可以只填一个，也可以都填（查「上海库 → 上海退货库」这种固定路线）。
 */
@Data
@Schema(description = "转储记录查询条件")
public class TransferQuery {

    @Schema(description = "页码，从 1 开始", example = "1")
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1;

    @Schema(description = "每页条数", example = "10")
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 500, message = "每页条数不能超过 500")
    private long size = 10;

    @Schema(description = "关键字，匹配单号 / 经办人 / 备注 / 手办名称", example = "ZZ2026")
    private String keyword;

    @Schema(description = "源仓库 ID")
    private Long fromWarehouseId;

    @Schema(description = "目标仓库 ID")
    private Long toWarehouseId;

    @Schema(description = "状态：W 待审核 / A 转储中 / C 已转储 / R 已驳回 / X 已作废")
    private String status;

    @Schema(description = "转储时间起（含当天）", example = "2026-11-01")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @Schema(description = "转储时间止（含当天）", example = "2026-11-30")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;
}
