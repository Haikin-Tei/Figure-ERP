package com.figureerp.module.recycle.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 回收商品成色（{@code recycle_order.item_condition} 取值）。
 * <p>
 * 客户报回来的成色只是「客户自述」，最终以工作室验货为准：
 * 成色会直接影响初估报价与最终收购价（全新未拆 vs 有损缺件差很多），
 * 所以建单时就让客户选一个档，验货时再核对。
 * <p>
 * 可空：客户说不清成色时不必卡住建单，先记商品描述，验货时再补。
 */
public final class RecycleItemCondition {

    /** 全新未拆（Mint In Sealed Box） */
    public static final String MISB = "MISB";
    /** 已拆未摆（盒在、内袋未拆或仅开盒检查） */
    public static final String OPENED = "OPENED";
    /** 已摆无盒（摆件 / 无原盒） */
    public static final String DISPLAYED = "DISPLAYED";
    /** 有损 / 缺件（断件、掉漆、配件缺失） */
    public static final String DAMAGED = "DAMAGED";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(MISB, "全新未拆");
        TEXT.put(OPENED, "已拆未摆");
        TEXT.put(DISPLAYED, "已摆无盒");
        TEXT.put(DAMAGED, "有损 / 缺件");
    }

    private RecycleItemCondition() {
    }

    public static boolean isValid(String code) {
        return code != null && TEXT.containsKey(code);
    }

    public static String labelOf(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return TEXT.getOrDefault(code, code);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
