package com.figureerp.module.order.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 销售订单状态常量（与 {@code sales_order.status} 的 char(1) 一一对应）。
 * <p>
 * 流转单向，不支持回退：
 * <pre>
 *   W 待审批 ──审批通过──▶ P 待发货 ──发货──▶ S 已发货 ──完成──▶ D 已完成（终态）
 *     │  │                    │                  │
 *     │  └──审批驳回──▶ R 已驳回（终态）           │
 *     └──────取消────────────┴──────取消─────────┴──▶ X 已取消（终态，含退款）
 * </pre>
 * 只有「明细成交单价低于商品建议零售价」的订单才会进入 W 待审批：
 * 录单 / 编辑保存时由 {@code SalesOrderService} 判定并写入，审批通过才变成 P 待发货。
 * 「回退」被禁止的理由和物流单一致：订单一旦发货，把状态改回「待发货」
 * 只会让列表和真实履约情况对不上，要纠正就取消重开，留痕比悄悄改状态可靠。
 */
public final class SalesOrderStatus {

    /** 待审批：存在低于建议零售价的明细，等待主管审批（不可编辑，只能通过 / 驳回 / 取消） */
    public static final String PENDING_APPROVAL = "W";
    /** 待发货：刚下单，还没出库 */
    public static final String PENDING = "P";
    /** 已发货：已交付出库，ship_time 有值 */
    public static final String SHIPPED = "S";
    /** 已完成：终态，finish_time 有值 */
    public static final String FINISHED = "D";
    /** 已驳回：低价单审批被驳回（终态，可删除） */
    public static final String REJECTED = "R";
    /** 已取消：终态（含退款、买家撤单） */
    public static final String CANCELLED = "X";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(PENDING, "待发货");
        TEXT.put(PENDING_APPROVAL, "待审批");
        TEXT.put(SHIPPED, "已发货");
        TEXT.put(FINISHED, "已完成");
        TEXT.put(REJECTED, "已驳回");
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

    /** 终态：已完成 / 已驳回 / 已取消，不能再改 */
    public static boolean isTerminal(String status) {
        return FINISHED.equals(status) || REJECTED.equals(status) || CANCELLED.equals(status);
    }

    /** 只有「待发货」能编辑商品明细；待审批中禁止改价，避免绕过审批 */
    public static boolean isEditable(String status) {
        return PENDING.equals(status);
    }

    /**
     * 能否删除：待发货、待审批、已驳回、已取消可删。
     * <p>
     * 已取消 / 已驳回的单允许删掉（多是录错、买家撤单、审批未通过后作废的脏数据），
     * 但**已发货 / 已完成不能删** —— 那已经产生了真实的发货与收款事实，
     * 删了就对不上账，要作废请走取消。
     */
    public static boolean isDeletable(String status) {
        return PENDING.equals(status) || PENDING_APPROVAL.equals(status)
                || REJECTED.equals(status) || CANCELLED.equals(status);
    }

    /** 待审批、待发货、已发货都能取消（已发货的取消 = 退款 + 拦截包裹） */
    public static boolean isCancelable(String status) {
        return PENDING_APPROVAL.equals(status) || PENDING.equals(status) || SHIPPED.equals(status);
    }

    /**
     * 通用状态接口允许的流转：P→S、S→D、P/S/X→X；待审批只能取消成 X。
     * <p>
     * W→P（审批通过）与 W→R（审批驳回）必须走审批接口（有审批权限校验），
     * 故意不放进这里，避免有录单权限的人绕过审批自己把待审批单改成待发货。
     */
    public static boolean canTransit(String from, String to) {
        if (PENDING_APPROVAL.equals(from)) {
            return CANCELLED.equals(to);
        }
        if (PENDING.equals(from)) {
            return SHIPPED.equals(to) || CANCELLED.equals(to);
        }
        if (SHIPPED.equals(from)) {
            return FINISHED.equals(to) || CANCELLED.equals(to);
        }
        return false;
    }

    /** 下一站：P→S、S→D；待审批走审批接口、终态无下一站，均返回 null */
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
