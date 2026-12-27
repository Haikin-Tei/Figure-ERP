package com.figureerp.module.promo.constant;

import lombok.Getter;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 优惠券状态（券实例维度）。
 * <p>
 * 库里只存三种：{@code U} 未使用、{@code D} 已核销、{@code V} 已作废。
 * 「已过期」不落库，由 {@code status = 'U' 且 valid_end < now} 实时推导，
 * 这样不依赖定时任务，口径与列表筛选 / 统计 SQL 完全一致。
 */
@Getter
public enum CouponIssueStatus {

    UNUSED("U", "未使用"),
    USED("D", "已核销"),
    EXPIRED("E", "已过期"),
    VOID("V", "已作废");

    private final String code;
    private final String label;

    CouponIssueStatus(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public static String labelOf(String code) {
        if (code == null) {
            return "";
        }
        for (CouponIssueStatus s : values()) {
            if (s.code.equals(code)) {
                return s.label;
            }
        }
        return code;
    }

    /**
     * 按库中状态与有效期推导展示状态。
     *
     * @param stored   库中状态：U / D / V
     * @param validEnd 券到期时间
     * @param now      当前时间
     */
    public static CouponIssueStatus effective(String stored, LocalDateTime validEnd, LocalDateTime now) {
        if (USED.code.equals(stored)) {
            return USED;
        }
        if (VOID.code.equals(stored)) {
            return VOID;
        }
        if (validEnd != null && validEnd.isBefore(now)) {
            return EXPIRED;
        }
        return UNUSED;
    }

    public static Map<String, String> dict() {
        Map<String, String> m = new LinkedHashMap<>();
        for (CouponIssueStatus s : values()) {
            m.put(s.code, s.label);
        }
        return m;
    }
}
