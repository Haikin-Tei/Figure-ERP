package com.figureerp.module.promo.constant;

import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 优惠券有效期类型。
 * <ul>
 *   <li>{@code FIXED}：固定起止时间，所有发出的券共用券模板上配置的起止时间；</li>
 *   <li>{@code DAYS}：发放后 N 天有效，每张券从发放时刻起算，各自拥有不同的到期时间。</li>
 * </ul>
 */
@Getter
public enum CouponValidityType {

    FIXED("FIXED", "固定时间"),
    DAYS("DAYS", "发放后 N 天有效");

    private final String code;
    private final String label;

    CouponValidityType(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public static CouponValidityType of(String code) {
        if (code == null) {
            return null;
        }
        for (CouponValidityType t : values()) {
            if (t.code.equals(code)) {
                return t;
            }
        }
        return null;
    }

    public static Map<String, String> dict() {
        Map<String, String> m = new LinkedHashMap<>();
        for (CouponValidityType t : values()) {
            m.put(t.code, t.label);
        }
        return m;
    }
}
