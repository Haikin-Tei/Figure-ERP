package com.figureerp.module.prepaid.constant;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 储值卡充值状态。
 * <p>
 * 数据库 {@code prepaid_card_order.status} 只存三个值：
 * <ul>
 *   <li>{@code A} 生效（未作废、未退卡）；</li>
 *   <li>{@code C} 已作废（人工作废，不可恢复，只有已作废可删除）；</li>
 *   <li>{@code R} 已退卡（售后结算退款，终态，保留流水）。</li>
 * </ul>
 * 「生效中 / 已过期 / 长期有效」不是落库状态，而是按到期时间与当前时间<b>推导</b>出来的
 * （长期有效到期时间为空）：不需要定时任务去批量把卡改成「已过期」，也不会出现
 * 「定时任务没跑，状态和实际到期时间不一致」。
 * <p>
 * 前端展示与筛选统一用显示状态码：{@code A 生效中 / E 已过期 / L 长期有效 / C 已作废 / R 已退卡}。
 */
public final class PrepaidCardStatus {

    /** 数据库状态：生效（未作废） */
    public static final String ACTIVE = "A";
    /** 数据库状态：已作废 */
    public static final String CANCELLED = "C";
    /** 数据库状态：已退卡（售后退卡结算） */
    public static final String REFUNDED = "R";

    /** 显示状态：生效中（有到期时间且未到期） */
    public static final String DISPLAY_ACTIVE = "A";
    /** 显示状态：已过期（有到期时间且已到期） */
    public static final String DISPLAY_EXPIRED = "E";
    /** 显示状态：长期有效（无到期时间） */
    public static final String DISPLAY_LONG_TERM = "L";
    /** 显示状态：已作废 */
    public static final String DISPLAY_CANCELLED = "C";
    /** 显示状态：已退卡 */
    public static final String DISPLAY_REFUNDED = "R";

    private static final Map<String, String> DISPLAY_TEXT = new LinkedHashMap<>();

    static {
        DISPLAY_TEXT.put(DISPLAY_ACTIVE, "生效中");
        DISPLAY_TEXT.put(DISPLAY_EXPIRED, "已过期");
        DISPLAY_TEXT.put(DISPLAY_LONG_TERM, "长期有效");
        DISPLAY_TEXT.put(DISPLAY_CANCELLED, "已作废");
        DISPLAY_TEXT.put(DISPLAY_REFUNDED, "已退卡");
    }

    private PrepaidCardStatus() {
    }

    /** 数据库状态是否合法（只有 A / C / R 三个落库值） */
    public static boolean isValidDbStatus(String status) {
        return ACTIVE.equals(status) || CANCELLED.equals(status) || REFUNDED.equals(status);
    }

    /** 筛选条件里的显示状态是否合法（A / E / L / C / R） */
    public static boolean isValidDisplay(String display) {
        return display != null && DISPLAY_TEXT.containsKey(display);
    }

    /**
     * 由「数据库状态 + 到期时间 + 当前时间」推导显示状态。
     *
     * @param dbStatus   数据库 status：A / C / R
     * @param expireTime 到期时间；null = 长期有效
     * @param now        当前时间
     */
    public static String displayOf(String dbStatus, LocalDateTime expireTime, LocalDateTime now) {
        if (CANCELLED.equals(dbStatus)) {
            return DISPLAY_CANCELLED;
        }
        if (REFUNDED.equals(dbStatus)) {
            return DISPLAY_REFUNDED;
        }
        if (expireTime == null) {
            return DISPLAY_LONG_TERM;
        }
        return expireTime.isAfter(now) ? DISPLAY_ACTIVE : DISPLAY_EXPIRED;
    }

    /** 显示状态中文名 */
    public static String labelOfDisplay(String display) {
        return DISPLAY_TEXT.getOrDefault(display, display);
    }

    /** 显示状态字典，供筛选下拉使用（key 为显示状态码） */
    public static Map<String, String> dict() {
        return new LinkedHashMap<>(DISPLAY_TEXT);
    }
}
