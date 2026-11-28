package com.figureerp.module.stock.converter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 出入库单状态常量（与 inbound_order.status 的 char(1) 取值一一对应）。
 * <p>
 * 两个方向共用「C」这个编码，但文案不同：
 * <ul>
 *   <li>入库：D 待入库 →（确认入库）→ C 已入库；D / C 都能作废成 X</li>
 *   <li>出库：保存即 C 已出库（没有草稿态）；C 作废成 X</li>
 * </ul>
 * 所以取文案一律用 {@link #labelOf(String, String)} 带上方向，
 * 单参数版本只给「确定是入库」的老代码用，新代码不要再用。
 */
public final class InboundStatus {

    /** 待入库（草稿）：仅入库方向有，可编辑、可删除、可确认 */
    public static final String DRAFT = "D";
    /** 已入库 / 已出库：库存已生效，不能改，只能作废 */
    public static final String CONFIRMED = "C";
    /** 已作废：终态，库存已回退 */
    public static final String CANCELLED = "X";

    /** 状态 → 入库文案 */
    private static final Map<String, String> IN_TEXT = new LinkedHashMap<>();
    /** 状态 → 出库文案 */
    private static final Map<String, String> OUT_TEXT = new LinkedHashMap<>();

    static {
        IN_TEXT.put(DRAFT, "待入库");
        IN_TEXT.put(CONFIRMED, "已入库");
        IN_TEXT.put(CANCELLED, "已作废");

        OUT_TEXT.put(DRAFT, "待出库");
        OUT_TEXT.put(CONFIRMED, "已出库");
        OUT_TEXT.put(CANCELLED, "已作废");
    }

    private InboundStatus() {
    }

    public static boolean isValid(String status) {
        return IN_TEXT.containsKey(status);
    }

    /** 按方向取状态文案：入库说「已入库」，出库说「已出库」 */
    public static String labelOf(String status, String direction) {
        Map<String, String> text = StockDirection.isOut(direction) ? OUT_TEXT : IN_TEXT;
        return text.getOrDefault(status, status);
    }

    /** 仅用于「确定是入库」的历史代码，新代码请用带方向的重载 */
    public static String labelOf(String status) {
        return IN_TEXT.getOrDefault(status, status);
    }

    /** 入库方向的状态字典，供前端下拉框使用 */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(IN_TEXT);
    }

    /** 出库方向的状态字典 */
    public static Map<String, String> outboundDict() {
        return new LinkedHashMap<>(OUT_TEXT);
    }
}
