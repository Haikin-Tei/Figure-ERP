package com.figureerp.module.presale.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 预售订单状态（{@code presale_order.status} 的 char(1) 一一对应）。
 * <p>
 * 业务流：新货预告 → 建预售单（待付定金）→ 收定金（已付定金，等新货到货）→
 * 货到（待付尾款，通知客户补款）→ 收齐尾款（已完成）。
 * 未完成前均可取消（已取消）。
 * <pre>
 *   P 待付定金 ──收定金──▶ A 已付定金 ──到货──▶ B 待付尾款 ──收尾款──▶ D 已完成（终态）
 *       │                     │                      │
 *       └──────────取消───────┴──────────────────────┴──▶ X 已取消（终态）
 * </pre>
 * <b>交期不定、不受时效影响</b>：这里没有任何按时间判断的过期 / 逾期 / 自动取消逻辑，
 * 订单停在「已付定金（待到货）」多久都合法，等货到了再手工推进到「待付尾款」。
 * 流转单向、不支持回退。
 */
public final class PresaleStatus {

    /** 待付定金：预售单已建，还没收到定金 */
    public static final String PENDING_DEPOSIT = "P";
    /** 已付定金：定金已收，等新货到货（交期不定） */
    public static final String DEPOSIT_PAID = "A";
    /** 待付尾款：新货已到，通知客户补尾款 */
    public static final String PENDING_BALANCE = "B";
    /** 已完成：尾款收齐（终态） */
    public static final String FINISHED = "D";
    /** 已取消：未完成前取消（终态） */
    public static final String CANCELLED = "X";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(PENDING_DEPOSIT, "待付定金");
        TEXT.put(DEPOSIT_PAID, "已付定金");
        TEXT.put(PENDING_BALANCE, "待付尾款");
        TEXT.put(FINISHED, "已完成");
        TEXT.put(CANCELLED, "已取消");
    }

    private PresaleStatus() {
    }

    public static boolean isValid(String status) {
        return status != null && TEXT.containsKey(status);
    }

    public static String labelOf(String status) {
        return TEXT.getOrDefault(status, status);
    }

    /** 终态：已完成 / 已取消，不能再流转 */
    public static boolean isTerminal(String status) {
        return FINISHED.equals(status) || CANCELLED.equals(status);
    }

    /** 可编辑：待付定金 / 已付定金 / 待付尾款（已完成与已取消不可改） */
    public static boolean isEditable(String status) {
        return PENDING_DEPOSIT.equals(status) || DEPOSIT_PAID.equals(status) || PENDING_BALANCE.equals(status);
    }

    /** 可删除：待付定金（还没收款）与已取消；已收定金 / 已完成的订单要留档，不能删 */
    public static boolean isDeletable(String status) {
        return PENDING_DEPOSIT.equals(status) || CANCELLED.equals(status);
    }

    /** 可取消：未完成前都能取消（P / A / B） */
    public static boolean isCancelable(String status) {
        return isEditable(status);
    }

    /**
     * 合法流转只有：
     * P→A（收定金）、A→B（到货，通知补尾款）、B→D（收尾款并完成）、P/A/B→X（取消）；
     * 原地不动与回退都算非法。
     */
    public static boolean canTransit(String from, String to) {
        if (PENDING_DEPOSIT.equals(from)) {
            return DEPOSIT_PAID.equals(to) || CANCELLED.equals(to);
        }
        if (DEPOSIT_PAID.equals(from)) {
            return PENDING_BALANCE.equals(to) || CANCELLED.equals(to);
        }
        if (PENDING_BALANCE.equals(from)) {
            return FINISHED.equals(to) || CANCELLED.equals(to);
        }
        return false;
    }

    /** 下一站：P→A、A→B、B→D，终态返回 null */
    public static String nextOf(String status) {
        if (PENDING_DEPOSIT.equals(status)) {
            return DEPOSIT_PAID;
        }
        if (DEPOSIT_PAID.equals(status)) {
            return PENDING_BALANCE;
        }
        if (PENDING_BALANCE.equals(status)) {
            return FINISHED;
        }
        return null;
    }

    /** 下一站动作文案：收定金 / 到货 / 收尾款，终态返回 null */
    public static String nextActionLabelOf(String status) {
        if (PENDING_DEPOSIT.equals(status)) {
            return "确认收定金";
        }
        if (DEPOSIT_PAID.equals(status)) {
            return "确认到货";
        }
        if (PENDING_BALANCE.equals(status)) {
            return "确认收尾款";
        }
        return null;
    }

    /** 状态字典，供前端下拉与字典接口使用 */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
