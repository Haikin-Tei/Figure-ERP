package com.figureerp.module.order.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 销售订单状态常量（与 {@code sales_order.status} 的 char(1) 一一对应）。
 * <p>
 * 流转单向，不支持回退：
 * <pre>
 *   P 待发货 ──发货──▶ S 已发货 ──完成──▶ D 已完成（终态）
 *       │                  │
 *       └──────取消────────┴──▶ X 已取消（终态，含退款）
 * </pre>
 * 「回退」被禁止的理由和物流单一致：订单一旦发货，把状态改回「待发货」
 * 只会让列表和真实履约情况对不上，要纠正就取消重开，留痕比悄悄改状态可靠。
 */
public final class SalesOrderStatus {

    /** 待发货：刚下单，还没出库 */
    public static final String PENDING = "P";
    /** 已发货：已交付出库，ship_time 有值 */
    public static final String SHIPPED = "S";
    /** 已完成：终态，finish_time 有值 */
    public static final String FINISHED = "D";
    /** 已取消：终态（含退款、买家撤单） */
    public static final String CANCELLED = "X";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(PENDING, "待发货");
        TEXT.put(SHIPPED, "已发货");
        TEXT.put(FINISHED, "已完成");
        TEXT.put(CANCELLED, "已取消");
    }

    private SalesOrderStatus() {
    }

    public static boolean isValid(String status) {
        return status != null && TEXT.containsKey(status);
    }

    public static String labelOf(String status) {
        return TEXT.getOrDefault(status, status);
    }

    /** 终态：已完成 / 已取消，不能再改 */
    public static boolean isTerminal(String status) {
        return FINISHED.equals(status) || CANCELLED.equals(status);
    }

    /** 只有「待发货」能编辑商品明细 */
    public static boolean isEditable(String status) {
        return PENDING.equals(status);
    }

    /**
     * 能否删除：待发货、已取消可删。
     * <p>
     * 已取消的单允许删掉（多是录错、买家撤单后作废的脏数据），
     * 但**已发货 / 已完成不能删** —— 那已经产生了真实的发货与收款事实，
     * 删了就对不上账，要作废请走取消。
     */
    public static boolean isDeletable(String status) {
        return PENDING.equals(status) || CANCELLED.equals(status);
    }

    /** 待发货、已发货都能取消（已发货的取消 = 退款 + 拦截包裹） */
    public static boolean isCancelable(String status) {
        return PENDING.equals(status) || SHIPPED.equals(status);
    }

    /** 合法流转只有 P→S、S→D、P→X、S→X；原地不动也算非法 */
    public static boolean canTransit(String from, String to) {
        if (PENDING.equals(from)) {
            return SHIPPED.equals(to) || CANCELLED.equals(to);
        }
        if (SHIPPED.equals(from)) {
            return FINISHED.equals(to) || CANCELLED.equals(to);
        }
        return false;
    }

    /** 下一站：P→S、S→D，终态返回 null（供列表按钮文案使用） */
    public static String nextOf(String status) {
        if (PENDING.equals(status)) {
            return SHIPPED;
        }
        if (SHIPPED.equals(status)) {
            return FINISHED;
        }
        return null;
    }

    /** 状态字典，供前端下拉与字典接口使用 */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
