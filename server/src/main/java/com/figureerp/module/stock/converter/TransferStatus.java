package com.figureerp.module.stock.converter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 转储单状态常量（与 transfer_order.status 的 char(1) 取值一一对应）。
 * <p>
 * 转储不做草稿：保存即结转库存，错了就作废（作废会按明细把两端库存反向回滚）。
 * 所以只有 C / X 两个状态，没有 D。
 */
public final class TransferStatus {

    /** 已转储：库存已从源库位挪到目标库位 */
    public static final String CONFIRMED = "C";
    /** 已作废：库存已回滚到源库位 */
    public static final String CANCELLED = "X";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(CONFIRMED, "已转储");
        TEXT.put(CANCELLED, "已作废");
    }

    private TransferStatus() {
    }

    public static String labelOf(String status) {
        return TEXT.getOrDefault(status, status);
    }

    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
