package com.figureerp.module.logistics.vo;

/**
 * 物流价格变更单统计卡。
 * <p>
 * {@code pendingForMe} 是最关键的一个数：审批人打开页面第一件事就是看「有几张单等我」。
 * 它按「待审批 + 不是我提的 + 我够层级」算，与列表里 {@code onlyPendingForMe} 的口径完全一致。
 */
public record PriceChangeSummaryVO(
        long total,
        long pendingTotal,
        long pendingForMe,
        long approvedThisMonth,
        long rejectedThisMonth
) {
}
