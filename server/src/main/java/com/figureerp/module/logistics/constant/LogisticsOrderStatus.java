package com.figureerp.module.logistics.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 物流单状态常量（与 {@code logistics_order.status} 的 char(1) 一一对应）。
 * <p>
 * 流转是单向的，不支持回退：
 * <pre>
 *   C 已创建 ──发货──▶ T 运输中 ──到达──▶ A 已到达（终态）
 *       │                 │
 *       └──────取消───────┴──▶ X 已取消（终态）
 * </pre>
 * 「回退」被刻意禁止：包裹一旦发出，把状态改回「已创建」只会让列表和实际运输对不上，
 * 真要纠正就取消重开一张单，留下痕迹比悄悄改状态更可靠。
 */
public final class LogisticsOrderStatus {

    /** 已创建：刚录单，还没交给快递 */
    public static final String CREATED = "C";
    /** 运输中：已交给快递，ship_time 有值 */
    public static final String IN_TRANSIT = "T";
    /** 已到达：终态，arrive_time 有值 */
    public static final String ARRIVED = "A";
    /** 已取消：终态 */
    public static final String CANCELLED = "X";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(CREATED, "已创建");
        TEXT.put(IN_TRANSIT, "运输中");
        TEXT.put(ARRIVED, "已到达");
        TEXT.put(CANCELLED, "已取消");
    }

    private LogisticsOrderStatus() {
    }

    public static boolean isValid(String status) {
        return status != null && TEXT.containsKey(status);
    }

    public static String labelOf(String status) {
        return TEXT.getOrDefault(status, status);
    }

    /** 终态：到了或取消了，不能再改 */
    public static boolean isTerminal(String status) {
        return ARRIVED.equals(status) || CANCELLED.equals(status);
    }

    /** 只有「已创建」能编辑、能删除 */
    public static boolean isEditable(String status) {
        return CREATED.equals(status);
    }

    /** 已创建、运输中都能取消 */
    public static boolean isCancelable(String status) {
        return CREATED.equals(status) || IN_TRANSIT.equals(status);
    }

    /**
     * 判断一次状态流转是否合法。
     * <p>合法组合只有四种：C→T、T→A、C→X、T→X。其余一律拒绝，包括原地不动。
     */
    public static boolean canTransit(String from, String to) {
        if (CREATED.equals(from)) {
            return IN_TRANSIT.equals(to) || CANCELLED.equals(to);
        }
        if (IN_TRANSIT.equals(from)) {
            return ARRIVED.equals(to) || CANCELLED.equals(to);
        }
        return false;
    }

    /** 下一站：C→T、T→A，终态返回 null（供列表按钮文案使用） */
    public static String nextOf(String status) {
        if (CREATED.equals(status)) {
            return IN_TRANSIT;
        }
        if (IN_TRANSIT.equals(status)) {
            return ARRIVED;
        }
        return null;
    }

    /** 状态字典，供前端下拉框与字典接口使用 */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
