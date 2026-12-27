package com.figureerp.module.auction.constant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 拍卖拍品产品状态（{@code auction_order.product_status} 编码，多选）。
 * <p>
 * 直播间拍卖的拍品多为二手的闲置手办，产品状态直接决定「一口价」定多少，
 * 所以随拍品一起记录；编码与回收单成色保持同一套（全新未拆 / 已拆未摆 / 已摆无盒 / 有损缺件），
 * 方便以后把回收来的货直接拿去拍卖时口径一致。
 * <p>
 * 多选：一件拍品可以同时有多个状态（如「已拆未摆 + 有损缺件」），落库为逗号分隔的编码；
 * 可空，二手 / 全新拍品均可选（不强制清空）。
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

    /**
     * 把逗号分隔的落库值拆成编码列表（按录入顺序、去重、忽略脏数据）。
     * 空值返回空列表，前端 / 出参统一按数组展示。
     */
    public static List<String> split(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (String part : stored.split(",")) {
            String code = part == null ? null : part.trim();
            if (code != null && !code.isEmpty() && isValid(code) && !list.contains(code)) {
                list.add(code);
            }
        }
        return list;
    }

    /** 把落库的编码串转成中文名列表（顺序与编码一致，非法脏数据跳过） */
    public static List<String> labelsOf(String stored) {
        List<String> labels = new ArrayList<>();
        for (String code : split(stored)) {
            String label = labelOf(code);
            if (label != null) {
                labels.add(label);
            }
        }
        return labels;
    }
}
