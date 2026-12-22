package com.figureerp.module.recycle.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 回收单顶部统计（回收列表页 KPI 卡）。
 * <p>
 * 统计口径为全量未删除回收单：
 * <ul>
 *   <li>{@code total}：回收单总数；</li>
 *   <li>{@code pendingReceive}：待收货（等客户寄货）；</li>
 *   <li>{@code pendingInspect}：待验货（货到了工作室、等验）；</li>
 *   <li>{@code purchasedCount} / {@code purchasedAmount}：已收购单数 / 累计打款金额 ——
 *       只算「已收购」，退回与取消没付钱。</li>
 * </ul>
 * 用普通类而非 record，是为了让 MyBatis 的 {@code SELECT ... AS pendingReceive} 自动映射。
 */
@Data
@Schema(description = "回收单统计")
public class RecycleSummaryVO {

    @Schema(description = "回收单总数")
    private Long total;

    @Schema(description = "待收货单数")
    private Long pendingReceive;

    @Schema(description = "待验货单数")
    private Long pendingInspect;

    @Schema(description = "已收购单数")
    private Long purchasedCount;

    @Schema(description = "累计打款金额（元）")
    private BigDecimal purchasedAmount;
}
