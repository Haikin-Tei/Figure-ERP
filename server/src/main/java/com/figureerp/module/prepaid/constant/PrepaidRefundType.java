package com.figureerp.module.prepaid.constant;

/**
 * 退卡方式（{@code prepaid_card_order.refund_type}）。
 * <ul>
 *   <li>{@code FULL} 全额退：未消费（净消费 = 0），退还全部实付金额；</li>
 *   <li>{@code PROPORTIONAL} 按比例退：已消费，按实付 / 到账的折扣率乘以剩余余额退还。</li>
 * </ul>
 */
public final class PrepaidRefundType {

    public static final String FULL = "FULL";
    public static final String PROPORTIONAL = "PROPORTIONAL";

    private PrepaidRefundType() {
    }

    public static boolean isValid(String type) {
        return FULL.equals(type) || PROPORTIONAL.equals(type);
    }

    public static String labelOf(String type) {
        if (FULL.equals(type)) {
            return "全额退（未消费）";
        }
        if (PROPORTIONAL.equals(type)) {
            return "按比例退（已消费）";
        }
        return null;
    }
}
