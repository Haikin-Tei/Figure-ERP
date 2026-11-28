package com.figureerp.module.stock.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 转储页面顶部统计卡。
 * <p>
 * totalCount 是全量（含已作废），month* 只算当前自然月内「已转储」的单据，
 * 作废单不计入件数与成本，避免「转错了再作废」把统计冲高。
 */
@Data
@Schema(description = "转储统计")
public class TransferSummaryVO {

    @Schema(description = "转储单总数（全量，含已作废）")
    private Long totalCount;

    @Schema(description = "本月已转储单数")
    private Long monthCount;

    @Schema(description = "本月已转储件数")
    private Long monthQuantity;

    @Schema(description = "本月已转储成本")
    private BigDecimal monthCost;
}
