package com.figureerp.module.recycle.constant;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 二手回收单状态（{@code recycle_order.status} 的 char(1) 一一对应）。
 * <p>
 * 业务流：客户同意把闲置手办卖回工作室 → 建单（待收货）→ 客户寄货到工作室 →
 * 工作室确认收货（待验货）→ 验货通过则收购并打款（已收购）；不合适则退回（已退回）。
 * 待收货阶段客户反悔可以取消（已取消，可删除）。
 * <pre>
 *   P 待收货 ──确认收货──▶ R 待验货 ──验货通过──▶ D 已收购（终态）
 *       │                     │
 *       ├──取消──▶ X 已取消    └──验货不通过──▶ J 已退回（终态）
 *       │       （终态，可删）
 * </pre>
 * 流转单向、不支持回退：货一旦收下就产生了实物流转，要纠正应走退回 / 取消重开，
 * 而不是把状态改回去让账和实际对不上。二次上架 / 拍卖不在本系统内。
 */
public final class RecycleStatus {

    /** 待收货：回收单已建，等客户把货寄到工作室 */
    public static final String PENDING = "P";
    /** 待验货：工作室已收到客户寄来的货，等待验货 */
    public static final String RECEIVED = "R";
    /** 已收购：验货通过，已按最终收购价打款给客户（终态） */
    public static final String PURCHASED = "D";
    /** 已退回：验货未通过，货已寄回客户（终态） */
    public static final String REJECTED = "J";
    /** 已取消：待收货阶段客户反悔 / 录错，未发生实物往来（终态，可删） */
    public static final String CANCELLED = "X";

    private static final Map<String, String> TEXT = new LinkedHashMap<>();

    static {
        TEXT.put(PENDING, "待收货");
        TEXT.put(RECEIVED, "待验货");
        TEXT.put(PURCHASED, "已收购");
        TEXT.put(REJECTED, "已退回");
        TEXT.put(CANCELLED, "已取消");
    }

    private RecycleStatus() {
    }

    public static boolean isValid(String status) {
        return status != null && TEXT.containsKey(status);
    }

    public static String labelOf(String status) {
        return TEXT.getOrDefault(status, status);
    }

    /** 终态：已收购 / 已退回 / 已取消，不能再流转 */
    public static boolean isTerminal(String status) {
        return PURCHASED.equals(status) || REJECTED.equals(status) || CANCELLED.equals(status);
    }

    /** 只有「待收货」可以编辑客户 / 商品 / 物流信息 */
    public static boolean isEditable(String status) {
        return PENDING.equals(status);
    }

    /** 只有「已取消」可以删除（清理录错的单），已寄货 / 已收购的单不允许删 */
    public static boolean isDeletable(String status) {
        return CANCELLED.equals(status);
    }

    /** 待收货可取消（客户反悔 / 录错）；收到货之后只能验货收购或退回 */
    public static boolean isCancelable(String status) {
        return PENDING.equals(status);
    }

    /**
     * 合法流转只有 P→R（确认收货）、P→X（取消）、R→D（验货收购）、R→J（验货退回）；
     * 原地不动与回退都算非法。
     */
    public static boolean canTransit(String from, String to) {
        if (PENDING.equals(from)) {
            return RECEIVED.equals(to) || CANCELLED.equals(to);
        }
        if (RECEIVED.equals(from)) {
            return PURCHASED.equals(to) || REJECTED.equals(to);
        }
        return false;
    }

    /** 状态字典，供前端下拉与字典接口使用 */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(TEXT);
    }
}
