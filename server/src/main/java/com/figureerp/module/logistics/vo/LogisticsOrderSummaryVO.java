package com.figureerp.module.logistics.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 物流单统计卡：各状态单数 + 本月新增 / 本月到达。
 * <p>
 * 口径与列表页的筛选条件一致（本人可见范围 = 全部，物流单不按人隔离），
 * 点统计卡可把列表切到对应状态。
 */
@Data
@Schema(description = "物流单统计")
public class LogisticsOrderSummaryVO {

    @Schema(description = "物流单总数（含已取消，与列表默认条数一致）")
    private long total;

    @Schema(description = "已创建（待发货）")
    private long created;

    @Schema(description = "运输中")
    private long inTransit;

    @Schema(description = "已到达")
    private long arrived;

    @Schema(description = "已取消")
    private long cancelled;

    @Schema(description = "本月新增单数")
    private long monthCreated;

    @Schema(description = "本月到达单数")
    private long monthArrived;
}
