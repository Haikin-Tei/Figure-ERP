package com.figureerp.module.promo.constant;

import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 优惠券的发放对象方式。
 */
@Getter
public enum CouponSourceType {

    /** 指定客户：创建时手选若干大客户 */
    USER("USER", "指定客户"),

    /** 客群：按预设客群规则批量圈定维护中的大客户 */
    GROUP("GROUP", "客群");

    private final String code;
    private final String label;

    CouponSourceType(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public static CouponSourceType of(String code) {
        if (code == null) {
            return null;
        }
        for (CouponSourceType t : values()) {
            if (t.code.equals(code)) {
                return t;
            }
        }
        return null;
    }

    public static String labelOf(String code) {
        CouponSourceType t = of(code);
        return t == null ? code : t.label;
    }

    public static Map<String, String> dict() {
        Map<String, String> m = new LinkedHashMap<>();
        for (CouponSourceType t : values()) {
            m.put(t.code, t.label);
        }
        return m;
    }
}
