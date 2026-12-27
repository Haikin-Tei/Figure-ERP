package com.figureerp.module.stock.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 转储页面顶部统计卡。
 * <p>
 * totalCount 是全量（含待审核 / 转储中 / 已驳回 / 已作废），month* 只算当前自然月内
 * 「转储完成」（status=C 且 complete_time 落在本月；旧数据回退按 transfer_time）的单据，
 * 作废单不计入件数与成本，避免「转错了再作废」把统计冲高。
 */
@Data
@Schema(description = "转储统计")
public class TransferSummaryVO {

    @Schema(description = "转储单总数（全量，含待审核 / 转储中 / 已驳回 / 已作废）")
    private Long totalCount;

    @Schema(description = "待审核单数（状态 W）")
    private Long pendingCount;

    @Schema(description = "转储中单数（状态 A）")
    private Long inTransitCount;

    @Schema(description = "本月已完成转储的单数")
    private Long monthCount;

    @Schema(description = "本月已完成转储的件数")
    private Long monthQuantity;

    @Schema(description = "本月已完成转储的成本")
    private BigDecimal monthCost;
}
