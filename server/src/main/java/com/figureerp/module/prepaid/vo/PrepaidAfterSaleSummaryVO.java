package com.figureerp.module.prepaid.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 储值卡售后顶部统计。
 * <p>
 * 统计范围：未删除且未作废的卡（status IN A / R，含已过期）。
 * unusedPending / usedPending 只算「生效可用（未过期）且余额 &gt; 0」的待退卡，
 * 按净消费（consumed_amount − returned_amount）区分全额退 / 按比例退。
 */
@Data
@Schema(description = "储值卡售后统计")
public class PrepaidAfterSaleSummaryVO {

    @Schema(description = "售后卡总数（未作废、未删除，含已过期与已退卡）")
    private Long total;

    @Schema(description = "未消费待退张数（生效可用、净消费为 0、有余额 → 可全额退）")
    private Long unusedPending;

    @Schema(description = "已消费待退张数（生效可用、净消费 > 0、有余额 → 按比例退）")
    private Long usedPending;

    @Schema(description = "已退卡张数")
    private Long refundedCount;

    @Schema(description = "累计退卡金额（元）")
    private BigDecimal refundedAmount;
}
