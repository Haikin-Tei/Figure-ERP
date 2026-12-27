package com.figureerp.module.logistics.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 物流单列表（混合任务）统计卡。
 * <p>
 * 口径与列表默认（不筛条件）一致：总行数 = 销售待发货 + 物流单（C/T/A/X）+ 回收单（P/R）。
 * 点卡片可按对应统一状态筛列表，所以这里的计数必须和列表 filtered 条数对得上。
 */
@Data
@Schema(description = "物流任务统计")
public class LogisticsTaskSummaryVO {

    @Schema(description = "全部任务行数（销售待发货 + 物流单 + 回收待接收/已接收）")
    private long total;

    @Schema(description = "待发货：销售订单 P 待发货")
    private long pendingShip;

    @Schema(description = "待接收：回收单 P 待收货")
    private long pendingReceive;

    @Schema(description = "已接收：回收单 R 待验货")
    private long receivedReturn;

    @Schema(description = "已创建：物流单 C（手工 / 历史单）")
    private long created;

    @Schema(description = "运输中：物流单 T")
    private long inTransit;

    @Schema(description = "已到达：物流单 A")
    private long arrived;

    @Schema(description = "已取消：物流单 X")
    private long cancelled;

    @Schema(description = "本月新增物流单数")
    private long monthCreated;

    @Schema(description = "本月到达物流单数")
    private long monthArrived;
}
