package com.figureerp.module.promo.constant;

import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 优惠券类型（优惠管理）。
 * <p>
 * 目前支持两种：满减券（满 X 减 Y）与折扣券（打 N 折，优惠金额封顶）。
 * 以后新增类型（如代金券 / 兑换券）时在这里加一行，并同步前端创建表单与核销计算。
 */
@Getter
public enum CouponType {

    /** 满减券：订单金额满 thresholdAmount 减 reduceAmount */
    FULL_REDUCTION("FULL_REDUCTION", "满减券"),

    /** 折扣券：按 discountRate 打折，优惠金额不超过 maxDiscount */
    DISCOUNT("DISCOUNT", "折扣券");

    private final String code;
    private final String label;

    CouponType(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public static CouponType of(String code) {
        if (code == null) {
            return null;
        }
        for (CouponType t : values()) {
            if (t.code.equals(code)) {
                return t;
            }
        }
        return null;
    }

    public static String labelOf(String code) {
        CouponType t = of(code);
        return t == null ? code : t.label;
    }

    public static Map<String, String> dict() {
        Map<String, String> m = new LinkedHashMap<>();
        for (CouponType t : values()) {
            m.put(t.code, t.label);
        }
        return m;
    }
}
