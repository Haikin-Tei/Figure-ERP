package com.figureerp.module.stock.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 出入库记录页面顶部的统计卡。
 * <p>
 * 本月口径按 inbound_time 落在当前自然月、且状态为「已入库 / 已出库」的单据统计：
 * <ul>
 *   <li>入库侧保留原有 monthOrderCount / monthQuantity / monthAmount；</li>
 *   <li>出库侧新增 monthOutboundCount / monthOutboundQuantity / monthOutboundAmount，
 *       金额是「按成本均价结转」的成本额，不是售价 —— 出库单上本来就没有售价。</li>
 * </ul>
 * 待入库单数（pendingCount）是全量，不受月份限制，保证待办不会被月份切掉。
 */
@Data
@Schema(description = "出入库记录统计")
public class InboundSummaryVO {

    @Schema(description = "待入库单数（全量，仅入库方向的草稿）")
    private Long pendingCount;

    @Schema(description = "本月已入库单数")
    private Long monthOrderCount;

    @Schema(description = "本月已入库件数（明细数量合计）")
    private Long monthQuantity;

    @Schema(description = "本月已入库金额（按入库单价累计）")
    private BigDecimal monthAmount;

    @Schema(description = "本月已出库单数")
    private Long monthOutboundCount;

    @Schema(description = "本月已出库件数（明细数量合计）")
    private Long monthOutboundQuantity;

    @Schema(description = "本月已出库成本（按源库位加权均价结转）")
    private BigDecimal monthOutboundAmount;
}
