package com.figureerp.module.stock.converter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 出入库方向常量（与 inbound_order.direction 的 char(2) 取值一一对应）。
 * <p>
 * 入库有草稿态（先录单、再确认），出库保存即扣库存，两者的状态集合不同：
 * <ul>
 *   <li>{@code IN}：D 待入库 → C 已入库 →（可作废）X</li>
 *   <li>{@code OUT}：直接 C 已出库 →（可作废）X</li>
 * </ul>
 * 所以状态文案必须结合方向来取，见 {@link InboundStatus#labelOf(String, String)}。
 */
public final class StockDirection {

    /** 入库：库存增加 */
    public static final String IN = "IN";
    /** 出库：库存减少 */
    public static final String OUT = "OUT";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(IN, "入库");
        TEXT.put(OUT, "出库");
    }

    private StockDirection() {
    }

    public static boolean isValid(String direction) {
        return TEXT.containsKey(direction);
    }

    public static boolean isOut(String direction) {
        return OUT.equals(direction);
    }

    public static String labelOf(String direction) {
        return TEXT.getOrDefault(direction, direction);
    }

    /** 字典项，供前端「方向」下拉与筛选使用 */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
