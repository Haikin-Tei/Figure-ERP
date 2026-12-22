package com.figureerp.module.auction.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 拍卖拍品成色（{@code auction_order.item_condition} 取值）。
 * <p>
 * 直播间拍卖的拍品多为二手的闲置手办，成色直接决定「一口价」定多少，
 * 所以随拍品一起记录；编码与回收单成色保持同一套（全新未拆 / 已拆未摆 / 已摆无盒 / 有损缺件），
 * 方便以后把回收来的货直接拿去拍卖时口径一致。
 * <p>
 * 可空：全新拍品（{@code second_hand = 0}）不填成色，二手拍品也可以先不填、后补。
 */
public final class AuctionItemCondition {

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

    private AuctionItemCondition() {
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
